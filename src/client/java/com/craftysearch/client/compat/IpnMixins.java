package com.craftysearch.client.compat;

import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Adds the mixins into Inventory Profiles Next only when it's installed (Dec 25). Listed in
 * craftysearch.client.mixins.json like the others, each put a warning, "Error loading class:
 * org/anti_ad/...", in the log of every player without IPN. A new mixin into IPN goes in the list here.
 */
public final class IpnMixins implements IMixinConfigPlugin {
    private static final List<String> MIXINS = List.of("IpnActionsMixin", "IpnContinuousCraftingMixin", "IpnSlotHighlightMixin");

    @Override
    public List<String> getMixins() {
        return FabricLoader.getInstance().isModLoaded("inventoryprofilesnext") ? MIXINS : List.of();
    }

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
