package io.github.yanney.cobblemongamble.game;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.yanney.cobblemongamble.CobblemonGamble;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Partie en cours, écrite dans le dossier du monde (cobblemongamble/partie.json) :
 * un plantage ou un retour au menu en plein tournage ne fait pas perdre le chrono ni les scores.
 */
record SavedGame(long ticksLeft, long happyStartsIn, long happyTicksLeft, Map<UUID, String> players, JsonObject stats) {

    private static Path file(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve(CobblemonGamble.MOD_ID).resolve("partie.json");
    }

    static void write(MinecraftServer server, SavedGame game) {
        JsonObject o = new JsonObject();
        o.addProperty("ticksLeft", game.ticksLeft);
        o.addProperty("happyStartsIn", game.happyStartsIn);
        o.addProperty("happyTicksLeft", game.happyTicksLeft);
        JsonObject names = new JsonObject();
        game.players.forEach((id, name) -> names.addProperty(id.toString(), name));
        o.add("players", names);
        o.add("stats", game.stats);
        Path file = file(server);
        // Fichier à part puis renommé : un plantage pendant l'écriture laisse la sauvegarde précédente intacte.
        Path part = file.resolveSibling("partie.json.tmp");
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(part, o.toString());
            Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            CobblemonGamble.LOGGER.warn("Partie en cours non sauvegardée", e);
        }
    }

    /** Au lancement : sans cela, une coupure dans les premières minutes rendrait la partie sans les objets de départ. */
    static void saveWorld(MinecraftServer server) {
        server.saveEverything(true, false, false);
    }

    /** null s'il n'y a pas de partie en cours, ou si le fichier est illisible. */
    static SavedGame read(MinecraftServer server) {
        Path file = file(server);
        if (!Files.isRegularFile(file)) return null;
        try {
            JsonObject o = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            Map<UUID, String> players = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("players").entrySet()) {
                players.put(UUID.fromString(e.getKey()), e.getValue().getAsString());
            }
            return new SavedGame(o.get("ticksLeft").getAsLong(), o.get("happyStartsIn").getAsLong(),
                    o.get("happyTicksLeft").getAsLong(), players, o.getAsJsonObject("stats"));
        } catch (IOException | RuntimeException e) {
            CobblemonGamble.LOGGER.warn("Partie en cours illisible : {}", file, e);
            return null;
        }
    }

    static void delete(MinecraftServer server) {
        try {
            Files.deleteIfExists(file(server));
        } catch (IOException e) {
            CobblemonGamble.LOGGER.warn("Ancienne partie non effacée", e);
        }
    }
}
