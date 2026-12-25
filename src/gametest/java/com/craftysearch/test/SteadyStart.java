package com.craftysearch.test;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.impl.client.gametest.threading.ThreadingImpl;

/**
 * Keeps Fabric's test harness from locking up as it starts, seen about once in thirty starts with every
 * core busy: it starts the thread the tests run on and goes on to the next frame, where it waits to be
 * told what to do. If the new thread only joins in then, it waits for the end of that same frame.
 */
public final class SteadyStart implements ClientModInitializer {
    /** The game's own thread and the tests'. */
    private static final int THREADS = 2;
    private static boolean started;

    @Override
    public void onInitializeClient() {
        // The harness starts its thread at the beginning of a tick.
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (started || ThreadingImpl.testThread == null) return;
            started = true;
            while (ThreadingImpl.PHASER.getRegisteredParties() < THREADS) Thread.onSpinWait();
        });
    }
}
