package com.craftysearch.test;

import com.craftysearch.ServerConfig;
import com.craftysearch.client.live.LiveStorage;
import com.craftysearch.client.live.ServerMode;
import com.craftysearch.client.live.ServerOutbox;
import com.craftysearch.network.CraftRequestPayload;
import com.craftysearch.network.StorageUpdatePayload;
import com.craftysearch.network.TakePayload;
import com.craftysearch.server.StorageScanner;
import com.craftysearch.server.StorageSync;
import com.craftysearch.server.protection.FakeClaims;
import com.craftysearch.server.protection.Protection;
import com.craftysearch.storage.ContainerKind;
import io.netty.channel.Channel;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.advancements.predicates.ItemPredicate;
import net.minecraft.advancements.predicates.MinMaxBounds;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.LockCode;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.crafting.display.RecipeDisplayId;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static com.craftysearch.test.Game.check;
import static com.craftysearch.test.Game.stack;
import static com.craftysearch.test.Hands.LEFT;
import static com.craftysearch.test.Hands.NONE;
import static com.craftysearch.test.Hands.RIGHT;
import static com.craftysearch.test.Hands.SHIFT;

/** What only happens when the server has the mod. */
final class ServerCases {
    private static final long NO_LOCKED_SLOTS = 0;
    private static final int ALL_KINDS = ContainerKind.toMask(EnumSet.allOf(ContainerKind.class));

    private ServerCases() {
    }

    static void add(Cases cases) {
        cases.add("live data follows changes and removals", ServerCases::liveData);
        cases.add("containers out of reach are used too", ServerCases::outOfReach);
        cases.add("locked containers and unopened loot are left alone", ServerCases::lockedAndLoot);
        cases.add("containers in someone else's claim are left alone", ServerCases::claims);
        cases.add("a chest minecart is storage", ServerCases::minecart);
        cases.add("right-click opens a container out of reach", ServerCases::remoteOpen);
        cases.add("a shulker box never goes inside a shulker box", ServerCases::nestedBoxes);
        cases.add("leftovers in the grid never go inside a shulker box if they're one", ServerCases::nestedLeftovers);
        cases.add("a lot of big items arrive without breaking the connection", ServerCases::bigStorage);
        cases.add("an item no packet can carry is left out", ServerCases::unsendable);
        cases.add("with crafting off the recipe book is vanilla's", ServerCases::craftingOff);
        cases.add("with taking off the panel only finds things", ServerCases::takingOff);
        cases.add("clicks reaching the server in one tick all count", ServerCases::manyInOneTick);
        cases.add("a take for the cursor that had to wait goes into the inventory", ServerCases::lateForTheCursor);
        cases.add("what still waits when the screen closes isn't left on its cursor or in its grid", ServerCases::closedMeanwhile);
        cases.add("a made-up throw drops no more than a stack", ServerCases::hugeThrow);
        cases.add("a chest without its block entity doesn't disturb the scan", ServerCases::missingBlockEntity);
        cases.add("switching to a server without the mod", ServerCases::switchServer);
        // Last: it ends the world.
        cases.add("a lost connection is cleaned up after on the game's own threads", ServerCases::lostConnection);
    }

    private static void liveData(Game g) {
        BlockPos chest = g.chest(g.at(3, 0, 0), stack(Items.COBBLESTONE, 10));
        g.openInventory();
        g.eventuallyShown(Items.COBBLESTONE, 10);
        g.fill(chest, stack(Items.COBBLESTONE, 50), stack(Items.DIRT, 3));
        g.eventuallyShown(Items.COBBLESTONE, 50);
        g.eventuallyShown(Items.DIRT, 3);
        g.fill(chest, ItemStack.EMPTY, ItemStack.EMPTY);
        g.block(chest, Blocks.AIR.defaultBlockState());
        g.waitFor("the chest to be forgotten", mc -> LiveStorage.get().entries(mc.level.dimension()).isEmpty());
    }

