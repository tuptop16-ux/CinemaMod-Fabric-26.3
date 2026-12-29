package com.cinemamod.fabric.mixins;

import com.cinemamod.fabric.util.NetworkUtil;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.atomic.AtomicBoolean;

@Mixin(ClientPacketListener.class)
public abstract class EarlyChannelRegisterMixin {

    @Unique
    private final AtomicBoolean cinemamod$earlyChannelsSent = new AtomicBoolean(false);

    @Inject(method = "handleLogin", at = @At("HEAD"))
    private void cinemamod$sendEarlyChannelRegistration(ClientboundLoginPacket packet, CallbackInfo ci) {
        if (cinemamod$earlyChannelsSent.compareAndSet(false, true)) {
            NetworkUtil.sendEarlyChannelRegistration((ClientPacketListener) (Object) this);
        }
    }
}
