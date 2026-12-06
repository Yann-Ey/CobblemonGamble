package io.github.yanney.cobblemongamble.network;

import io.github.yanney.cobblemongamble.CobblemonGamble;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** Serveur → client : valeur de la mise et cibles proposées avec leurs chances. */
public record TargetsPayload(int mode, double value, int multiplier, List<ItemStack> targets, List<Float> chances)
        implements CustomPacketPayload {
    public static final Type<TargetsPayload> TYPE = new Type<>(CobblemonGamble.id("targets"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TargetsPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, TargetsPayload::mode,
            ByteBufCodecs.DOUBLE, TargetsPayload::value,
            ByteBufCodecs.VAR_INT, TargetsPayload::multiplier,
            ItemStack.OPTIONAL_STREAM_CODEC.apply(ByteBufCodecs.list()), TargetsPayload::targets,
            ByteBufCodecs.FLOAT.apply(ByteBufCodecs.list()), TargetsPayload::chances,
            TargetsPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
