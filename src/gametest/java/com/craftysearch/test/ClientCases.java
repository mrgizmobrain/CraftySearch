package com.craftysearch.test;

import com.craftysearch.client.background.BackgroundAccess;
import com.craftysearch.client.background.BackgroundJobs;
import com.craftysearch.client.config.ClientConfig;
import com.craftysearch.client.gui.PanelProbe;
import com.craftysearch.client.highlight.Highlights;
import com.craftysearch.client.memory.ContainerMemory;
import com.craftysearch.client.memory.MemoryEntry;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.display.RecipeDisplayId;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.List;

import static com.craftysearch.test.Game.check;
import static com.craftysearch.test.Game.stack;
import static com.craftysearch.test.Hands.LEFT;
import static com.craftysearch.test.Hands.NONE;
import static com.craftysearch.test.Hands.RIGHT;
import static com.craftysearch.test.Hands.SHIFT;

/** What only happens on a server without the mod: remembered containers, opened out of sight. */
final class ClientCases {
    private ClientCases() {
    }

    static void add(Cases cases) {
        cases.add("a container is remembered once opened, and forgotten once gone", ClientCases::remembers);
        cases.add("changes made in an open container are remembered", ClientCases::remembersChanges);
        cases.add("out of reach: a click shows where instead", ClientCases::outOfReach);
        cases.add("a recipe needing storage out of reach is tinted", ClientCases::recipeOutOfReach);
        cases.add("shift-click on the sort button reads every container in reach", ClientCases::checkAll);
        cases.add("a chest minecart is storage", ClientCases::minecart);
        cases.add("a nearly full inventory takes what fits", ClientCases::nearlyFull);
        for (int wait = 1; wait < 24; wait += 4) {
            int ticks = wait;
            cases.add("closing the inventory " + ticks + " ticks into a take loses nothing", g -> interrupted(g, ticks));
        }
        cases.add("the box within reach is taken, not a fuller one out of reach", ClientCases::boxWithinReach);
        cases.add("a drag over tiles takes those that fit", ClientCases::dragSomeFit);
        cases.add("a shulker box isn't offered to a shulker box", ClientCases::nestedBoxes);
        cases.add("Fast speed does the same", ClientCases::fast);
        cases.add("each click crafts one set at Fast speed too", ClientCases::oneSetPerClickFast);
        cases.add("with All interactions off nothing is opened", ClientCases::noInteractions);
        cases.add("someone else's visit marks the container", ClientCases::othersVisit);
        cases.add("with Recheck used on, it's read again after someone else's visit", ClientCases::recheck);
        cases.add("only the container's own sounds are hidden, and only for a while", ClientCases::sounds);
    }

