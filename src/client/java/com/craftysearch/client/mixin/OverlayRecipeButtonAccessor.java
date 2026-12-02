package com.craftysearch.client.mixin;

import net.minecraft.world.item.crafting.display.RecipeDisplayId;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The recipe one variant button in the alternatives overlay stands for. */
@Mixin(targets = "net.minecraft.client.gui.screens.recipebook.OverlayRecipeComponent$OverlayRecipeButton")
public interface OverlayRecipeButtonAccessor {
    @Accessor("recipe")
    RecipeDisplayId craftysearch$getRecipe();
}
