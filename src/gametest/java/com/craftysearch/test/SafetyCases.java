package com.craftysearch.test;

import com.craftysearch.ServerConfig;
import com.craftysearch.client.config.ClientConfig;
import com.craftysearch.client.gui.ClientOnlyConfigScreen;
import com.craftysearch.client.gui.ConfigScreen;
import com.craftysearch.client.gui.ContainersConfigScreen;
import com.craftysearch.client.gui.MouseConfigScreen;
import com.craftysearch.client.gui.StorageScreen;
import com.craftysearch.client.memory.ContainerMemory;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;

import static com.craftysearch.test.Game.check;
import static com.craftysearch.test.Game.stack;
import static com.craftysearch.test.Hands.LEFT;
import static com.craftysearch.test.Hands.NONE;
import static com.craftysearch.test.Hands.RIGHT;
import static com.craftysearch.test.Hands.SHIFT;

/** Files that can't be read, joining again, and what stays in memory: each case opens the worlds it needs. */
final class SafetyCases {
    private SafetyCases() {
    }

    static void run(CraftySearchTests tests, String suite) {
        ClientGameTestContext context = tests.context;
        tests.alone(suite + ": a client config with a typo is kept", () -> {
            String broken = "{\"radius\": 64,, \"craftToInventory\": false}";
            CraftySearchTests.write("craftysearch-client.json", broken);
            context.runOnClient(mc -> ClientConfig.load());
            check("defaults meanwhile", 32, ClientConfig.get().radius);
            check("the player's file", true, keptSomewhere("craftysearch-client.json", broken));
        });
        tests.alone(suite + ": a server config with a typo is kept", () -> {
            String broken = "{\"maxRadius\": 48 \"allowCrafting\": false}";
            CraftySearchTests.write("craftysearch-server.json", broken);
            context.runOnClient(mc -> ServerConfig.load());
            check("defaults meanwhile", 32, ServerConfig.get().maxRadius);
            check("the owner's file", true, keptSomewhere("craftysearch-server.json", broken));
        });
        tests.alone(suite + ": odd but readable configs are repaired", () -> {
            CraftySearchTests.write("craftysearch-client.json",
                    "{\"radius\": 9999, \"leaveOne\": \"sometimes\", \"panelSort\": null, \"mouse\": null, \"clientOnly\": {\"speed\": \"warp\"}}");
            context.runOnClient(mc -> ClientConfig.load());
            check("radius", ClientConfig.MAX_RADIUS, ClientConfig.get().radius);
            check("unknown choices", ClientConfig.LeaveOne.OFF, ClientConfig.get().leaveOne);
            check("missing parts", true, ClientConfig.get().panelSort != null && ClientConfig.get().mouse != null
                    && ClientConfig.get().clientOnly.speed != null);
            CraftySearchTests.write("craftysearch-client.json", "");
            context.runOnClient(mc -> ClientConfig.load());
            check("an empty file", true, ClientConfig.get() != null);
        });
        tests.alone(suite + ": every settings page opens and saves", () -> settingsPages(context));
        tests.alone(suite + ": closed screens and worlds are let go", () -> lettingGo(context));
        tests.alone(suite + ": what was remembered is there after joining again", () -> joiningAgain(context));
        tests.alone(suite + ": worlds named in other letters each have their own memory", () -> otherLetters(context));
    }

    private static boolean keptSomewhere(String file, String content) throws IOException {
        try (Stream<Path> files = Files.list(CraftySearchTests.config(file).getParent())) {
            for (Path path : files.filter(p -> p.getFileName().toString().startsWith(file)).toList()) {
                if (Files.readString(path).equals(content)) return true;
            }
        }
        return false;
    }

    private static void settingsPages(ClientGameTestContext context) throws IOException {
        context.runOnClient(mc -> Game.setInstance(ClientConfig.class, new ClientConfig()));
        Map<String, Function<Screen, Screen>> pages = new LinkedHashMap<>();
        pages.put("main", ConfigScreen::new);
        pages.put("containers", ContainersConfigScreen::new);
        pages.put("client-only", ClientOnlyConfigScreen::new);
        pages.put("mouse", MouseConfigScreen::new);
        for (Map.Entry<String, Function<Screen, Screen>> page : pages.entrySet()) {
            Files.deleteIfExists(CraftySearchTests.config("craftysearch-client.json"));
            context.setScreen(() -> page.getValue().apply(new TitleScreen()));
            context.waitTicks(3);
            context.takeScreenshot("settings-" + page.getKey());
            context.runOnClient(mc -> mc.gui.screen().onClose());
            check(page.getKey() + " saves", true, Files.exists(CraftySearchTests.config("craftysearch-client.json")));
        }
        context.setScreen(TitleScreen::new);
    }

