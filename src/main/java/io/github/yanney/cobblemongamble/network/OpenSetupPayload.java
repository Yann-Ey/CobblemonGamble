package io.github.yanney.cobblemongamble.network;

import io.github.yanney.cobblemongamble.CobblemonGamble;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Serveur → client : ouvre le menu de début de partie, avec les réglages actuels. */
public record OpenSetupPayload(GameOptions options, int minMinutes, int maxMinutes, boolean running, int secondsLeft)
        implements CustomPacketPayload {
    public static final Type<OpenSetupPayload> TYPE = new Type<>(CobblemonGamble.id("open_setup"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OpenSetupPayload> CODEC = StreamCodec.composite(
            GameOptions.CODEC, OpenSetupPayload::options,
            ByteBufCodecs.VAR_INT, OpenSetupPayload::minMinutes,
            ByteBufCodecs.VAR_INT, OpenSetupPayload::maxMinutes,
            ByteBufCodecs.BOOL, OpenSetupPayload::running,
            ByteBufCodecs.VAR_INT, OpenSetupPayload::secondsLeft,
            OpenSetupPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
