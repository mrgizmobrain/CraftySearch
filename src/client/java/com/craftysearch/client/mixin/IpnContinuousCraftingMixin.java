package com.craftysearch.client.mixin;

import com.craftysearch.client.background.BackgroundJobs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Inventory Profiles Next's "Continuous crafting" (Dec 25), on by default there: two ticks after a
 * craft it fills the grid again with whatever the inventory has of the same ingredients. It took the
 * mod's own client-only crafts for the player's. The click guard stops it while the job still checks
 * its result, but at Fast speed, or in a lag spike, the job is over by then: the grid filled up, and
 * the next click on the recipe crafted everything in it instead of one set.
 * Applies only when IPN is installed; if IPN renames this, nothing breaks.
 */
@Pseudo
@Mixin(targets = "org.anti_ad.mc.ipnext.event.ContinuousCraftingHandler", remap = false)
abstract class IpnContinuousCraftingMixin {
    @Inject(method = "onCrafted", at = @At("HEAD"), cancellable = true, require = 0)
    private void craftysearch$onlyThePlayersCrafts(CallbackInfo ci) {
        if (BackgroundJobs.isOwnClick()) ci.cancel();
    }
}
