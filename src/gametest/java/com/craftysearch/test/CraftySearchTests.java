package com.craftysearch.test;

import com.craftysearch.CraftySearch;
import com.craftysearch.client.live.ServerMode;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.screens.TitleScreen;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Plays the mod in a real client and checks what happened on the server (docs/testing.md).
 * {@code -Dcraftysearch.test.suites=server,client} picks suites, and
 * {@code -Dcraftysearch.test.only=text} only the cases with that text in their name.
 * {@code -Dcraftysearch.test.part=2/3} runs every third case, starting with the second, so three
 * clients can share the work (tools/game-tests.sh).
 * {@code -Dcraftysearch.test.times=5} plays each case five times.
 */
public class CraftySearchTests implements FabricClientGameTest {
    private static final String ONLY = System.getProperty("craftysearch.test.only", "");
    private static final String BY_DEFAULT = "server,client,safety";
    private static final String[] PART = System.getProperty("craftysearch.test.part", "1/1").split("/");
    /** How often each case is played, for one that only fails now and then. */
    private static final int TIMES = Integer.getInteger("craftysearch.test.times", 1);

    interface Suite {
        void run(CraftySearchTests tests, String name);
    }

    private static final Map<String, Suite> SUITES = new LinkedHashMap<>();

    static {
        // The panel, putting away and crafting work the same way to the player in both modes, so they're checked in both.
        SUITES.put("server", (tests, name) -> tests.inWorld(name, true, cases -> {
            PanelCases.add(cases);
            ServerCases.add(cases);
            IpnCases.add(cases, true);
        }));
        SUITES.put("client", (tests, name) -> tests.inWorld(name, false, cases -> {
            PanelCases.add(cases);
            ClientCases.add(cases);
            IpnCases.add(cases, false);
        }));
        SUITES.put("safety", (tests, name) -> SafetyCases.run(tests, name));
        // Only measures, so it has to be asked for.
        SUITES.put("speed", (tests, name) -> tests.inWorld(name, true, SpeedCases::add));
    }

    ClientGameTestContext context;
    private final List<String> failures = new ArrayList<>();
    private int passed;
    private int asked;

    @Override
    public void runTest(ClientGameTestContext context) {
        this.context = context;
        context.runOnClient(mc -> Lag.register());
        for (String name : System.getProperty("craftysearch.test.suites", BY_DEFAULT).split(",")) {
            Suite suite = SUITES.get(name.trim());
            if (suite == null) throw new IllegalArgumentException("No test suite named " + name + "; there are " + SUITES.keySet());
            suite.run(this, name.trim());
        }
        CraftySearch.LOGGER.info("[test] {} passed, {} failed", passed, failures.size());
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " cases failed:\n  " + String.join("\n  ", failures));
        }
    }

    /** Runs the cases one after another in one world, or in a new one if the last case broke the connection. */
    private void inWorld(String suite, boolean serverMode, Consumer<Cases> add) {
        Cases cases = new Cases();
        add.accept(cases);
        List<Map.Entry<String, Cases.Case>> todo = new ArrayList<>(cases.all().entrySet());
        todo.removeIf(entry -> !wanted(suite + ": " + entry.getKey()));
        List<Map.Entry<String, Cases.Case>> once = List.copyOf(todo);
        for (int i = 1; i < TIMES; i++) todo.addAll(once);
        while (!todo.isEmpty()) {
            // Read by the mod when the world's built-in server starts.
            write("craftysearch-server.json", "{\"enabled\": " + serverMode + "}");
            Game game = Game.in(context, context.worldBuilder().create());
            Game.check("server mode", serverMode, game.onClient(mc -> ServerMode.active()));
            while (!todo.isEmpty() && game.alive()) {
                Map.Entry<String, Cases.Case> next = todo.removeFirst();
                attempt(suite + ": " + next.getKey(), () -> {
                    game.reset();
                    try {
                        next.getValue().run(game);
                    } catch (AssertionError e) {
                        if (game.alive()) CraftySearch.LOGGER.info("[test] the player has {}", game.belongings());
                        throw e;
                    }
                });
            }
            leave(game);
        }
    }

    private void leave(Game game) {
        boolean alive = game.alive();
        try {
            game.close();
        } catch (Throwable e) {
            if (alive) throw e;
            // The connection was already lost; back to where the next world can be made.
            context.runOnClient(mc -> mc.disconnectWithProgressScreen());
            context.waitFor(mc -> mc.getSingleplayerServer() == null, 600);
            context.setScreen(TitleScreen::new);
        }
    }

    interface Body {
        void run() throws Exception;
    }

    /** Whether to run this case here. Ask once per case: they're dealt out in turn. */
    private boolean wanted(String name) {
        return Arrays.stream(ONLY.split("\\|", -1)).anyMatch(name::contains) && asked++ % Integer.parseInt(PART[1]) == Integer.parseInt(PART[0]) - 1;
    }

    /** A case that makes its own worlds, if it's wanted. */
    void alone(String name, Body body) {
        if (!wanted(name)) return;
        for (int i = 0; i < TIMES; i++) attempt(name, body);
    }

    private void attempt(String name, Body body) {
        long start = System.currentTimeMillis();
        try {
            body.run();
            Wire.check();
            passed++;
            CraftySearch.LOGGER.info("[test] PASS {} ({} ms)", name, System.currentTimeMillis() - start);
        } catch (Throwable e) {
            try {
                context.takeScreenshot("failed-" + name.replaceAll("[^a-zA-Z0-9]+", "-"));
                Wire.check();
            } catch (Throwable ignored) {
                // The case's own failure matters more.
            }
            CraftySearch.LOGGER.error("[test] FAIL {} ({} ms): {}", name, System.currentTimeMillis() - start, e.getMessage(), e);
            failures.add(name + ": " + e.getMessage());
        }
    }

    static Path config(String file) {
        return FabricLoader.getInstance().getConfigDir().resolve(file);
    }

    static void write(String configFile, String content) {
        try {
            Files.createDirectories(config(configFile).getParent());
            Files.writeString(config(configFile), content);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
