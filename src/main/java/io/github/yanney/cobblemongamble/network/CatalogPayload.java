package io.github.yanney.cobblemongamble.network;

import io.github.yanney.cobblemongamble.CobblemonGamble;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Serveur → client, à l'ouverture du Gamble Dex : tout ce qu'on peut viser, avec sa valeur.
 * Le client s'en sert pour la liste de choix (recherche, tri, chance estimée) ;
 * la chance réelle reste calculée par le serveur (QuotePayload).
 */
public record CatalogPayload(List<ResourceLocation> items, List<Float> itemValues,
                             List<ResourceLocation> species, List<ItemStack> speciesIcons, List<Float> speciesValues,
                             float edge, float minChance, float maxChance,
                             List<Integer> multipliers, float tolerance) implements CustomPacketPayload {
    public static final Type<CatalogPayload> TYPE = new Type<>(CobblemonGamble.id("catalog"));

    private static final StreamCodec<RegistryFriendlyByteBuf, List<ResourceLocation>> IDS =
            ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list()).cast();
    private static final StreamCodec<RegistryFriendlyByteBuf, List<Float>> FLOATS =
            ByteBufCodecs.FLOAT.apply(ByteBufCodecs.list()).cast();
    private static final StreamCodec<RegistryFriendlyByteBuf, List<Integer>> INTS =
            ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()).cast();
    private static final StreamCodec<RegistryFriendlyByteBuf, List<ItemStack>> STACKS =
            ItemStack.OPTIONAL_STREAM_CODEC.apply(ByteBufCodecs.list());

    public static final StreamCodec<RegistryFriendlyByteBuf, CatalogPayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                IDS.encode(buf, p.items());
                FLOATS.encode(buf, p.itemValues());
                IDS.encode(buf, p.species());
                STACKS.encode(buf, p.speciesIcons());
                FLOATS.encode(buf, p.speciesValues());
                buf.writeFloat(p.edge());
                buf.writeFloat(p.minChance());
                buf.writeFloat(p.maxChance());
                INTS.encode(buf, p.multipliers());
                buf.writeFloat(p.tolerance());
            },
            buf -> new CatalogPayload(IDS.decode(buf), FLOATS.decode(buf), IDS.decode(buf), STACKS.decode(buf),
                    FLOATS.decode(buf), buf.readFloat(), buf.readFloat(), buf.readFloat(), INTS.decode(buf), buf.readFloat()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
