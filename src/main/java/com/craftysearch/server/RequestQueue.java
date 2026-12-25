package com.craftysearch.server;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * What players ask of their storage (crafts, takes, put-aways, opening a container): a few per
 * player and tick, in the order they came. The client sends one a tick, but a hitch in the
 * network or a slow server tick brings several at once. Those over the limit were dropped, which
 * lost clicks; now they wait for the next tick (Dec 25). There's a limit because each one
 * searches the storage in range, so a client that never stops asking stays cheap.
 */
public final class RequestQueue {
    private static final int PER_TICK = 4;
    /** A take, a put-away or opening a container. */
    public static final int MOVE = 1;
    /** A craft may search and place many times over: it's a whole tick's worth. */
    public static final int CRAFT = PER_TICK;
    /** As many as a client keeps waiting itself; more than that are dropped. */
    private static final int MAX_WAITING = 64;

    private static final Map<UUID, Line> LINES = new HashMap<>();

    /** Does what was asked. {@code late}: it had to wait, so the player may have closed their screen since. */
    @FunctionalInterface
    public interface Request {
        void run(ServerPlayer player, boolean late);
    }

    private record Waiting(int cost, Request request) {
    }

    private static final class Line {
        final Deque<Waiting> waiting = new ArrayDeque<>();
        /** What this tick's requests cost so far. */
        int used;
    }

    private RequestQueue() {
    }

    public static void submit(ServerPlayer player, int cost, Request request) {
        if (!player.isAlive()) return;
        Line line = LINES.computeIfAbsent(player.getUUID(), id -> new Line());
        if (line.waiting.isEmpty() && line.used < PER_TICK) {
            line.used += cost;
            request.run(player, false);
        } else if (line.waiting.size() < MAX_WAITING) {
            line.waiting.add(new Waiting(cost, request));
        }
    }

    /** At the start of each tick, before anything new comes in: the ones that waited, oldest first. */
    static void tick(MinecraftServer server) {
        for (Map.Entry<UUID, Line> entry : LINES.entrySet()) {
            Line line = entry.getValue();
            line.used = 0;
            if (line.waiting.isEmpty()) continue;
            // Looked up afresh: respawning makes a new player, and nothing may go into a dead one's inventory.
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || !player.isAlive()) {
                line.waiting.clear();
                continue;
            }
            while (line.used < PER_TICK && !line.waiting.isEmpty()) {
                Waiting next = line.waiting.poll();
                line.used += next.cost();
                next.request().run(player, true);
            }
        }
    }

    static void forget(ServerPlayer player) {
        LINES.remove(player.getUUID());
    }

    static void clear() {
        LINES.clear();
    }
}
