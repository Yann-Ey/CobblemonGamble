package io.github.yanney.cobblemongamble.network;

import io.github.yanney.cobblemongamble.CobblemonGamble;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client → serveur : « propose-moi des cibles ».
 * mode : 0 = objet, 1 = Pokémon, 2 = mutation. partySlot : Pokémon misé (modes 1 et 2).
 */
public record RequestTargetsPayload(int mode, int multiplier, int partySlot) implements CustomPacketPayload {
    public static final int MODE_ITEM = 0;
    public static final int MODE_POKEMON = 1;
    public static final int MODE_MUTATION = 2;

    public static final Type<RequestTargetsPayload> TYPE = new Type<>(CobblemonGamble.id("request_targets"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RequestTargetsPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, RequestTargetsPayload::mode,
            ByteBufCodecs.VAR_INT, RequestTargetsPayload::multiplier,
            ByteBufCodecs.VAR_INT, RequestTargetsPayload::partySlot,
            RequestTargetsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
