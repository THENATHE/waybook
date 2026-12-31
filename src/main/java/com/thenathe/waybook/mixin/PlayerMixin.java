package com.thenathe.waybook.mixin;

import com.thenathe.waybook.item.KeptAtlases;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.gamerules.GameRules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Player.class)
abstract class PlayerMixin {
    @Inject(method = "dropEquipment", at = @At("HEAD"))
    private void waybook$keepAtlases(ServerLevel level, CallbackInfo info) {
        if ((Object) this instanceof ServerPlayer player && !level.getGameRules().get(GameRules.KEEP_INVENTORY)) {
            KeptAtlases.setAside(player);
        }
    }
}