    private static void lettingGo(ClientGameTestContext context) {
        CraftySearchTests.write("craftysearch-server.json", "{\"enabled\": true}");
        try (Game g = Game.in(context, context.worldBuilder().create())) {
            BlockPos table = g.at(0, 0, -2);
            g.block(table, Blocks.CRAFTING_TABLE.defaultBlockState());
            BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.OAK_LOG, 20), stack(Items.COAL, 9), stack(Items.COBBLESTONE, 64));
            g.know(chest);
            for (int i = 0; i < 3; i++) {
                g.openInventory();
                g.hands.click(g.tile(Items.COBBLESTONE), LEFT, SHIFT);
                g.craft(g.recipe(Items.TORCH, 2), false);
                g.settle();
                g.hands.click(g.inventorySlot(0), LEFT, SHIFT);
                g.settle();
                g.closeScreen();
                g.openTable(table);
                g.recipeButton(Items.TORCH, "torch");
                g.closeScreen();
                g.openInventory();
                g.hands.click(g.tile(Items.COAL), RIGHT, NONE);
                g.ticks(10);
                g.closeScreen();
                g.client(mc -> mc.gui.setScreen(new StorageScreen()));
                g.ticks(5);
                g.closeScreen();
            }
            g.ticks(5);
            List<String> screens = g.onClient(mc -> Leaks.to(o -> o instanceof Screen && o != mc.gui.screen()));
            check("closed screens still held by the mod", List.of(), screens);
        }
        context.waitTicks(20);
        List<String> worlds = context.computeOnClient(mc -> Leaks.to(o -> o instanceof Level));
        check("a world that was left, still held by the mod", List.of(), worlds);
    }

    private static void joiningAgain(ClientGameTestContext context) throws IOException {
        CraftySearchTests.write("craftysearch-server.json", "{\"enabled\": false}");
        TestWorldSave save;
        BlockPos chest;
        Path memory;
        try (Game g = Game.in(context, context.worldBuilder().create())) {
            chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 64), stack(Items.COBBLESTONE, 10),
                    Game.named(Items.DIAMOND, 3, "Keepsake"), Game.box(Items.SHULKER_BOX, stack(Items.SAND, 5)));
            BlockPos other = g.chest(g.at(-2, 0, 0), stack(Items.DIRT, 7));
            g.look(chest, other);
            save = g.save();
            memory = g.memoryFile();
        }
        try (Game g = Game.in(context, save.open())) {
            check("cobblestone", 74, g.rememberedCount(chest, Items.COBBLESTONE));
            check("a renamed item", 3, g.rememberedCount(chest, Items.DIAMOND));
            check("a box", 1, g.rememberedCount(chest, Items.SHULKER_BOX));
            g.openInventory();
            g.eventuallyShown(Items.SAND, 5);
            g.eventuallyShown(Items.DIRT, 7);
        }
        // One entry spoiled by hand: the rest is kept, and so is the file as it was.
        String spoiled = Files.readString(memory).replaceAll("\"count\":7\\b", "\"count\":\"lots\"");
        Files.writeString(memory, spoiled);
        for (int i = 0; i < 3; i++) {
            try (Game g = Game.in(context, save.open())) {
                check("the other chest", 74, g.rememberedCount(chest, Items.COBBLESTONE));
                context.runOnClient(mc -> ContainerMemory.get().saveDirty());
            }
        }
        long copies;
        try (Stream<Path> files = Files.list(memory.getParent())) {
            copies = files.filter(p -> p.getFileName().toString().contains(".broken-")).count();
        }
        check("copies of the spoiled file", 1L, copies);
    }

    /** Both names used to end up as the folder "_________". */
    private static void otherLetters(ClientGameTestContext context) throws IOException {
        CraftySearchTests.write("craftysearch-server.json", "{\"enabled\": false}");
        TestWorldSave first;
        BlockPos chest;
        Path memory;
        try (Game g = named(context, "\u041d\u043e\u0432\u044b\u0439 \u043c\u0438\u0440")) {
            chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 64));
            g.look(chest);
            first = g.save();
            memory = g.memoryFile();
        }
        Path folder = memory.getParent();
        check("saved", true, Files.exists(memory));
        // As an earlier version of the mod left it.
        Path before = folder.resolveSibling("_________");
        Files.move(folder, before);
        try (Game g = Game.in(context, first.open())) {
            check("what an earlier version remembered", 64, g.rememberedCount(chest, Items.COBBLESTONE));
            check("the folder has moved", List.of(true, false), List.of(Files.exists(folder), Files.exists(before)));
        }
        try (Game g = named(context, "\u041d\u043e\u0432\u044b\u0439 \u0434\u043e\u043c")) {
            check("the other world's chest", true, g.remembered(chest) == null);
            check("a folder of its own", false, g.memoryFile().getParent().equals(folder));
        }
    }

    private static Game named(ClientGameTestContext context, String name) {
        return Game.in(context, context.worldBuilder().adjustSettings(settings -> settings.setName(name)).create());
    }
}
