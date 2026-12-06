package com.cinemamod.fabric.buffer;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record IdCodec<T extends CustomPacketPayload>(
        CustomPacketPayload.Type<T> type,
        StreamCodec<FriendlyByteBuf, T> codec
) {}
