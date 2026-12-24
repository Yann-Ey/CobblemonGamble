package io.github.yanney.cobblemongamble.client;

import io.github.yanney.cobblemongamble.network.NoticePayload;
import io.github.yanney.cobblemongamble.network.ScenePayload;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

import java.util.function.BiConsumer;

/** Annonce les grands moments de la partie au mod B-roll, qui les marque pour le montage. Sans lui, il ne se passe rien. */
final class BrollMarks {
    /**
     * Les gains des boutons ×5 et ×2, au plus bas : la cible tirée peut valoir 25 % de moins (3,75 et 1,5 fois la mise).
     * Un ×5 est un grand moment ; en dessous d'un ×2, il y en aurait trop.
     */
    private static final double BIG_WIN = 3.74, SMALL_WIN = 1.49;

    private BrollMarks() {}

    static void scene(ScenePayload scene) {
        switch (scene.kind()) {
            // « Gagné » ou « Perdu » ne dit pas quoi : le sous-titre, si.
            case ScenePayload.SIGN -> mark(key(scene.title()).startsWith("gui.") ? scene.subtitle() : scene.title(), true);
            case ScenePayload.HALL -> mark(scene.title(), true);
            // Le duel a son résultat juste après, et le B-roll filme déjà les combats.
            case ScenePayload.VERSUS -> mark(scene.subtitle(), false);
            default -> {}
        }
    }

    /** Ce qui arrive à un joueur : gros gain d'un ami, bonus, malus, vol, forfait. Les fins d'événement ne se montent pas. */
    static void notice(NoticePayload notice) {
        String key = key(notice.text());
        if (notice.player().isEmpty() || key.equals("notice.cobblemongamble.next")) return;
        mark(notice.player() + (key.startsWith("twist.") ? " : " : " ") + notice.text().getString(), false);
    }

    /** La roue vient de s'arrêter sous les yeux du joueur. @param times la valeur du gain divisée par celle de la mise */
    static void won(Component name, double times) {
        if (times >= SMALL_WIN) mark(Component.translatable("broll.cobblemongamble.won", name, Math.round(times)), times >= BIG_WIN);
    }

    static void lost(Component pokemon) {
        mark(Component.translatable("broll.cobblemongamble.lost", pokemon), false);
    }

    private static String key(Component text) {
        return text.getContents() instanceof TranslatableContents t ? t.getKey() : "";
    }

    private static void mark(Component name, boolean big) {
        mark(name.getString(), big);
    }

    @SuppressWarnings("unchecked")
    private static void mark(String name, boolean big) {
        if (FabricLoader.getInstance().getObjectShare().get("brollstudio:moment") instanceof BiConsumer<?, ?> moment) {
            ((BiConsumer<String, Boolean>) moment).accept(name, big);
        }
    }
}