    private static void remembers(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 10));
        g.openInventory();
        check("unknown before", 0L, g.shown(Items.COBBLESTONE));
        g.closeScreen();
        g.look(chest);
        check("remembered", 10, g.rememberedCount(chest, Items.COBBLESTONE));
        g.openInventory();
        g.eventuallyShown(Items.COBBLESTONE, 10);
        g.fill(chest, net.minecraft.world.item.ItemStack.EMPTY);
        g.block(chest, Blocks.AIR.defaultBlockState());
        g.waitFor("the chest to be forgotten", mc -> PanelProbe.tiles(mc).isEmpty());
        check("no memory of it", true, g.remembered(chest) == null);
    }

    private static void remembersChanges(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 10));
        g.give(9, stack(Items.DIRT, 5));
        check("opened", g.open(chest));
        g.waitFor("the chest", mc -> mc.gui.screen() instanceof ContainerScreen);
        g.hands.click(g.inventorySlot(9), LEFT, SHIFT);
        g.ticks(3);
        g.closeScreen();
        check("dirt remembered", 5, g.rememberedCount(chest, Items.DIRT));
    }

    private static void outOfReach(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 10));
        g.look(chest);
        g.move(-12, 0);
        g.openInventory();
        g.hands.click(g.tile(Items.COBBLESTONE), LEFT, NONE);
        g.settle();
        check("nothing taken", 10, g.count(chest, Items.COBBLESTONE));
        check("told", "Cobblestone is out of reach: highlighting where it is", g.message());
        check("shown", true, g.onClient(mc -> Highlights.target() != null));
    }

    private static void recipeOutOfReach(Game g) {
        BlockPos near = g.chest(g.at(-6, 0, 0), stack(Items.STICK, 5));
        BlockPos far = g.chest(g.at(2, 0, 0), stack(Items.COAL, 5));
        g.look(far);
        g.move(-8, 0);
        g.look(near);
        g.openInventory();
        RecipeDisplayId torch = g.recipe(Items.TORCH, 2);
        check("tinted", true, g.outOfReach(torch));
        g.craft(torch, false);
        g.settle();
        check("nothing made", 0, g.has(Items.TORCH));
        check("told", "Some ingredients are in storage out of reach", g.message());
        check("nothing moved", List.of("0: 5 stick"), g.slots(near));
        g.closeScreen();
        // Between the two, both are within reach.
        g.move(-2, 0);
        g.openInventory();
        check("craftable", true, g.craftable(torch));
        check("not tinted any more", false, g.outOfReach(torch));
        g.craft(torch, false);
        g.settle();
        check("made", 4, g.has(Items.TORCH));
    }

    private static void checkAll(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 10));
        BlockPos pair = g.doubleChest(g.at(-1, 0, 2), stack(Items.DIRT, 7));
        BlockPos barrel = g.container(Blocks.BARREL, g.at(0, 0, -2), stack(Items.SAND, 3));
        BlockPos blocked = g.chest(g.at(-2, 0, -1), stack(Items.GRAVEL, 3));
        g.block(blocked.above(), Blocks.STONE.defaultBlockState());
        BlockPos far = g.chest(g.at(9, 0, 0), stack(Items.DIAMOND, 3));
        g.openInventory();
        g.hands.click(g.onClient(PanelProbe::sortButtonAt), LEFT, SHIFT);
        g.settle();
        check("chest", 10, g.rememberedCount(chest, Items.COBBLESTONE));
        check("double chest", 7, g.rememberedCount(pair, Items.DIRT));
        check("barrel", 3, g.rememberedCount(barrel, Items.SAND));
        check("a chest that can't open isn't tried", true, g.remembered(blocked) == null);
        check("nor one out of reach", true, g.remembered(far) == null);
        g.eventuallyShown(Items.COBBLESTONE, 10);
        check("still in the inventory screen", g.onClient(PanelProbe::isShown));
    }

    private static void minecart(Game g) {
        g.server(server -> {
            MinecartChest cart = EntityTypes.CHEST_MINECART.create(Game.player(server).level(), EntitySpawnReason.COMMAND);
            cart.setPos(Vec3.atBottomCenterOf(g.at(2, 0, 0)));
            cart.setItem(0, stack(Items.COBBLESTONE, 40));
            Game.player(server).level().addFreshEntity(cart);
        });
        g.ticks(10);
        g.context.getInput().lookAt(g.at(2, 0, 0));
        g.ticks(2);
        g.context.getInput().pressKey(options -> options.keyUse);
        g.waitFor("the cart's screen", mc -> mc.gui.screen() instanceof ContainerScreen s && s.getMenu().getStateId() != 0);
        g.closeScreen();
        check("the cart is remembered", 1, g.onClient(mc -> ContainerMemory.get().entries(mc.level.dimension()).size()));
        g.openInventory();
        g.eventuallyShown(Items.COBBLESTONE, 40);
        g.hands.click(g.tile(Items.COBBLESTONE), LEFT, SHIFT);
        g.settle();
        check("taken from the cart", 40, g.has(Items.COBBLESTONE));
    }

    private static void nearlyFull(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 64), stack(Items.COBBLESTONE, 64), stack(Items.COBBLESTONE, 64));
        g.look(chest);
        g.fillInventory(0, 36, stack(Items.DIRT, 64));
        g.give(20, stack(Items.COBBLESTONE, 50));
        g.openInventory();
        g.hands.click(g.tile(Items.COBBLESTONE), LEFT, SHIFT);
        g.settle();
        check("nothing lost", 242, g.everywhere(Items.COBBLESTONE, chest));
        check("nothing on the ground", 0, g.dropped(Items.COBBLESTONE) + g.dropped(Items.DIRT));
        g.give(21, stack(Items.AIR, 0));
        g.hands.click(g.tile(Items.COBBLESTONE), RIGHT, SHIFT);
        g.settle();
        check("everything that fits", 128, g.has(Items.COBBLESTONE));
        check("the rest is still there", 114, g.count(chest, Items.COBBLESTONE));
        check("nothing on the ground", 0, g.dropped(Items.COBBLESTONE) + g.dropped(Items.DIRT));
    }

    private static void interrupted(Game g, int wait) {
        BlockPos[] chests = new BlockPos[4];
        for (int i = 0; i < chests.length; i++) {
            chests[i] = g.chest(g.at(-2 + i, 0, i % 2 == 0 ? 2 : -2), stack(Items.COBBLESTONE, 64), stack(Items.COBBLESTONE, 64));
        }
        g.look(chests);
        g.openInventory();
        g.hands.click(g.tile(Items.COBBLESTONE), RIGHT, SHIFT);
        g.ticks(wait);
        g.closeScreen();
        g.settle();
        check("all of it somewhere", 512, g.everywhere(Items.COBBLESTONE, chests));
        check("nothing on the ground", 0, g.dropped(Items.COBBLESTONE));
        g.openInventory();
        for (int slot = 0; slot < 36; slot++) {
            if (g.slotCount(slot) == 0) continue;
            g.hands.click(g.inventorySlot(slot), LEFT, SHIFT);
            g.settle();
        }
        check("all put back", 0, g.has(Items.COBBLESTONE));
        check("and nothing lost", 512, g.everywhere(Items.COBBLESTONE, chests));
    }

    private static void boxWithinReach(Game g) {
        BlockPos far = g.chest(g.at(2, 0, 0), Game.box(Game.item("blue_shulker_box"), stack(Items.DIAMOND, 30)));
        BlockPos near = g.chest(g.at(-10, 0, 0), Game.box(Items.SHULKER_BOX, stack(Items.DIAMOND, 7)));
        g.look(far);
        g.move(-12, 0);
        g.look(near);
        g.openInventory();
        g.eventuallyShown(Items.DIAMOND, 37);
        g.hands.click(g.tile(Items.DIAMOND), LEFT, SHIFT);
        g.settle();
        check("the box within reach", 1, g.has(Items.SHULKER_BOX));
    }

    private static void dragSomeFit(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 64), stack(Items.SAND, 40), stack(Items.GRAVEL, 30));
        g.look(chest);
        // Room for sand and gravel only.
        g.fillInventory(0, 36, stack(Items.DIRT, 64));
        g.give(9, stack(Items.SAND, 10));
        g.give(10, stack(Items.GRAVEL, 10));
        g.openInventory();
        g.hands.press(g.tile(Items.SAND), LEFT, SHIFT);
        g.hands.dragTo(g.tile(Items.COBBLESTONE));
        g.hands.dragTo(g.tile(Items.GRAVEL));
        g.hands.release(LEFT, SHIFT);
        g.settle();
        check("sand", 50, g.has(Items.SAND));
        check("gravel", 40, g.has(Items.GRAVEL));
        check("cobblestone stays", 64, g.count(chest, Items.COBBLESTONE));
    }

    private static void nestedBoxes(Game g) {
        BlockPos placed = g.container(Blocks.SHULKER_BOX, g.at(1, 0, 1), stack(Items.DIAMOND, 1));
        g.look(placed);
        g.give(9, Game.box(Items.SHULKER_BOX, stack(Items.DIAMOND, 5)));
        g.openInventory();
        g.eventuallyShown(Items.DIAMOND, 1);
        g.hands.click(g.inventorySlot(9), LEFT, SHIFT);
        check("no container opened for it", false, g.onClient(mc -> BackgroundJobs.isBusy()));
        g.settle();
        check("the placed box", List.of("0: 1 diamond"), g.slots(placed));
        check("the box stays with the player", 1, g.has(Items.SHULKER_BOX));
        check("told", "No container within reach has room for it", g.message());
    }

    private static void oneSetPerClickFast(Game g) {
        g.settings(c -> {
            c.clientOnly.antiCheatSafe = false;
            c.clientOnly.speed = ClientConfig.Speed.FAST;
        });
        PanelCases.oneSetPerClick(g);
    }

    private static void fast(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.OAK_LOG, 3), stack(Items.COAL, 2), stack(Items.COBBLESTONE, 64), stack(Items.COBBLESTONE, 64));
        g.look(chest);
        g.settings(c -> {
            c.clientOnly.antiCheatSafe = false;
            c.clientOnly.speed = ClientConfig.Speed.FAST;
        });
        g.openInventory();
        g.craft(g.recipe(Items.TORCH, 2), false);
        g.settle();
        check("torches", 4, g.has(Items.TORCH));
        check("spare planks", 2, g.has(Items.OAK_PLANKS));
        g.hands.click(g.tile(Items.COBBLESTONE), RIGHT, SHIFT);
        g.settle();
        check("all taken", 128, g.has(Items.COBBLESTONE));
    }

    private static void noInteractions(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 10), stack(Items.COAL, 5), stack(Items.STICK, 5));
        g.look(chest);
        g.settings(c -> c.clientOnly.enabled = false);
        g.openInventory();
        g.eventuallyShown(Items.COBBLESTONE, 10);
        RecipeDisplayId torch = g.recipe(Items.TORCH, 2);
        check("the recipe book is vanilla's", false, g.craftable(torch));
        g.craft(torch, false);
        g.hands.click(g.tile(Items.COBBLESTONE), LEFT, SHIFT);
        g.settle();
        check("nothing taken", 10, g.count(chest, Items.COBBLESTONE));
        check("nothing made", 0, g.has(Items.TORCH));
        check("shown instead", true, g.onClient(mc -> Highlights.target() != null));
    }

    private static void othersVisit(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 10));
        g.look(chest);
        // Past the time in which a visit could still be an echo of this player's own.
        g.ticks(130);
        check("not marked by the player's own visit", false, suspect(g, chest));
        visitedByOther(g, chest);
        g.eventually("marked", true, () -> suspect(g, chest));
        g.look(chest);
        check("reading it again clears the mark", false, suspect(g, chest));
    }

    private static void recheck(Game g) {
        BlockPos chest = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 10));
        g.look(chest);
        g.settings(c -> {
            c.clientOnly.antiCheatSafe = false;
            c.clientOnly.recheckUsed = true;
        });
        g.ticks(130);
        g.fill(chest, stack(Items.DIRT, 4));
        visitedByOther(g, chest);
        g.eventually("read again", 4, () -> g.rememberedCount(chest, Items.DIRT));
        check("not marked any more", false, suspect(g, chest));
    }

    private static void sounds(Game g) {
        BlockPos first = g.chest(g.at(2, 0, 0), stack(Items.COBBLESTONE, 10));
        BlockPos second = g.chest(g.at(-2, 0, 0), stack(Items.DIRT, 10));
        g.look(first, second);
        g.openInventory();
        g.hands.click(g.tile(Items.COBBLESTONE), LEFT, SHIFT);
        g.settle();
        check("the lid", true, muted(g, SoundSource.BLOCKS, first));
        check("someone walking over it", false, muted(g, SoundSource.PLAYERS, first));
        check("the other chest", false, muted(g, SoundSource.BLOCKS, second));
        // The first one's time is up while the second is still in use.
        g.ticks(50);
        g.hands.click(g.tile(Items.DIRT), LEFT, SHIFT);
        g.settle();
        g.ticks(30);
        check("the second, a moment later", true, muted(g, SoundSource.BLOCKS, second));
        check("the first, by then", false, muted(g, SoundSource.BLOCKS, first));
    }

    private static boolean muted(Game g, SoundSource source, BlockPos pos) {
        return g.onClient(mc -> BackgroundAccess.shouldMuteSound(source, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5));
    }

    private static void visitedByOther(Game g, BlockPos chest) {
        lid(g, chest, 1);
        g.ticks(5);
        lid(g, chest, 0);
    }

    /** What the client hears when {@code openers} players have the chest open. */
    private static void lid(Game g, BlockPos chest, int openers) {
        g.server(server -> Game.player(server).level().blockEvent(chest, Blocks.CHEST, 1, openers));
    }

    private static boolean suspect(Game g, BlockPos pos) {
        MemoryEntry entry = g.remembered(pos);
        return entry != null && entry.suspect();
    }
}
