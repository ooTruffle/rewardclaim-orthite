package com.ootruffle.rewardclaim.mixins;

import com.ootruffle.rewardclaim.RewardLinks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiScreenBook;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * When Hypixel opens the daily reward book (the Delivery Man / reward NPC),
 * open the in-game reward picker instead of the book.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {

    @Inject(method = "displayGuiScreen", at = @At("HEAD"), cancellable = true)
    private void rewardclaim$onDisplayGuiScreen(GuiScreen screen, CallbackInfo ci) {
        if (screen instanceof GuiScreenBook
                && RewardLinks.onBookOpening(((GuiScreenBookAccessor) screen).rewardclaim$getBookPages())) {
            ci.cancel();
        }
    }
}
