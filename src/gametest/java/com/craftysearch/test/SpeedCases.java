package com.craftysearch.test;

import com.craftysearch.CraftySearch;
import com.craftysearch.client.live.LiveStorage;
import com.craftysearch.client.live.ServerMode;
import com.craftysearch.client.memory.ContainerMemory;
import com.craftysearch.client.memory.MemoryEntry;
import com.craftysearch.client.recipe.RecipeStorage;
import com.craftysearch.client.storage.SearchFilter;
import com.craftysearch.client.storage.StorageIndex;
import com.craftysearch.network.StorageUpdatePayload;
import com.craftysearch.server.StorageScanner;
import com.craftysearch.storage.ContainerKind;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.StackedItemContents;
import net.minecraft.world.inventory.RecipeBookMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;

/** How long the work behind the panel and the recipe book takes with a lot of storage around. Only logs; see docs/testing.md. */
final class SpeedCases {
    private SpeedCases() {
    }

    static void add(Cases cases) {
        cases.add("with 120 double chests", SpeedCases::measure);
    }

    private static void measure(Game g) {
        List<Item> items = BuiltInRegistries.ITEM.stream().filter(i -> i != Items.AIR && i.getDefaultInstance().getMaxStackSize() > 1).toList();
        Random random = new Random(7);
        BlockPos[] chests = new BlockPos[120];
        for (int i = 0; i < chests.length; i++) {
            BlockPos pos = g.at(-15 + (i % 15) * 2, (i / 60) * 2, 3 + (i % 60) / 15 * 2);
            chests[i] = g.doubleChest(pos);
            g.fill(pos, stacks(items, random));
            g.fill(pos.east(), stacks(items, random));
        }
        g.client(mc -> ServerMode.subscribe());
        g.waitFor("every chest", 400, mc -> LiveStorage.get().entries(mc.level.dimension()).size() == chests.length);
        g.openInventory();

        int tiles = g.onClient(mc -> StorageIndex.compute(mc).size());
        CraftySearch.LOGGER.info("[time] {} tiles", tiles);
        time("panel recount", 60, () -> g.onClient(mc -> nanos(() -> StorageIndex.compute(mc))));
        time("recipe book count, intermediates on", 20, () -> g.onClient(mc -> nanos(() -> RecipeStorage.addStorage(mc,
                (RecipeBookMenu) mc.player.containerMenu, new StackedItemContents()))));
        g.openBook();
        time("recipe book refresh", 20, () -> g.onClient(mc -> nanos(() -> g.refreshBook(mc))));
        time("server scan and hash", 60, () -> g.onServer(server -> {
            ServerPlayer player = Game.player(server);
            return nanos(() -> StorageScanner.scan(player, 32, EnumSet.allOf(ContainerKind.class)).forEach(StorageScanner::contentHash));
        }));
        time("server contents of everything", 20, () -> g.onServer(server -> {
            ServerPlayer player = Game.player(server);
            var found = StorageScanner.scan(player, 32, EnumSet.allOf(ContainerKind.class));
            return nanos(() -> found.forEach(StorageScanner::contents));
        }));
        time("server sizes of everything", 20, () -> g.onServer(server -> {
            ServerPlayer player = Game.player(server);
            List<StorageUpdatePayload.Container> all = StorageScanner.scan(player, 32, EnumSet.allOf(ContainerKind.class)).stream()
                    .map(f -> new StorageUpdatePayload.Container(f.key(), f.pos(), Optional.ofNullable(f.other()), f.kind().ordinal(),
                            StorageScanner.contents(f))).toList();
            return nanos(() -> {
                StorageUpdatePayload.Sizer sizer = new StorageUpdatePayload.Sizer(player.registryAccess(), 1_000_000);
                all.forEach(sizer::size);
            });
        }));
        time("search in the panel", 60, () -> g.onClient(mc -> {
            List<StorageIndex.ItemTotal> totals = StorageIndex.compute(mc);
            return nanos(() -> {
                var filter = SearchFilter.parse("oak sto");
                totals.stream().filter(t -> filter.test(t.display())).count();
            });
        }));
        // Client-only mode's side of it: the same containers, as if the player had opened them all.
        time("memory save, every container new", 8, () -> g.onClient(mc -> {
            remember(mc, LiveStorage.get().entries(mc.level.dimension()));
            return nanos(() -> ContainerMemory.get().saveDirty());
        }));
        time("memory save, one container changed", 20, () -> g.onClient(mc -> {
            remember(mc, List.of(LiveStorage.get().entries(mc.level.dimension()).iterator().next()));
            return nanos(() -> ContainerMemory.get().saveDirty());
        }));
        time("memory load", 8, () -> g.onClient(mc -> {
            ContainerMemory.get().open(mc, mc.level.registryAccess());
            return nanos(() -> Game.check("remembered", chests.length, ContainerMemory.get().entries(mc.level.dimension()).size()));
        }));
        g.client(mc -> {
            remember(mc, List.of(LiveStorage.get().entries(mc.level.dimension()).iterator().next()));
            CraftySearch.LOGGER.info("[time] memory, first save after loading: {} ms", nanos(() -> ContainerMemory.get().saveDirty()) / 1_000_000);
        });
        CraftySearch.LOGGER.info("[time] memory file: {} KB", g.memoryFile().toFile().length() / 1024);
    }

    private static void remember(Minecraft mc, Collection<MemoryEntry> entries) {
        for (MemoryEntry e : entries) {
            ContainerMemory.get().record(mc.level.dimension(), e.pos(), e.other(), e.kind(), e.counts(), e.slots());
        }
    }

    /** A chest half as in a sorted storage: a few kinds of item in full stacks, and some boxes. */
    private static ItemStack[] stacks(List<Item> items, Random random) {
        ItemStack[] stacks = new ItemStack[27];
        Item[] kinds = new Item[6];
        for (int i = 0; i < kinds.length; i++) kinds[i] = items.get(random.nextInt(items.size()));
        for (int i = 0; i < stacks.length; i++) {
            Item item = kinds[random.nextInt(kinds.length)];
            ItemStack stack = new ItemStack(item, item.getDefaultInstance().getMaxStackSize());
            if (random.nextInt(4) != 0) {
                stacks[i] = stack;
                continue;
            }
            ItemStack[] inside = new ItemStack[27];
            for (int j = 0; j < inside.length; j++) {
                Item in = random.nextInt(3) == 0 ? items.get(random.nextInt(items.size())) : item;
                inside[j] = new ItemStack(in, in.getDefaultInstance().getMaxStackSize());
            }
            stacks[i] = Game.box(Items.SHULKER_BOX, inside);
        }
        return stacks;
    }

    private static long nanos(Runnable work) {
        long start = System.nanoTime();
        work.run();
        return System.nanoTime() - start;
    }

    private static void time(String what, int runs, java.util.function.Supplier<Long> run) {
        long[] nanos = new long[runs];
        // The first runs are the slow, uncompiled ones.
        for (int i = 0; i < runs; i++) run.get();
        for (int i = 0; i < runs; i++) nanos[i] = run.get();
        java.util.Arrays.sort(nanos);
        CraftySearch.LOGGER.info("[time] {}: {} ms (median of {}), {} ms at worst", what,
                String.format("%.2f", nanos[runs / 2] / 1e6), runs, String.format("%.2f", nanos[runs - 1] / 1e6));
    }
}
