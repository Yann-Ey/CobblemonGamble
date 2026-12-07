package io.github.yanney.cobblemongamble.network;

import io.github.yanney.cobblemongamble.CobblemonGamble;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

/**
 * Serveur → client : résultat du tirage. Le client anime la roue pour qu'elle s'arrête sur {@code roll}
 * (fraction du tour, 0 à 1) ; la zone gagnante va de 0 à {@code chance}. {@code twist} : bonus ou malus
 * tombé sur ce tirage (ordinal de {@link io.github.yanney.cobblemongamble.value.Twist}, -1 si aucun).
 */
public record SpinResultPayload(boolean win, float roll, float chance, int ticks, ItemStack target, int twist)
        implements CustomPacketPayload {
    public static final Type<SpinResultPayload> TYPE = new Type<>(CobblemonGamble.id("spin_result"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SpinResultPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, SpinResultPayload::win,
            ByteBufCodecs.FLOAT, SpinResultPayload::roll,
            ByteBufCodecs.FLOAT, SpinResultPayload::chance,
            ByteBufCodecs.VAR_INT, SpinResultPayload::ticks,
            ItemStack.OPTIONAL_STREAM_CODEC, SpinResultPayload::target,
            ByteBufCodecs.INT, SpinResultPayload::twist,
            SpinResultPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
