package com.cinemamod.fabric.buffer;

import net.minecraft.network.FriendlyByteBuf;

public interface FriendlyByteBufSerializable<T extends FriendlyByteBufSerializable<T>> {

    T fromBytes(FriendlyByteBuf buf);

    void toBytes(FriendlyByteBuf buf);

}
