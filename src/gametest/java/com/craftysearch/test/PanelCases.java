package com.craftysearch.test;

import com.craftysearch.client.config.ClientConfig;
import com.craftysearch.client.config.ClientConfig.LeaveOne;
import com.craftysearch.client.gui.PanelProbe;
import com.craftysearch.client.gui.PanelProbe.Point;
import com.craftysearch.client.highlight.Highlights;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.display.RecipeDisplayId;
import net.minecraft.world.level.block.Blocks;

import java.util.List;
import java.util.Random;

import static com.craftysearch.test.Game.check;
import static com.craftysearch.test.Game.named;
import static com.craftysearch.test.Game.stack;
import static com.craftysearch.test.Hands.CTRL;
import static com.craftysearch.test.Hands.LEFT;
import static com.craftysearch.test.Hands.MIDDLE;
import static com.craftysearch.test.Hands.NONE;
import static com.craftysearch.test.Hands.RIGHT;
import static com.craftysearch.test.Hands.SHIFT;

/** What the panel and the recipe book do in both modes, with containers within reach. */
final class PanelCases {
    private PanelCases() {
    }

    static void add(Cases cases) {
        cases.add("counts add up over containers", PanelCases::counts);
        cases.add("click takes a stack onto the cursor, again into the inventory", PanelCases::clickTakes);
        cases.add("a held stack goes back with a click, one with a right-click", PanelCases::heldGoesBack);
        cases.add("shift-click takes a stack into the inventory", PanelCases::shiftClickTakes);
        cases.add("shift-right-click takes all that fits", PanelCases::takeAll);
        cases.add("right-click takes one when set to", PanelCases::takeOne);
        cases.add("right-click opens the container", PanelCases::open);
        cases.add("middle-click shows where it is", PanelCases::showWhere);
        cases.add("scroll takes and puts back one, with Ctrl a stack", PanelCases::scroll);
        cases.add("scroll over an inventory stack", PanelCases::scrollInventory);
        cases.add("Q throws one, Ctrl+Q a stack", PanelCases::throwing);
        cases.add("shift-click puts an inventory stack away", PanelCases::shiftClickPutsAway);
        cases.add("shift-double-click puts every stack away", PanelCases::shiftDoubleClick);
        cases.add("shift-drag over tiles takes a stack of each", PanelCases::dragTiles);
        cases.add("shift-drag over the inventory puts stacks away", PanelCases::dragInventory);
        cases.add("put-away follows matches, then the copper chest", PanelCases::putAwayTargets);
        cases.add("a double chest is one container", PanelCases::doubleChest);
        cases.add("Leave one keeps one in each container", PanelCases::leaveOneContainer);
        cases.add("Leave one keeps one in each slot", PanelCases::leaveOneSlot);
        cases.add("Leave one holds for crafting", PanelCases::leaveOneCrafting);
        cases.add("a recipe uses storage", PanelCases::craft);
        cases.add("shift-click crafts as many as possible", PanelCases::craftMax);
        cases.add("a recipe crafts its intermediates first", PanelCases::intermediates);
        cases.add("each click on a recipe crafts one set, with plenty in the inventory", PanelCases::oneSetPerClick);
        cases.add("crafting at a table keeps the table open", PanelCases::craftAtTable);
        cases.add("without craft into inventory the recipe goes into the grid", PanelCases::craftIntoGrid);
        cases.add("enchanted, damaged and renamed items are never ingredients", PanelCases::specialItems);
        cases.add("a full inventory with room in a matching stack still crafts", PanelCases::craftIntoPartialStack);
        cases.add("a take with a full inventory leaves everything in place", PanelCases::takeWithoutSpace);
        cases.add("items only in shulker boxes: the box comes out", PanelCases::boxed);
        cases.add("a click on a recipe crafts it, a right-click shows it", PanelCases::recipeButtons);
        cases.add("random actions lose nothing", PanelCases::randomActions);
    }

