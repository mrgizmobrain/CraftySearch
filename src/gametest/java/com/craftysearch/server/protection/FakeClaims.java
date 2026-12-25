package com.craftysearch.server.protection;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.List;
import java.util.Set;

/** Stands in for a claim mod: the given blocks, and whatever is on them, belong to someone else. */
public record FakeClaims(Set<BlockPos> claimed) implements Protection.Check {
    /** What {@code Protection} asks instead of the claim mods that are installed. */
    public static List<?> of(BlockPos... blocks) {
        return List.of(new FakeClaims(Set.of(blocks)));
    }

    @Override
    public String name() {
        return "a pretended claim mod";
    }

    @Override
    public boolean mayOpenBlock(ServerPlayer player, ServerLevel level, BlockPos pos) {
        return !claimed.contains(pos);
    }

    @Override
    public boolean mayOpenEntity(ServerPlayer player, Entity entity) {
        return !claimed.contains(entity.blockPosition());
    }
}
