package com.thenathe.waybook.mixin;

import com.thenathe.waybook.item.AtlasItem;
import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractContainerMenu.class)
abstract class AbstractContainerMenuMixin {
    private static final int RIGHT_BUTTON = 1;

    @Shadow
    @Final
    public NonNullList<Slot> slots;

    /** An item only hears of ordinary clicks, not of those with Shift. */
    @Inject(method = "clicked", at = @At("HEAD"), cancellable = true)
    private void waybook$pullQuillOut(int slotIndex, int button, ContainerInput input, Player player, CallbackInfo info) {
        if (input == ContainerInput.QUICK_MOVE && button == RIGHT_BUTTON && slotIndex >= 0 && slotIndex < slots.size()
                && AtlasItem.pullQuillOut(slots.get(slotIndex), player)) {
            info.cancel();
        }
    }
}
