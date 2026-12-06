package io.github.yanney.cobblemongamble.network;

import io.github.yanney.cobblemongamble.CobblemonGamble;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client → serveur : « je mise ça, je vise ça, quelle est ma chance ? ».
 * source : objet de la case de mise ou Pokémon de l'équipe (partySlot).
 * targetType + id + count : la cible choisie dans la liste (count = quantité, ou multiplicateur pour l'œuf mystère).
 * seq : renvoyé tel quel pour ignorer les réponses périmées.
 */
public record QuoteRequestPayload(int seq, int source, int partySlot, int targetType, String id, int count)
        implements CustomPacketPayload {
    public static final int SOURCE_ITEM = 0;
    public static final int SOURCE_POKEMON = 1;

    public static final int TARGET_NONE = -1;
    public static final int TARGET_ITEM = 0;
    public static final int TARGET_POKEMON = 1;
    public static final int TARGET_MUTATION = 2;
    public static final int TARGET_MYSTERY = 3;

    public static final Type<QuoteRequestPayload> TYPE = new Type<>(CobblemonGamble.id("quote_request"));
    public static final StreamCodec<RegistryFriendlyByteBuf, QuoteRequestPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, QuoteRequestPayload::seq,
            ByteBufCodecs.VAR_INT, QuoteRequestPayload::source,
            ByteBufCodecs.VAR_INT, QuoteRequestPayload::partySlot,
            ByteBufCodecs.VAR_INT, QuoteRequestPayload::targetType,
            ByteBufCodecs.STRING_UTF8, QuoteRequestPayload::id,
            ByteBufCodecs.VAR_INT, QuoteRequestPayload::count,
            QuoteRequestPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
