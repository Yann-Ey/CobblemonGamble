package io.github.yanney.cobblemongamble.network;

import io.github.yanney.cobblemongamble.CobblemonGamble;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

/**
 * Serveur → client, une fois par seconde pendant une partie : de quoi dessiner l'affichage en jeu.
 *
 * @param running      false : partie finie, le client n'affiche plus rien
 * @param secondsLeft  temps avant l'arène
 * @param happySeconds temps restant de la happy hour, 0 sinon
 * @param event        événement en cours (ex : « crash »), vide sinon
 * @param eventSeconds temps restant de l'événement
 * @param rows         une ligne par joueur, vide quand le classement est coupé dans le menu
 */
public record HudPayload(boolean running, int secondsLeft, int happySeconds, String event, int eventSeconds, List<Row> rows)
        implements CustomPacketPayload {
    /** Un joueur et la valeur de son équipe. */
    public record Row(String name, int value) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Row> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Row::name,
                ByteBufCodecs.VAR_INT, Row::value,
                Row::new);
    }

    public static final Type<HudPayload> TYPE = new Type<>(CobblemonGamble.id("hud"));
    public static final StreamCodec<RegistryFriendlyByteBuf, HudPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, HudPayload::running,
            ByteBufCodecs.VAR_INT, HudPayload::secondsLeft,
            ByteBufCodecs.VAR_INT, HudPayload::happySeconds,
            ByteBufCodecs.STRING_UTF8, HudPayload::event,
            ByteBufCodecs.VAR_INT, HudPayload::eventSeconds,
            Row.CODEC.apply(ByteBufCodecs.list()), HudPayload::rows,
            HudPayload::new);

    public static HudPayload stopped() {
        return new HudPayload(false, 0, 0, "", 0, List.of());
    }

    /** « 57:55 » ou « 1:12:00 ». */
    public static String clock(int seconds) {
        seconds = Math.max(0, seconds);
        return seconds >= 3600 ? String.format("%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
                : String.format("%d:%02d", seconds / 60, seconds % 60);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
