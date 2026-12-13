package com.ootruffle.rewardclaim.mixins;

import com.ootruffle.rewardclaim.RewardLinks;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.network.play.server.S02PacketChat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Chat hook. Injecting after checkThreadAndEnqueue means this only runs once
 * per message, on the main thread (the network-thread pass bails out there).
 */
@Mixin(NetHandlerPlayClient.class)
public abstract class NetHandlerPlayClientMixin {

    private static final byte ACTION_BAR = 2;

    @Inject(
            method = "handleChat",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/network/PacketThreadUtil;checkThreadAndEnqueue(Lnet/minecraft/network/Packet;Lnet/minecraft/network/INetHandler;Lnet/minecraft/util/IThreadListener;)V",
                    shift = At.Shift.AFTER
            ),
            cancellable = true
    )
    private void rewardclaim$onHandleChat(S02PacketChat packet, CallbackInfo ci) {
        if (packet.getType() != ACTION_BAR && packet.getChatComponent() != null
                && RewardLinks.onChat(packet.getChatComponent())) {
            ci.cancel(); // hide Hypixel's reward link message
        }
    }
}
