package com.craftysearch.test;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

import java.util.concurrent.locks.LockSupport;

/**
 * Makes the game lag, for what the mod does in milliseconds while other mods count ticks. Otherwise
 * ticks take about as long in the tests as in play: the server keeps to 20 a second, and the test
 * harness keeps the client in step with it.
 */
final class Lag {
    /** So long that two ticks outlast what the mod waits before it checks a craft, at either speed. */
    private static final long TICK_NANOS = 200_000_000;
    private static volatile boolean on;
    private static long lastTick;

    private Lag() {
    }

    static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (on) LockSupport.parkNanos(lastTick + TICK_NANOS - System.nanoTime());
            lastTick = System.nanoTime();
        });
    }

    /** From now on, until the next case. */
    static void on() {
        on = true;
    }

    static void off() {
        on = false;
    }
}
