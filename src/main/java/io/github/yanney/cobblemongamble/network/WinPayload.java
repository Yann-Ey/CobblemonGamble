package io.github.yanney.cobblemongamble.network;

import io.github.yanney.cobblemongamble.CobblemonGamble;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Serveur → client : le gain vient d'être remis. inBetSlot = objet posé dans la case de mise ;
 * partySlot = case de l'équipe du Pokémon gagné (-1 sinon) ; value = valeur du gain. Sert au bouton « Quitte ou double ».
 */
public record WinPayload(boolean inBetSlot, int partySlot, double value, Component name) implements CustomPacketPayload {
    public static final Type<WinPayload> TYPE = new Type<>(CobblemonGamble.id("win"));
    public static final StreamCodec<RegistryFriendlyByteBuf, WinPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, WinPayload::inBetSlot,
            ByteBufCodecs.VAR_INT, WinPayload::partySlot,
            ByteBufCodecs.DOUBLE, WinPayload::value,
            ComponentSerialization.STREAM_CODEC, WinPayload::name,
            WinPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
