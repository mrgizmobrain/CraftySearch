package com.craftysearch.client.gui;

import com.craftysearch.client.storage.StorageIndex.ItemTotal;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Reads the storage panel on the current screen, for the tests: it's in the panel's package to see its widgets. */
public final class PanelProbe {
    /** A place on the screen, in GUI pixels. */
    public record Point(double x, double y) {
    }

    private PanelProbe() {
    }

    public static boolean isShown(Minecraft mc) {
        StorageGridWidget grid = grid(mc);
        return grid != null && grid.visible;
    }

    /** The middle of the first tile that matches, or null if none is in view. */
    public static @Nullable Point tile(Minecraft mc, Predicate<ItemStack> item) {
        StorageGridWidget grid = grid(mc);
        if (grid == null || !grid.visible) return null;
        for (Point p : slots(grid)) {
            ItemTotal total = grid.totalAt(p.x(), p.y());
            if (total != null && item.test(total.display())) return p;
        }
        return null;
    }

    /** The tiles in view, in order. */
    public static List<ItemTotal> tiles(Minecraft mc) {
        StorageGridWidget grid = grid(mc);
        List<ItemTotal> tiles = new ArrayList<>();
        if (grid == null || !grid.visible) return tiles;
        for (Point p : slots(grid)) {
            ItemTotal total = grid.totalAt(p.x(), p.y());
            if (total != null) tiles.add(total);
        }
        return tiles;
    }

    /** A spot on the panel with no tile: its footer. */
    public static @Nullable Point emptySpot(Minecraft mc) {
        StorageGridWidget grid = grid(mc);
        return grid == null || !grid.visible ? null : new Point(grid.getX() + 4, grid.getBottom() + 6);
    }

    public static @Nullable EditBox search(Minecraft mc) {
        return widget(mc, EditBox.class);
    }

    public static @Nullable PanelSortButton sortButton(Minecraft mc) {
        return widget(mc, PanelSortButton.class);
    }

    public static @Nullable Point sortButtonAt(Minecraft mc) {
        return middle(widget(mc, PanelSortButton.class));
    }

    public static @Nullable Point toggleAt(Minecraft mc) {
        return middle(widget(mc, PanelToggleButton.class));
    }

    private static @Nullable Point middle(@Nullable AbstractWidget widget) {
        return widget == null ? null : new Point(widget.getX() + widget.getWidth() / 2.0, widget.getY() + widget.getHeight() / 2.0);
    }

    private static List<Point> slots(StorageGridWidget grid) {
        List<Point> points = new ArrayList<>();
        for (int y = grid.getY(); y + StorageGridWidget.SLOT <= grid.getBottom(); y += StorageGridWidget.SLOT) {
            for (int x = grid.getX(); x + StorageGridWidget.SLOT <= grid.getRight(); x += StorageGridWidget.SLOT) {
                points.add(new Point(x + StorageGridWidget.SLOT / 2.0, y + StorageGridWidget.SLOT / 2.0));
            }
        }
        return points;
    }

    private static @Nullable StorageGridWidget grid(Minecraft mc) {
        return widget(mc, StorageGridWidget.class);
    }

    private static <T extends AbstractWidget> @Nullable T widget(Minecraft mc, Class<T> type) {
        Screen screen = mc.gui.screen();
        if (screen == null) return null;
        for (AbstractWidget widget : Screens.getWidgets(screen)) {
            if (type.isInstance(widget)) return type.cast(widget);
        }
        return null;
    }
}
