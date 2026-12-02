package com.craftysearch.client.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.recipebook.OverlayRecipeComponent;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.client.gui.screens.recipebook.RecipeBookPage;
import net.minecraft.client.gui.screens.recipebook.RecipeButton;
import net.minecraft.client.gui.screens.recipebook.RecipeCollection;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.inventory.AbstractCraftingMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.crafting.display.RecipeDisplayEntry;
import net.minecraft.world.item.crafting.display.RecipeDisplayId;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Right-click preview (Dec 2): right-clicking a recipe shows its ingredients as the red ghost
 * in the crafting grid, the way vanilla shows a recipe it can't make, without crafting or
 * moving anything. A recipe with variants still opens vanilla's variant overlay on a
 * right-click; right-clicking a variant there previews that one, and the overlay stays open
 * so the variants can be compared.
 */
@Mixin(RecipeBookPage.class)
abstract class RecipeBookPageMixin {
    @Shadow @Final private List<RecipeButton> buttons;
    @Shadow @Final private OverlayRecipeComponent overlay;
    @Shadow @Final private RecipeBookComponent<?> parent;
    @Shadow private Minecraft minecraft;
    @Shadow private @Nullable RecipeDisplayId lastClickedRecipe;
    @Shadow private @Nullable RecipeCollection lastClickedRecipeCollection;

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void craftysearch$preview(MouseButtonEvent event, int left, int top, int width, int height, boolean doubleClick,
                                      CallbackInfoReturnable<Boolean> cir) {
        if (event.button() != InputConstants.MOUSE_BUTTON_RIGHT) return;
        AbstractWidget clicked = null;
        RecipeCollection collection = null;
        RecipeDisplayId recipe = null;
        if (overlay.isVisible()) {
            for (AbstractWidget button : ((OverlayRecipeComponentAccessor) overlay).craftysearch$getRecipeButtons()) {
                if (button.visible && button.isMouseOver(event.x(), event.y())) {
                    clicked = button;
                    collection = overlay.getRecipeCollection();
                    recipe = ((OverlayRecipeButtonAccessor) button).craftysearch$getRecipe();
                    break;
                }
            }
        } else {
            for (RecipeButton button : buttons) {
                // A recipe with variants keeps vanilla's right-click: the variant overlay.
                if (button.visible && button.isMouseOver(event.x(), event.y()) && button.isOnlyOption()) {
                    clicked = button;
                    collection = button.getCollection();
                    recipe = button.getCurrentRecipe();
                    break;
                }
            }
        }
        if (clicked == null || !craftysearch$showGhost(collection, recipe)) return;
        clicked.playDownSound(minecraft.getSoundManager());
        // Nothing for the book to place: vanilla's own click would have cleared these first.
        lastClickedRecipe = null;
        lastClickedRecipeCollection = null;
        cir.setReturnValue(true);
    }

    @Unique
    private boolean craftysearch$showGhost(RecipeCollection collection, RecipeDisplayId recipe) {
        for (RecipeDisplayEntry entry : collection.getRecipes()) {
            if (entry.id().equals(recipe)) {
                craftysearch$clearGrid();
                parent.fillGhostRecipe(entry.display());
                return true;
            }
        }
        return false;
    }

    /**
     * Moves what's in the crafting grid to the inventory first, as vanilla does before it shows
     * a ghost, so the ghost doesn't sit on top of items (the user's choice, Dec 2). What doesn't
     * fit stays. A furnace is left alone: clearing it would stop it smelting.
     */
    @Unique
    private void craftysearch$clearGrid() {
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.gameMode == null) return;
        if (!(((RecipeBookComponentInvoker) parent).craftysearch$getMenu() instanceof AbstractCraftingMenu menu)) return;
        if (player.containerMenu != menu) return;
        for (Slot slot : menu.getInputGridSlots()) {
            if (slot.hasItem()) {
                minecraft.gameMode.handleContainerInput(menu.containerId, slot.index, 0, ContainerInput.QUICK_MOVE, player);
            }
        }
    }
}
