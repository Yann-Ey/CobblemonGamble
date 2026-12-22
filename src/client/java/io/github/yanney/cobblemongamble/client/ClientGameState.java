package io.github.yanney.cobblemongamble.client;

import com.cobblemon.mod.common.client.CobblemonClient;
import io.github.yanney.cobblemongamble.CobblemonGamble;
import io.github.yanney.cobblemongamble.network.HudPayload;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Ce que le client sait de la partie, et s'il doit l'afficher. */
final class ClientGameState {
    /** Dernier état reçu (null : pas de partie). */
    static HudPayload hud;
    /** Ce fichier existe quand l'affichage est caché : le choix de la touche H reste d'un lancement à l'autre. */
    private static final Path HUD_HIDDEN = FabricLoader.getInstance().getConfigDir().resolve("cobblemongamble-affichage-cache");
    /** Affichage visible ou caché (touche H). */
    static boolean hudVisible = !Files.exists(HUD_HIDDEN);

    private ClientGameState() {}

    static void toggleHud() {
        hudVisible = !hudVisible;
        try {
            if (hudVisible) Files.deleteIfExists(HUD_HIDDEN);
            else if (!Files.exists(HUD_HIDDEN)) Files.createFile(HUD_HIDDEN);
        } catch (IOException e) {
            CobblemonGamble.LOGGER.warn("Choix d'affichage non enregistré", e);
        }
    }

    static void onHud(HudPayload payload) {
        hud = payload.running() ? payload : null;
    }

    static boolean inBattle() {
        return CobblemonClient.INSTANCE.getBattle() != null;
    }

    static void disconnect() {
        hud = null;
        Scenes.clear();
        Notices.clear();
        PokeArt.clear();
    }
}
