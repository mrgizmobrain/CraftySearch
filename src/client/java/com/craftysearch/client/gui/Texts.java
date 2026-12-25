package com.craftysearch.client.gui;

import net.minecraft.network.chat.Component;

/** Bits of text that several messages share. */
public final class Texts {
    private Texts() {
    }

    /** "1 container", "5 containers". */
    public static Component containers(int count) {
        return Component.translatable(count == 1 ? "craftysearch.containers.one" : "craftysearch.containers", count);
    }
}