    private static void outOfReach(Game g) {
        BlockPos chest = g.chest(g.at(20, 3, -9), stack(Items.COAL, 5), stack(Items.STICK, 5));
        g.openInventory();
        g.hands.click(g.tile(Items.COAL), LEFT, SHIFT);
        g.settle();
        check("taken from 20 blocks away", 5, g.has(Items.COAL));
        g.craft(g.recipe(Items.TORCH, 2), true);
        g.settle();
        check("crafted from 20 blocks away", 20, g.has(Items.TORCH));
        check("nothing left", List.of(), g.slots(chest));
    }

    private static void claims(Game g) {
        BlockPos free = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 10));
        BlockPos claimed = g.chest(g.at(-2, 0, 0), stack(Items.COBBLESTONE, 20));
        // A claim that ends between the halves: by hand, neither opens.
        BlockPos firstHalf = g.doubleChest(g.at(-1, 0, 2), stack(Items.COBBLESTONE, 30));
        BlockPos secondHalf = g.doubleChest(g.at(-1, 0, -3), stack(Items.COBBLESTONE, 40));
        g.know(free, claimed, firstHalf, secondHalf);
        g.openInventory();
        g.eventuallyShown(Items.COBBLESTONE, 100);
        g.server(server -> Game.set(null, Protection.class, "checks", FakeClaims.of(claimed, firstHalf, secondHalf.east())));
        g.afterwards(() -> g.server(server -> Game.set(null, Protection.class, "checks", List.of())));
        g.eventuallyShown(Items.COBBLESTONE, 10);
        g.hands.click(g.tile(Items.COBBLESTONE), RIGHT, SHIFT);
        g.settle();
        check("only the free one's", 10, g.has(Items.COBBLESTONE));
        check("claimed", 20, g.count(claimed, Items.COBBLESTONE));
        check("claimed first half", 30, g.count(firstHalf, Items.COBBLESTONE) + g.count(firstHalf.east(), Items.COBBLESTONE));
        check("claimed second half", 40, g.count(secondHalf, Items.COBBLESTONE) + g.count(secondHalf.east(), Items.COBBLESTONE));
        g.give(9, stack(Items.COBBLESTONE, 5));
        g.hands.click(g.inventorySlot(9), LEFT, SHIFT);
        g.settle();
        check("put away in the free one, not with the others' cobblestone", 5, g.count(free, Items.COBBLESTONE));
    }

    private static void lockedAndLoot(Game g) {
        BlockPos locked = g.chest(g.at(2, 0, 0), stack(Items.DIAMOND, 3));
        BlockPos loot = g.chest(g.at(-2, 0, 0));
        BlockPos open = g.chest(g.at(0, 0, 2), stack(Items.DIRT, 1));
        g.server(server -> {
            ServerLevel level = Game.player(server).level();
            setLock((BaseContainerBlockEntity) level.getBlockEntity(locked));
            ((RandomizableContainerBlockEntity) level.getBlockEntity(loot)).setLootTable(BuiltInLootTables.SIMPLE_DUNGEON);
        });
        g.openInventory();
        g.eventuallyShown(Items.DIRT, 1);
        g.ticks(12);
        check("the locked chest doesn't show", 0L, g.shown(Items.DIAMOND));
        check("only the open one is known", 1, g.onClient(mc -> LiveStorage.get().entries(mc.level.dimension()).size()));
        check("the loot wasn't generated", true, g.onServer(server ->
                ((RandomizableContainerBlockEntity) Game.player(server).level().getBlockEntity(loot)).getLootTable() != null));
        g.give(9, stack(Items.DIAMOND, 1));
        g.hands.click(g.inventorySlot(9), LEFT, SHIFT);
        g.settle();
        check("put away in the open one", 1, g.count(open, Items.DIAMOND));
        g.settings(c -> { });
        g.server(server -> ServerConfig.get().respectContainerLocks = false);
        g.eventuallyShown(Items.DIAMOND, 4);
    }

    private static void setLock(BaseContainerBlockEntity chest) {
        try {
            var field = BaseContainerBlockEntity.class.getDeclaredField("lockKey");
            field.setAccessible(true);
            field.set(chest, new LockCode(ItemPredicate.Builder.item().withCount(MinMaxBounds.Ints.exactly(64)).build()));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void minecart(Game g) {
        g.server(server -> {
            ServerPlayer player = Game.player(server);
            MinecartChest cart = EntityTypes.CHEST_MINECART.create(player.level(), EntitySpawnReason.COMMAND);
            cart.setPos(Vec3.atBottomCenterOf(g.at(2, 0, 0)));
            cart.setItem(0, stack(Items.COBBLESTONE, 40));
            player.level().addFreshEntity(cart);
        });
        g.openInventory();
        g.eventuallyShown(Items.COBBLESTONE, 40);
        g.hands.click(g.tile(Items.COBBLESTONE), LEFT, SHIFT);
        g.settle();
        check("taken from the cart", 40, g.has(Items.COBBLESTONE));
        g.give(9, stack(Items.DIRT, 7));
        g.hands.click(g.inventorySlot(9), LEFT, SHIFT);
        g.settle();
        g.eventuallyShown(Items.DIRT, 7);
    }

    private static void remoteOpen(Game g) {
        g.chest(g.at(18, 0, 0), stack(Items.COBBLESTONE, 12));
        g.openInventory();
        g.hands.click(g.tile(Items.COBBLESTONE), RIGHT, NONE);
        g.waitFor("the chest's screen", mc -> mc.gui.screen() instanceof ContainerScreen);
        g.ticks(20);
        check("it stays open", g.onClient(mc -> mc.gui.screen() instanceof ContainerScreen s
                && s.getMenu().getContainer().getItem(0).getCount() == 12));
        g.block(g.at(18, 0, 0), Blocks.AIR.defaultBlockState());
        g.waitFor("it to close with the chest gone", mc -> !(mc.gui.screen() instanceof ContainerScreen));
    }

    private static void nestedBoxes(Game g) {
        BlockPos placed = g.container(Blocks.SHULKER_BOX, g.at(1, 0, 1), Game.stack(Items.DIAMOND, 1));
        g.give(9, Game.box(Items.SHULKER_BOX, stack(Items.DIAMOND, 5)));
        g.openInventory();
        g.eventuallyShown(Items.DIAMOND, 1);
        g.hands.click(g.inventorySlot(9), LEFT, SHIFT);
        g.settle();
        check("the placed box", List.of("0: 1 diamond"), g.slots(placed));
        check("the box stays with the player", 1, g.has(Items.SHULKER_BOX));
        // With a chest around it goes there, even though the placed box holds the same item.
        BlockPos chest = g.chest(g.at(3, 0, 0));
        g.ticks(12);
        g.hands.click(g.inventorySlot(9), LEFT, SHIFT);
        g.settle();
        check("in the chest instead", 1, g.count(chest, Items.SHULKER_BOX));
    }

    private static void nestedLeftovers(Game g) {
        // Dyeing a box: a shulker box and a dye in the grid, no room anywhere but a placed box.
        BlockPos placed = g.container(Blocks.SHULKER_BOX, g.at(1, 0, 1));
        BlockPos chest = g.chest(g.at(3, 0, 0), Game.box(Items.SHULKER_BOX, stack(Items.DIAMOND, 5)), stack(Game.item("blue_dye"), 1));
        g.fillInventory(0, 36, stack(Items.DIRT, 64));
        g.openInventory();
        g.eventuallyShown(Game.item("blue_dye"), 1);
        g.craft(g.recipe(Game.item("blue_shulker_box"), 2), false);
        g.settle();
        check("nothing in the placed box", List.of(), g.slots(placed));
        check("nothing lost", 1, g.count(chest, Items.SHULKER_BOX) + g.has(Items.SHULKER_BOX) + g.has(Game.item("blue_shulker_box")));
    }

    /** Boxes of player heads, each with its own texture: about 1 KB an item, and hardly compressible. */
    private static void bigStorage(Game g) {
        Random random = new Random(1);
        for (int chest = 0; chest < 6; chest++) {
            ItemStack[] boxes = new ItemStack[27];
            for (int i = 0; i < boxes.length; i++) {
                ItemStack[] heads = new ItemStack[27];
                for (int j = 0; j < heads.length; j++) heads[j] = noisy(random, 1000);
                boxes[i] = Game.box(Items.SHULKER_BOX, heads);
            }
            g.chest(g.at(3 + chest * 2, 0, 0), boxes);
        }
        // A shelf of long books: more than fits in any packet, in one container.
        ItemStack[] books = new ItemStack[27];
        for (int i = 0; i < books.length; i++) books[i] = noisy(random, 200_000);
        g.chest(g.at(3, 0, 4), books);
        g.chest(g.at(3, 0, 6), stack(Items.COBBLESTONE, 5));
        Wire.forgetSizes();
        g.openInventory();
        g.client(mc -> ServerMode.subscribe());
        g.eventuallyShown(Items.COBBLESTONE, 5);
        g.waitFor("every container", mc -> LiveStorage.get().entries(mc.level.dimension()).size() == 8);
        int largest = Wire.largest(StorageUpdatePayload.TYPE);
        check("no update near the 2 MiB a packet can be, but the largest was " + largest, largest <= 1_100_000);
    }

    /** An item carrying about {@code bytes} of random text, as lines of lore. */
    private static ItemStack noisy(Random random, int bytes) {
        List<Component> lines = new ArrayList<>();
        for (int left = bytes; left > 0; left -= 1000) lines.add(Component.literal(text(random, Math.min(left, 1000))));
        ItemStack stack = new ItemStack(Items.PLAYER_HEAD);
        stack.set(DataComponents.LORE, new ItemLore(lines));
        return stack;
    }

    private static String text(Random random, int length) {
        StringBuilder text = new StringBuilder(length);
        for (int i = 0; i < length; i++) text.append((char) ('!' + random.nextInt(90)));
        return text.toString();
    }

    private static void unsendable(Game g) {
        // Longer than any text a packet can carry: vanilla can't show this item to anyone either.
        ItemStack broken = Game.named(Items.PAPER, 1, "x".repeat(70_000));
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 5), broken, stack(Items.DIRT, 6));
        g.chest(g.at(-2, 0, 0), Game.box(Items.SHULKER_BOX, broken), stack(Items.SAND, 7));
        g.openInventory();
        g.eventuallyShown(Items.COBBLESTONE, 5);
        g.eventuallyShown(Items.DIRT, 6);
        g.eventuallyShown(Items.SAND, 7);
        check("still connected", true, g.alive());
        check("the item is still in its chest", 1, g.count(chest, Items.PAPER));
    }

    private static void craftingOff(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COAL, 5), stack(Items.STICK, 5));
        reconnectWith(g, config -> config.allowCrafting = false);
        g.afterwards(() -> reconnectWith(g, config -> { }));
        g.openInventory();
        g.eventuallyShown(Items.COAL, 5);
        RecipeDisplayId torch = g.recipe(Items.TORCH, 2);
        check("the book doesn't offer what can't be made", false, g.craftable(torch));
        g.craft(torch, false);
        g.settle();
        check("nothing made", 0, g.has(Items.TORCH));
        check("the chest as it was", 5, g.count(chest, Items.COAL));
        g.give(9, stack(Items.COAL, 1));
        g.give(10, stack(Items.STICK, 1));
        check("what the player carries still counts", true, g.craftable(torch));
    }

    private static void takingOff(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 5));
        reconnectWith(g, config -> config.allowTakeAndPutAway = false);
        g.afterwards(() -> reconnectWith(g, config -> { }));
        g.give(9, stack(Items.COBBLESTONE, 3));
        g.openInventory();
        g.hands.click(g.tile(Items.COBBLESTONE), LEFT, SHIFT);
        g.settle();
        check("nothing taken", 3, g.has(Items.COBBLESTONE));
        check("the chest as it was", 5, g.count(chest, Items.COBBLESTONE));
        if (g.onClient(mc -> mc.gui.screen() == null)) g.openInventory();
        g.hands.click(g.inventorySlot(9), LEFT, SHIFT);
        g.settle();
        check("a shift-click is vanilla's again", 3, g.slotCount(0));
    }

    /** The server's settings are sent on joining, so changing them takes joining again. */
    private static void reconnectWith(Game g, java.util.function.Consumer<ServerConfig> change) {
        g.server(server -> {
            ServerConfig config = new ServerConfig();
            change.accept(config);
            Game.setInstance(ServerConfig.class, config);
        });
        g.rejoinSameServer();
    }

    /** As after a hitch in the network or on the server, when what several client ticks sent is handled in one. */
    private static void manyInOneTick(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COAL, 5), stack(Items.STICK, 5), stack(Items.COBBLESTONE, 60));
        g.openInventory();
        g.eventuallyShown(Items.COAL, 5);
        RecipeDisplayId torch = g.recipe(Items.TORCH, 2);
        g.client(mc -> {
            for (int i = 0; i < 3; i++) {
                ClientPlayNetworking.send(new CraftRequestPayload(mc.player.containerMenu.containerId, torch,
                        CraftRequestPayload.CRAFT_TO_INVENTORY, 32, ALL_KINDS, List.of(), NO_LOCKED_SLOTS));
            }
            for (int i = 0; i < 6; i++) ClientPlayNetworking.send(takeCobblestone(0, 1));
        });
        g.ticks(12);
        check("all three crafts", 12, g.has(Items.TORCH));
        check("all six takes", 6, g.has(Items.COBBLESTONE));
        check("and no more than that", 54, g.count(chest, Items.COBBLESTONE));
    }

    private static void lateForTheCursor(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 60));
        g.openInventory();
        g.eventuallyShown(Items.COBBLESTONE, 60);
        g.client(mc -> {
            for (int i = 0; i < 4; i++) ClientPlayNetworking.send(takeCobblestone(0, 1));
            ClientPlayNetworking.send(takeCobblestone(TakePayload.TO_CURSOR, 10));
        });
        g.ticks(12);
        check("the cursor", "", g.carried());
        check("in the inventory", 14, g.has(Items.COBBLESTONE));
        check("left", 46, g.count(chest, Items.COBBLESTONE));
    }

    /** Two clicks in one tick, and the screen closed before the second is sent. */
    private static void closedMeanwhile(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 60), stack(Items.COAL, 5), stack(Items.STICK, 5));
        g.settings(c -> c.craftToInventory = false);
        g.openInventory();
        g.eventuallyShown(Items.COBBLESTONE, 60);
        RecipeDisplayId torch = g.recipe(Items.TORCH, 2);
        g.client(mc -> {
            ServerOutbox.send(takeCobblestone(0, 1));
            ServerOutbox.send(takeCobblestone(TakePayload.TO_CURSOR, 10));
            ServerOutbox.send(new CraftRequestPayload(mc.player.containerMenu.containerId, torch, 0, 32, ALL_KINDS, List.of(),
                    NO_LOCKED_SLOTS));
            mc.player.closeContainer();
        });
        g.ticks(12);
        check("nothing on the cursor", true, g.onServer(server -> Game.player(server).inventoryMenu.getCarried().isEmpty()));
        check("nothing in the grid", true, g.onServer(server ->
                Game.player(server).inventoryMenu.getInputGridSlots().stream().noneMatch(Slot::hasItem)));
        check("both takes in the inventory", 11, g.has(Items.COBBLESTONE));
        check("the ingredients stayed", List.of("0: 49 cobblestone", "1: 5 coal", "2: 5 stick"), g.slots(chest));
    }

    /** Something no real client asks for: the server has to hold it to a sensible amount. */
    private static void hugeThrow(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 64), stack(Items.COBBLESTONE, 64), stack(Items.COBBLESTONE, 64));
        g.openInventory();
        g.eventuallyShown(Items.COBBLESTONE, 192);
        g.client(mc -> {
            ClientPlayNetworking.send(takeCobblestone(TakePayload.DROP, 1_000_000));
            ClientPlayNetworking.send(takeCobblestone(TakePayload.DROP | TakePayload.ALL, 0));
        });
        g.ticks(8);
        check("two stacks at most", 64, g.count(chest, Items.COBBLESTONE));
    }

    private static TakePayload takeCobblestone(int flags, int amount) {
        return new TakePayload(new ItemStack(Items.COBBLESTONE), flags, 32, ALL_KINDS, amount, TakePayload.NO_SLOT, NO_LOCKED_SLOTS);
    }

    private static void missingBlockEntity(Game g) {
        // One half of each double chest without its block entity, as in chunks that aren't finished loading.
        for (int i = 0; i < 12; i++) g.doubleChest(g.at(-12 + i * 2, 0, 6), stack(Items.COBBLESTONE, 1));
        int found = g.onServer(server -> {
            ServerPlayer player = Game.player(server);
            for (int i = 0; i < 12; i++) player.level().removeBlockEntity(g.at(-12 + i * 2, 0, 6));
            int before = blockEntities(player);
            int count = StorageScanner.scan(player, 32, EnumSet.allOf(ContainerKind.class)).size();
            check("the scan only looks", before, blockEntities(player));
            return count;
        });
        check("every chest found", 12, found);
    }

    private static int blockEntities(ServerPlayer player) {
        int count = 0;
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                var chunk = player.level().getChunkSource().getChunkNow((player.blockPosition().getX() >> 4) + x, (player.blockPosition().getZ() >> 4) + z);
                if (chunk != null) count += chunk.getBlockEntities().size();
            }
        }
        return count;
    }

    private static void switchServer(Game g) {
        g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 5));
        g.waitFor("live data", mc -> !LiveStorage.get().entries(mc.level.dimension()).isEmpty());
        // What a proxy does: back to the configuration phase and into a world again, without disconnecting.
        g.server(server -> ServerConfig.get().enabled = false);
        g.afterwards(() -> reconnectWith(g, config -> { }));
        g.rejoinSameServer();
        check("client-only mode", false, g.onClient(mc -> ServerMode.active()));
        check("no live data left", true, g.onClient(mc -> LiveStorage.get().entries(mc.level.dimension()).isEmpty()));
        reconnectWith(g, config -> { });
        check("server mode again", true, g.onClient(mc -> ServerMode.active()));
    }

    private static void lostConnection(Game g) throws Exception {
        g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 5));
        g.waitFor("live data", mc -> !LiveStorage.get().entries(mc.level.dimension()).isEmpty());
        List<String> told = Collections.synchronizedList(new ArrayList<>());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> told.add("client on its own thread: " + mc.isSameThread()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> told.add("server on its own thread: " + server.isSameThread()));
        // The game stands still while the test isn't waiting for it, so only the network's thread does anything here.
        ((Channel) g.onClient(mc -> Game.field(mc.getConnection().getConnection(), Connection.class, "channel"))).close().sync();
        Thread.sleep(500);
        told.sort(null);
        check("who heard of it, and where", List.of("client on its own thread: false", "server on its own thread: false"), told);
        check("the client's own state wasn't touched from there", true, ServerMode.active());
        check("nor the server's", 1, subscriptions().size());
        g.ticks(5);
        check("the client left server mode", false, ServerMode.active());
        check("the server forgot the player", 0, subscriptions().size());
    }

    private static Map<?, ?> subscriptions() {
        return (Map<?, ?>) Game.field(null, StorageSync.class, "SUBSCRIPTIONS");
    }
}
