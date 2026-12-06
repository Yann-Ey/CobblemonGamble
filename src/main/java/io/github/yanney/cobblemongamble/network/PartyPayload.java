package io.github.yanney.cobblemongamble.network;

import io.github.yanney.cobblemongamble.CobblemonGamble;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** Serveur → client : l'équipe du joueur (6 cases, vides possibles), sous forme d'icônes. */
public record PartyPayload(List<ItemStack> party) implements CustomPacketPayload {
    public static final Type<PartyPayload> TYPE = new Type<>(CobblemonGamble.id("party"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PartyPayload> CODEC = StreamCodec.composite(
            ItemStack.OPTIONAL_STREAM_CODEC.apply(ByteBufCodecs.list()), PartyPayload::party,
            PartyPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
