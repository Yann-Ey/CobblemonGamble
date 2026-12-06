package io.github.yanney.cobblemongamble.network;

import io.github.yanney.cobblemongamble.CobblemonGamble;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client → serveur : « propose-moi des cibles pour ce multiplicateur ». */
public record RequestTargetsPayload(int multiplier) implements CustomPacketPayload {
    public static final Type<RequestTargetsPayload> TYPE = new Type<>(CobblemonGamble.id("request_targets"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RequestTargetsPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, RequestTargetsPayload::multiplier,
            RequestTargetsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