    private static void counts(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 64), stack(Items.COBBLESTONE, 36), stack(Items.DIAMOND, 5));
        BlockPos barrel = g.container(Blocks.BARREL, g.at(-2, 0, 0), stack(Items.COBBLESTONE, 10));
        BlockPos hopper = g.container(Blocks.HOPPER, g.at(0, 0, 2), stack(Items.REDSTONE, 7));
        g.know(chest, barrel, hopper);
        g.give(9, stack(Items.DIAMOND, 2));
        g.openInventory();
        g.eventuallyShown(Items.COBBLESTONE, 110);
        g.eventuallyShown(Items.DIAMOND, 5);
        g.eventuallyShown(Items.REDSTONE, 7);
        g.settings(c -> c.includeInventory = true);
        g.eventuallyShown(Items.DIAMOND, 7);
    }

    private static void clickTakes(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 64), stack(Items.COBBLESTONE, 64), stack(Items.COBBLESTONE, 10));
        g.know(chest);
        g.openInventory();
        g.hands.click(g.tile(Items.COBBLESTONE), LEFT, NONE);
        g.settle();
        check("on the cursor", "64 cobblestone", g.carried());
        check("left in the chest", 74, g.count(chest, Items.COBBLESTONE));
        g.hands.click(g.tile(Items.COBBLESTONE), LEFT, NONE);
        g.settle();
        check("still on the cursor", "64 cobblestone", g.carried());
        check("in the inventory", 64, g.has(Items.COBBLESTONE));
        check("left in the chest", 10, g.count(chest, Items.COBBLESTONE));
        g.eventuallyShown(Items.COBBLESTONE, 10);
    }

    private static void heldGoesBack(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 64), stack(Items.COBBLESTONE, 20));
        g.know(chest);
        g.openInventory();
        g.hands.click(g.tile(Items.COBBLESTONE), LEFT, NONE);
        g.settle();
        check("on the cursor", "64 cobblestone", g.carried());
        g.hands.click(g.emptyPanelSpot(), RIGHT, NONE);
        g.settle();
        check("one stored", "63 cobblestone", g.carried());
        check("in the chest", 21, g.count(chest, Items.COBBLESTONE));
        g.hands.click(g.emptyPanelSpot(), LEFT, NONE);
        g.settle();
        check("all stored", "", g.carried());
        check("in the chest", 84, g.count(chest, Items.COBBLESTONE));
        check("none in the inventory", 0, g.has(Items.COBBLESTONE));
    }

    private static void shiftClickTakes(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 64), stack(Items.COBBLESTONE, 30));
        g.know(chest);
        g.openInventory();
        g.hands.click(g.tile(Items.COBBLESTONE), LEFT, SHIFT);
        g.settle();
        check("on the cursor", "", g.carried());
        check("in the inventory", 64, g.has(Items.COBBLESTONE));
        check("left in the chest", 30, g.count(chest, Items.COBBLESTONE));
    }

    private static void takeAll(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 64), stack(Items.COBBLESTONE, 64), stack(Items.DIRT, 5));
        BlockPos barrel = g.container(Blocks.BARREL, g.at(-2, 0, 0), stack(Items.COBBLESTONE, 40));
        g.know(chest, barrel);
        g.openInventory();
        g.hands.click(g.tile(Items.COBBLESTONE), RIGHT, SHIFT);
        g.settle();
        check("in the inventory", 168, g.has(Items.COBBLESTONE));
        check("left in the chest", 0, g.count(chest, Items.COBBLESTONE));
        check("left in the barrel", 0, g.count(barrel, Items.COBBLESTONE));
        check("the rest untouched", 5, g.count(chest, Items.DIRT));
    }

    private static void takeOne(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 12));
        g.know(chest);
        g.settings(c -> c.mouse.rightClick = ClientConfig.TileClick.TAKE_ONE);
        g.openInventory();
        g.hands.click(g.tile(Items.COBBLESTONE), RIGHT, NONE);
        g.settle();
        check("on the cursor", "1 cobblestone", g.carried());
        g.hands.click(g.tile(Items.COBBLESTONE), RIGHT, NONE);
        g.settle();
        check("on the cursor", "2 cobblestone", g.carried());
        check("left in the chest", 10, g.count(chest, Items.COBBLESTONE));
    }

    private static void showWhere(Game g) {
        BlockPos one = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 10), stack(Items.DIRT, 3));
        BlockPos two = g.chest(g.at(-2, 0, 0), stack(Items.DIRT, 4));
        g.know(one, two);
        g.openInventory();
        g.eventuallyShown(Items.DIRT, 7);
        g.hands.click(g.tile(Items.COBBLESTONE), MIDDLE, NONE);
        check("one", "Highlighting 1 container with Cobblestone", g.message());
        g.waitFor("its marker", mc -> Highlights.markers().size() == 1);
        g.hands.click(g.tile(Items.DIRT), MIDDLE, NONE);
        check("two", "Highlighting 2 containers with Dirt", g.message());
        g.waitFor("their markers", mc -> Highlights.markers().size() == 2);
        check("nothing moved", List.of("0: 10 cobblestone", "1: 3 dirt"), g.slots(one));
    }

    private static void open(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 12));
        g.know(chest);
        g.openInventory();
        g.hands.click(g.tile(Items.COBBLESTONE), RIGHT, NONE);
        g.waitFor("the chest's screen", mc -> mc.gui.screen() instanceof ContainerScreen s
                && s.getMenu().getContainer().getItem(0).is(Items.COBBLESTONE));
    }

    private static void scroll(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 64), stack(Items.COBBLESTONE, 64), stack(Items.COBBLESTONE, 40));
        g.know(chest);
        g.openInventory();
        g.hands.scroll(g.tile(Items.COBBLESTONE), -1, NONE);
        g.settle();
        check("one taken", 1, g.has(Items.COBBLESTONE));
        g.hands.scroll(g.tile(Items.COBBLESTONE), -3, NONE);
        g.settle();
        check("three more taken", 4, g.has(Items.COBBLESTONE));
        g.hands.scroll(g.tile(Items.COBBLESTONE), 1, NONE);
        g.settle();
        check("one put back", 3, g.has(Items.COBBLESTONE));
        check("in the chest", 165, g.count(chest, Items.COBBLESTONE));
        g.hands.scroll(g.tile(Items.COBBLESTONE), -1, CTRL);
        g.settle();
        check("a stack taken", 67, g.has(Items.COBBLESTONE));
        g.hands.scroll(g.tile(Items.COBBLESTONE), 2, CTRL);
        g.settle();
        check("both stacks put back", 0, g.has(Items.COBBLESTONE));
        check("in the chest", 168, g.count(chest, Items.COBBLESTONE));
        check("nothing on the cursor", "", g.carried());
    }

    private static void scrollInventory(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 30));
        g.know(chest);
        g.give(10, stack(Items.COBBLESTONE, 5));
        g.openInventory();
        g.tile(Items.COBBLESTONE);
        g.hands.scroll(g.inventorySlot(10), -2, NONE);
        g.settle();
        check("two more in that stack", 7, g.slotCount(10));
        g.hands.scroll(g.inventorySlot(10), 3, NONE);
        g.settle();
        check("three put away from it", 4, g.slotCount(10));
        check("in the chest", 31, g.count(chest, Items.COBBLESTONE));
    }

    private static void throwing(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 64), stack(Items.COBBLESTONE, 64));
        g.know(chest);
        g.openInventory();
        g.hands.key(g.tile(Items.COBBLESTONE), InputConstants.KEY_Q, NONE);
        g.settle();
        check("left in the chest", 127, g.count(chest, Items.COBBLESTONE));
        g.hands.key(g.tile(Items.COBBLESTONE), InputConstants.KEY_Q, CTRL);
        g.settle();
        check("left in the chest", 63, g.count(chest, Items.COBBLESTONE));
        // Thrown at the player's feet, so some may be picked up again by now.
        check("nothing lost", 65, g.dropped(Items.COBBLESTONE) + g.has(Items.COBBLESTONE));
    }

    private static void shiftClickPutsAway(Game g) {
        BlockPos other = g.chest(g.at(2, 0, 0), stack(Items.DIRT, 1));
        BlockPos chest = g.chest(g.at(-2, 0, 0), stack(Items.COBBLESTONE, 60));
        g.know(other, chest);
        g.give(12, stack(Items.COBBLESTONE, 20));
        g.openInventory();
        g.tile(Items.COBBLESTONE);
        g.hands.click(g.inventorySlot(12), LEFT, SHIFT);
        g.settle();
        check("in the chest that has it", 80, g.count(chest, Items.COBBLESTONE));
        check("the partial stack filled first", List.of("0: 64 cobblestone", "1: 16 cobblestone"), g.slots(chest));
        check("none in the other", 0, g.count(other, Items.COBBLESTONE));
        check("none left", 0, g.has(Items.COBBLESTONE));
    }

    private static void shiftDoubleClick(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 1));
        g.know(chest);
        g.give(9, stack(Items.COBBLESTONE, 64));
        g.give(11, stack(Items.COBBLESTONE, 64));
        g.give(3, stack(Items.COBBLESTONE, 10));
        g.give(13, stack(Items.DIRT, 10));
        g.openInventory();
        g.tile(Items.COBBLESTONE);
        Point slot = g.inventorySlot(9);
        g.hands.press(slot, LEFT, SHIFT);
        g.hands.release(LEFT, SHIFT);
        g.hands.press(slot, LEFT, SHIFT);
        g.hands.release(LEFT, SHIFT);
        g.settle();
        check("all of it stored", 139, g.count(chest, Items.COBBLESTONE));
        check("other items stay", 10, g.has(Items.DIRT));
    }

    private static void dragTiles(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 64), stack(Items.DIRT, 50), stack(Items.SAND, 40), stack(Items.GRAVEL, 5));
        g.know(chest);
        g.openInventory();
        g.hands.press(g.tile(Items.COBBLESTONE), LEFT, SHIFT);
        g.hands.dragTo(g.tile(Items.DIRT));
        g.hands.dragTo(g.tile(Items.SAND));
        g.hands.release(LEFT, SHIFT);
        g.settle();
        check("cobblestone", 64, g.has(Items.COBBLESTONE));
        check("dirt", 50, g.has(Items.DIRT));
        check("sand", 40, g.has(Items.SAND));
        check("gravel stays", 0, g.has(Items.GRAVEL));
    }

    private static void dragInventory(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 1), stack(Items.DIRT, 1), stack(Items.SAND, 1));
        g.know(chest);
        g.give(9, stack(Items.COBBLESTONE, 10));
        g.give(10, stack(Items.DIRT, 11));
        g.give(11, stack(Items.SAND, 12));
        g.give(12, stack(Items.SAND, 13));
        g.openInventory();
        g.tile(Items.COBBLESTONE);
        g.hands.press(g.inventorySlot(9), LEFT, SHIFT);
        g.hands.dragTo(g.inventorySlot(10));
        g.hands.dragTo(g.inventorySlot(11));
        g.hands.release(LEFT, SHIFT);
        g.settle();
        check("cobblestone", 11, g.count(chest, Items.COBBLESTONE));
        check("dirt", 12, g.count(chest, Items.DIRT));
        check("sand", 13, g.count(chest, Items.SAND));
        check("the stack not passed over stays", 13, g.slotCount(12));
    }

    private static void putAwayTargets(Game g) {
        BlockPos empty = g.chest(g.at(1, 0, 1));
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 3));
        BlockPos copper = g.container(Game.block("copper_chest"), g.at(-2, 0, 0));
        g.know(empty, chest, copper);
        g.give(9, stack(Items.COBBLESTONE, 10));
        g.give(10, stack(Items.DIAMOND, 4));
        g.openInventory();
        g.tile(Items.COBBLESTONE);
        g.hands.click(g.inventorySlot(9), LEFT, SHIFT);
        g.settle();
        g.hands.click(g.inventorySlot(10), LEFT, SHIFT);
        g.settle();
        check("with its own kind", 13, g.count(chest, Items.COBBLESTONE));
        check("nothing like it: the copper chest", 4, g.count(copper, Items.DIAMOND));
        check("the nearer empty chest stays empty", List.of(), g.slots(empty));
    }

    private static void doubleChest(Game g) {
        BlockPos chest = g.doubleChest(g.at(1, 0, 2), stack(Items.COBBLESTONE, 64));
        g.fill(chest, stack(Items.COBBLESTONE, 30));
        g.know(chest);
        g.give(9, stack(Items.COBBLESTONE, 64));
        g.openInventory();
        g.eventuallyShown(Items.COBBLESTONE, 94);
        check("one container", 1, g.totals().stream().filter(t -> t.display().is(Items.COBBLESTONE)).findFirst().orElseThrow().looseContainers());
        g.hands.click(g.inventorySlot(9), LEFT, SHIFT);
        g.settle();
        check("the partial stack in the second half filled up, the rest at the top",
                List.of("0: 64 cobblestone", "1: 30 cobblestone"), g.slots(chest.east()));
        check("the second half", List.of("0: 64 cobblestone"), g.slots(chest));
    }

    private static void leaveOneContainer(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 64), stack(Items.COBBLESTONE, 20), stack(Items.IRON_SWORD, 1));
        BlockPos barrel = g.container(Blocks.BARREL, g.at(-2, 0, 0), stack(Items.COBBLESTONE, 8));
        g.know(chest, barrel);
        g.settings(c -> c.leaveOne = LeaveOne.EACH_CONTAINER);
        g.openInventory();
        g.hands.click(g.tile(Items.COBBLESTONE), RIGHT, SHIFT);
        g.settle();
        check("left in the chest", 1, g.count(chest, Items.COBBLESTONE));
        check("left in the barrel", 1, g.count(barrel, Items.COBBLESTONE));
        check("taken", 90, g.has(Items.COBBLESTONE));
        g.hands.click(g.tile(Items.COBBLESTONE), LEFT, SHIFT);
        g.settle();
        check("nothing more to take", 90, g.has(Items.COBBLESTONE));
        g.hands.click(g.tile(Items.IRON_SWORD), LEFT, SHIFT);
        g.settle();
        check("unstackable items are taken", 1, g.has(Items.IRON_SWORD));
    }

    private static void leaveOneSlot(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 64), stack(Items.COBBLESTONE, 20), stack(Items.COBBLESTONE, 1));
        g.know(chest);
        g.settings(c -> c.leaveOne = LeaveOne.EACH_SLOT);
        g.openInventory();
        g.hands.click(g.tile(Items.COBBLESTONE), RIGHT, SHIFT);
        g.settle();
        check("one in each slot", List.of("0: 1 cobblestone", "1: 1 cobblestone", "2: 1 cobblestone"), g.slots(chest));
        check("taken", 82, g.has(Items.COBBLESTONE));
    }

    private static void leaveOneCrafting(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COAL, 3), stack(Items.STICK, 10));
        g.know(chest);
        g.settings(c -> c.leaveOne = LeaveOne.EACH_CONTAINER);
        g.openInventory();
        g.craft(g.recipe(Items.TORCH, 2), true);
        g.settle();
        check("two crafts", 8, g.has(Items.TORCH));
        check("one coal kept", 1, g.count(chest, Items.COAL));
        g.craft(g.recipe(Items.TORCH, 2), false);
        g.settle();
        check("no more", 8, g.has(Items.TORCH));
        check("one coal still kept", 1, g.count(chest, Items.COAL));
    }

    private static void craft(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COAL, 5), stack(Items.STICK, 5));
        g.know(chest);
        g.openInventory();
        g.craft(g.recipe(Items.TORCH, 2), false);
        g.settle();
        check("made", 4, g.has(Items.TORCH));
        check("coal used", 4, g.count(chest, Items.COAL) + g.has(Items.COAL));
        check("sticks used", 4, g.count(chest, Items.STICK) + g.has(Items.STICK));
        check("only what was needed left the chest", 4, g.count(chest, Items.COAL));
    }

    private static void craftMax(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COAL, 40), stack(Items.STICK, 33));
        g.know(chest);
        g.openInventory();
        g.craft(g.recipe(Items.TORCH, 2), true);
        g.settle();
        check("made", 132, g.has(Items.TORCH));
        check("coal left", 7, g.count(chest, Items.COAL) + g.has(Items.COAL));
        check("sticks left", 0, g.count(chest, Items.STICK) + g.has(Items.STICK));
    }

    static void oneSetPerClick(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.OAK_PLANKS, 64));
        g.know(chest);
        g.give(9, stack(Items.OAK_PLANKS, 64));
        g.openInventory();
        // IPN's Continuous crafting fills the grid again two ticks after a craft, which is after the job when the game lags.
        Lag.on();
        for (int click = 1; click <= 2; click++) {
            g.craft(g.recipe(Items.CRAFTING_TABLE, 2), false);
            g.settle();
            check("after click " + click, click, g.has(Items.CRAFTING_TABLE));
        }
        check("planks left", 128 - 2 * 4, g.has(Items.OAK_PLANKS) + g.count(chest, Items.OAK_PLANKS));
    }

    private static void intermediates(Game g) {
        // Logs to planks to sticks to torches.
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.OAK_LOG, 3), stack(Items.COAL, 2));
        g.know(chest);
        g.openInventory();
        g.craft(g.recipe(Items.TORCH, 2), false);
        g.settle();
        check("torches", 4, g.has(Items.TORCH));
        check("one log used", 2, g.count(chest, Items.OAK_LOG) + g.has(Items.OAK_LOG));
        check("coal left", 1, g.count(chest, Items.COAL) + g.has(Items.COAL));
        check("spare planks", 2, g.has(Items.OAK_PLANKS));
        check("spare sticks", 3, g.has(Items.STICK));
    }

    private static void craftAtTable(Game g) {
        BlockPos table = g.at(0, 0, -2);
        g.block(table, Blocks.CRAFTING_TABLE.defaultBlockState());
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.IRON_INGOT, 6), stack(Items.STICK, 4));
        g.know(chest);
        g.openTable(table);
        g.craft(g.recipe(Items.IRON_PICKAXE, 3), false);
        g.settle();
        check("made", 1, g.has(Items.IRON_PICKAXE));
        check("iron left", 3, g.count(chest, Items.IRON_INGOT) + g.has(Items.IRON_INGOT));
        check("still at the table", g.onClient(mc -> mc.gui.screen() instanceof CraftingScreen
                && mc.player.containerMenu == ((CraftingScreen) mc.gui.screen()).getMenu()));
        g.craft(g.recipe(Items.IRON_PICKAXE, 3), false);
        g.settle();
        check("and again", 2, g.has(Items.IRON_PICKAXE));
    }

    private static void craftIntoGrid(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COAL, 5), stack(Items.STICK, 5));
        g.know(chest);
        g.settings(c -> c.craftToInventory = false);
        g.openInventory();
        RecipeDisplayId torch = g.recipe(Items.TORCH, 2);
        g.craft(torch, false);
        g.settle();
        check("nothing crafted yet", 0, g.has(Items.TORCH));
        check("the result is waiting", "4 torch", g.onServer(server -> Game.describe(Game.player(server).inventoryMenu.getResultSlot().getItem())));
        g.craft(torch, false);
        g.settle();
        check("a second set", 3, g.count(chest, Items.COAL) + g.has(Items.COAL));
    }

    private static void specialItems(Game g) {
        ItemStack sword = stack(Items.IRON_SWORD, 1);
        sword.setDamageValue(20);
        BlockPos chest = g.chest(g.at(2, 0, 0), named(Items.COAL, 5, "Keepsake"), stack(Items.STICK, 5), sword);
        g.know(chest);
        g.openInventory();
        g.tile(Items.STICK);
        g.craft(g.recipe(Items.TORCH, 2), false);
        g.settle();
        check("nothing made", 0, g.has(Items.TORCH));
        check("the renamed coal stays", 5, g.count(chest, Items.COAL));
        check("the sticks stay", 5, g.count(chest, Items.STICK));
    }

    private static void craftIntoPartialStack(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.IRON_INGOT, 5));
        g.know(chest);
        // No empty slot, but the second ingot fits on the first, and the shears go where they were.
        g.fillInventory(0, 36, stack(Items.DIRT, 64));
        g.give(9, stack(Items.IRON_INGOT, 1));
        g.openInventory();
        g.craft(g.recipe(Items.SHEARS, 2), false);
        g.settle();
        check("made", 1, g.has(Items.SHEARS));
        check("one ingot from the chest", 4, g.count(chest, Items.IRON_INGOT));
        check("none left over", 0, g.has(Items.IRON_INGOT));
    }

    private static void takeWithoutSpace(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 64));
        g.know(chest);
        g.fillInventory(0, 36, stack(Items.DIRT, 64));
        g.openInventory();
        g.hands.click(g.tile(Items.COBBLESTONE), LEFT, SHIFT);
        g.settle();
        check("still in the chest", 64, g.count(chest, Items.COBBLESTONE));
        check("nothing on the ground", 0, g.dropped(Items.COBBLESTONE) + g.dropped(Items.DIRT));
        check("told why", "Not enough inventory space", g.message());
        check("inventory as it was", 36 * 64, g.has(Items.DIRT));
    }

    private static void boxed(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.DIRT, 1),
                Game.box(Items.SHULKER_BOX, stack(Items.DIAMOND, 7)), Game.box(Game.item("blue_shulker_box"), stack(Items.DIAMOND, 30)));
        g.know(chest);
        g.openInventory();
        g.eventuallyShown(Items.DIAMOND, 37);
        g.hands.click(g.tile(Items.DIAMOND), LEFT, SHIFT);
        g.settle();
        check("the fuller box came out", 1, g.has(Game.item("blue_shulker_box")));
        check("the other stays", 1, g.count(chest, Items.SHULKER_BOX));
        check("no loose diamonds", 0, g.has(Items.DIAMOND));
    }
    /** Whatever the player does and however fast, every item is somewhere. */
    private static void randomActions(Game g) {
        Item[] items = {Items.COBBLESTONE, Items.ENDER_PEARL, Items.IRON_SWORD, Items.DIRT};
        BlockPos[] containers = {
                g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 64), stack(Items.COBBLESTONE, 30), stack(Items.ENDER_PEARL, 16), stack(Items.IRON_SWORD, 1)),
                g.doubleChest(g.at(-1, 0, 2), stack(Items.COBBLESTONE, 64), stack(Items.ENDER_PEARL, 9), stack(Items.DIRT, 64)),
                g.container(Blocks.BARREL, g.at(-2, 0, 0), stack(Items.IRON_SWORD, 1), stack(Items.DIRT, 20), stack(Items.COBBLESTONE, 7))};
        BlockPos[] all = {containers[0], containers[1], containers[1].east(), containers[2]};
        g.know(containers);
        g.settings(c -> c.mouse.rightClick = ClientConfig.TileClick.TAKE_ONE);
        // Little room, so many of these don't fit.
        g.fillInventory(0, 30, stack(Items.GRAVEL, 64));
        g.give(30, stack(Items.COBBLESTONE, 60));
        g.openInventory();
        g.tile(Items.COBBLESTONE);
        int[] before = new int[items.length];
        for (int i = 0; i < items.length; i++) before[i] = g.everywhere(items[i], all);
        Random random = new Random(42);
        StringBuilder done = new StringBuilder();
        for (int round = 0; round < 14; round++) {
            for (int burst = random.nextInt(3); burst >= 0; burst--) {
                Item item = items[random.nextInt(items.length)];
                Point tile = g.onClient(mc -> PanelProbe.tile(mc, Game.of(item)));
                Point at = tile == null ? g.emptyPanelSpot() : tile;
                int slot = 30 + random.nextInt(6);
                int action = random.nextInt(9);
                done.append(' ').append(action).append(item);
                switch (action) {
                    case 0 -> g.hands.click(at, LEFT, NONE);
                    case 1 -> g.hands.click(at, LEFT, SHIFT);
                    case 2 -> g.hands.click(at, RIGHT, NONE);
                    case 3 -> g.hands.click(at, RIGHT, SHIFT);
                    case 4 -> g.hands.scroll(at, random.nextBoolean() ? 2 : -3, random.nextBoolean() ? CTRL : NONE);
                    case 5 -> g.hands.click(g.inventorySlot(slot), LEFT, SHIFT);
                    case 6 -> g.hands.scroll(g.inventorySlot(slot), random.nextBoolean() ? 1 : -2, NONE);
                    case 7 -> g.hands.click(g.emptyPanelSpot(), random.nextBoolean() ? LEFT : RIGHT, NONE);
                    default -> g.hands.key(at, InputConstants.KEY_Q, random.nextBoolean() ? CTRL : NONE);
                }
            }
            g.settle();
            for (int i = 0; i < items.length; i++) check(items[i] + " after" + done, before[i], g.everywhere(items[i], all));
        }
        check("the rest of the inventory", 30 * 64, g.everywhere(Items.GRAVEL, all));
    }

    /** A real click on the recipe book's button, then a right-click for the ghost. */
    private static void recipeButtons(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COAL, 5), stack(Items.STICK, 5));
        g.know(chest);
        g.openInventory();
        Point torch = g.recipeButton(Items.TORCH, "torch");
        g.hands.click(torch, LEFT, NONE);
        g.settle();
        check("a left-click crafts", 4, g.has(Items.TORCH));
        g.settings(c -> c.craftToInventory = false);
        g.hands.click(torch, LEFT, NONE);
        g.settle();
        check("in the grid", 3, g.count(chest, Items.COAL));
        g.hands.click(torch, RIGHT, NONE);
        g.settle();
        check("a right-click shows the ghost", true, g.ghosts() >= 2);
        check("and crafts nothing", 4, g.has(Items.TORCH));
        check("the grid's items are back in the inventory", 1, g.has(Items.COAL));
        check("nothing more left the chest", 3, g.count(chest, Items.COAL));
    }
}
