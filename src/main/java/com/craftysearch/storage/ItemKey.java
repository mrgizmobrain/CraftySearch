package com.craftysearch.storage;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * An item type plus its data components (enchantments, potion, custom name), usable as a
 * map key. The wrapped stack has a count of 1 and must not be modified. Shared by the
 * client (memory, panel) and the server (taking by tile).
 */
public final class ItemKey {
    private final ItemStack stack;
    private final int hash;
    /** {@link #normalized()}, once asked for. */
    private @Nullable ItemKey normalized;
    /** {@link #inside()}, once asked for. */
    private @Nullable List<Inside> inside;

    /** {@code count} of a tile's item inside one shulker box. */
    public record Inside(ItemKey tile, int count) {
    }

    private ItemKey(ItemStack stack) {
        this.stack = stack;
        this.hash = ItemStack.hashItemAndComponents(stack);
    }

    /** Keeps every component. This is what memory stores. */
    public static ItemKey exact(ItemStack stack) {
        return new ItemKey(stack.copyWithCount(1));
    }

    /**
     * Drops durability and anvil repair cost, so worn copies of the same tool group into one
     * tile. Setting a component back to the item's default removes it from the patch.
     */
    public static ItemKey normalized(ItemStack stack) {
        ItemStack copy = stack.copyWithCount(1);
        if (copy.isDamaged()) copy.setDamageValue(0);
        if (copy.has(DataComponents.REPAIR_COST)) copy.set(DataComponents.REPAIR_COST, 0);
        return new ItemKey(copy);
    }

    /**
     * This key's tile. Worked out once: the panel asks for it on every recount, for every item
     * in every container, and a key that's already a tile's (nothing worn, no repair cost) is
     * its own without copying the stack (Nov 10).
     */
    public ItemKey normalized() {
        ItemKey tile = normalized;
        if (tile == null) {
            boolean plain = !stack.isDamaged() && stack.getOrDefault(DataComponents.REPAIR_COST, 0) == 0;
            tile = plain ? this : normalized(stack);
            normalized = tile;
        }
        return tile;
    }

    /**
     * What one of this item carries inside, by tile: a shulker box's contents, nothing for most
     * items. Worked out once (Dec 25): reading them copies every stack in the box, and the panel
     * asks for every box in range on every recount.
     */
    public List<Inside> inside() {
        List<Inside> result = inside;
        if (result == null) {
            ItemContainerContents contents = stack.get(DataComponents.CONTAINER);
            if (contents == null) {
                result = List.of();
            } else {
                Map<ItemKey, Integer> counts = new LinkedHashMap<>();
                contents.nonEmptyItemCopyStream().forEach(s -> counts.merge(normalized(s), s.getCount(), Integer::sum));
                result = counts.entrySet().stream().map(e -> new Inside(e.getKey(), e.getValue())).toList();
            }
            inside = result;
        }
        return result;
    }

    /** Whether {@code stack} belongs to this (normalized) tile. Checks the item first, since normalizing copies. */
    public boolean matchesTile(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() == this.stack.getItem() && normalized(stack).equals(this);
    }

    public ItemStack stack() {
        return stack;
    }

    @Override
    public boolean equals(Object o) {
        return this == o || o instanceof ItemKey other && hash == other.hash && ItemStack.isSameItemSameComponents(stack, other.stack);
    }

    @Override
    public int hashCode() {
        return hash;
    }
}
