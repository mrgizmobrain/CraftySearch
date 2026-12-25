package com.craftysearch.test;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Items;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.craftysearch.test.Game.check;
import static com.craftysearch.test.Game.stack;
import static com.craftysearch.test.Hands.LEFT;
import static com.craftysearch.test.Hands.RIGHT;
import static com.craftysearch.test.Hands.SHIFT;

/**
 * Next to Inventory Profiles Next (spec 3.5), played only when it's there: {@code MODS=run/mods tools/game-tests.sh}.
 * The mod finds its way into IPN by name and carries on without a word if a name is gone, so a new IPN
 * version could quietly undo any of this.
 */
final class IpnCases {
    private static final String IPN = "org.anti_ad.mc.ipnext.";
    /** The classes the mod's mixins go into, with the methods each one hooks. */
    private static final Map<String, List<String>> HOOKED = Map.of(
            "inventory.GeneralInventoryActions", List.of("doSort", "doSortInColumns", "doSortInRows", "doMoveMatch",
                    "doMoveMatchCrafting", "doThrowOfType", "doThrowMatch", "scrollToPlayer", "scrollToChest", "scrollUp", "scrollDown"),
            "event.ContinuousCraftingHandler", List.of("onCrafted"),
            "event.SlotHighlightHandler", List.of(),
            "event.autorefill.AutoRefillHandler", List.of(),
            "event.LockSlotsHandler", List.of("onBackgroundRender", "onForegroundRender", "onPostRender", "drawBackground",
                    "drawForeground", "drawConfig", "isSlotLocked"));

    private IpnCases() {
    }

    static void add(Cases cases, boolean serverMode) {
        if (!FabricLoader.getInstance().isModLoaded("inventoryprofilesnext")) return;
        cases.add("with IPN: slots it has locked are neither emptied nor filled", IpnCases::lockedSlots);
        if (serverMode) return;
        cases.add("with IPN: sorting waits for a running job", IpnCases::sortingWaits);
        cases.add("with IPN: what the mod hooks into is still there", g -> hooks());
    }

    private static void lockedSlots(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 1), stack(Items.DIAMOND, 5));
        g.know(chest);
        g.give(9, stack(Items.COBBLESTONE, 20));
        g.give(10, stack(Items.COBBLESTONE, 30));
        // Slot 8 is where a shift-click puts something first, and 7 where it goes next.
        lock(g, 8, 9);
        g.openInventory();
        g.hands.click(g.inventorySlot(9), LEFT, SHIFT);
        g.settle();
        check("the locked stack stays", 20, g.slotCount(9));
        g.hands.click(g.inventorySlot(10), LEFT, SHIFT);
        g.hands.click(g.inventorySlot(10), LEFT, SHIFT);
        g.settle();
        check("every other stack goes", 0, g.slotCount(10));
        check("the locked one still stays", 20, g.slotCount(9));
        g.hands.click(g.tile(Items.DIAMOND), LEFT, SHIFT);
        g.settle();
        check("taken", 5, g.has(Items.DIAMOND));
        // Only a craft's result may: it goes where vanilla's shift-click puts it (spec 3.5).
        check("not into the locked slot", 0, g.slotCount(8));
    }

    private static void sortingWaits(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 64), stack(Items.COBBLESTONE, 64), stack(Items.COBBLESTONE, 64));
        g.know(chest);
        g.give(20, stack(Items.DIRT, 5));
        g.openInventory();
        g.hands.click(g.tile(Items.COBBLESTONE), RIGHT, SHIFT);
        g.client(mc -> call(instance("inventory.GeneralInventoryActions"), "doSort",
                new Class<?>[] {AbstractContainerMenu.class, boolean.class, boolean.class}, mc.player.containerMenu, false, false));
        check("told to wait", "Wait until storage is done", g.message());
        g.settle();
        check("everything taken", 3 * 64, g.has(Items.COBBLESTONE));
        check("nothing sorted meanwhile", 5, g.slotCount(20));
    }

    private static void hooks() throws ReflectiveOperationException {
        List<String> missing = new ArrayList<>();
        for (Map.Entry<String, List<String>> hooked : HOOKED.entrySet()) {
            List<String> methods = Arrays.stream(Class.forName(IPN + hooked.getKey()).getDeclaredMethods()).map(Method::getName).toList();
            if (methods.stream().noneMatch(name -> name.contains("craftysearch$"))) missing.add("a mixin in " + hooked.getKey());
            for (String name : hooked.getValue()) {
                if (!methods.contains(name)) missing.add(hooked.getKey() + "." + name);
            }
        }
        check("missing", List.of(), missing);
    }

    @SuppressWarnings("unchecked")
    private static void lock(Game g, Integer... slots) {
        g.client(mc -> ((Set<Integer>) call(instance("event.LockSlotsHandler"), "getLockedInvSlotsStoredValue", new Class<?>[0]))
                .addAll(List.of(slots)));
        g.afterwards(() -> g.client(mc -> ((Set<Integer>) call(instance("event.LockSlotsHandler"), "getLockedInvSlotsStoredValue",
                new Class<?>[0])).clear()));
    }

    private static Object instance(String type) {
        try {
            return Game.field(null, Class.forName(IPN + type), "INSTANCE");
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Object call(Object target, String name, Class<?>[] types, Object... args) {
        try {
            return target.getClass().getMethod(name, types).invoke(target, args);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
