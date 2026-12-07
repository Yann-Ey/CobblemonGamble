package io.github.yanney.cobblemongamble.game;

import io.github.yanney.cobblemongamble.CobblemonGamble;
import io.github.yanney.cobblemongamble.config.GambleConfig;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Arène « copiée » d'une map : une zone sauvegardée avec /gamble arena save, recollée centrée en 0,0
 * au début du décompte de chaque fin de partie (elle repart donc toujours intacte).
 * Fichier : config/cobblemongamble/arenas/&lt;nom&gt;.nbt (format structure Minecraft, sans limite de taille).
 */
public final class ArenaStructure {
    /** Plus gros volume accepté (≈ 256 × 128 × 256). */
    public static final long MAX_VOLUME = 256L * 128L * 256L;

    private static ServerLevel preparedLevel;
    private static Vec3 preparedSpawn;

    private ArenaStructure() {}

    public static Path file() {
        String name = GambleConfig.get().game.arenaStructure;
        if (name == null || name.isBlank()) name = "arena";
        return FabricLoader.getInstance().getConfigDir().resolve(CobblemonGamble.MOD_ID).resolve("arenas").resolve(name + ".nbt");
    }

    public static boolean available() {
        return GambleConfig.get().game.useArenaStructure && Files.isRegularFile(file());
    }

    /** Sauvegarde la zone entre a et b. Le point d'apparition est la position du joueur (relative à la zone). */
    public static String save(ServerLevel level, BlockPos a, BlockPos b, Vec3 spawn) throws Exception {
        BlockPos min = new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
        BlockPos max = new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
        Vec3i size = new Vec3i(max.getX() - min.getX() + 1, max.getY() - min.getY() + 1, max.getZ() - min.getZ() + 1);
        long volume = (long) size.getX() * size.getY() * size.getZ();
        if (volume > MAX_VOLUME) {
            throw new TooBigException(volume);
        }
        StructureTemplate template = new StructureTemplate();
        // Air compris : la zone recollée remplace tout ce qu'il y avait avant.
        template.fillFromWorld(level, min, size, false, null);
        CompoundTag tag = template.save(new CompoundTag());
        tag.putInt("CobblemonGambleOriginY", min.getY());
        boolean spawnInside = spawn.x >= min.getX() && spawn.x <= max.getX() + 1
                && spawn.z >= min.getZ() && spawn.z <= max.getZ() + 1;
        if (spawnInside) {
            tag.putDouble("CobblemonGambleSpawnX", spawn.x - min.getX());
            tag.putDouble("CobblemonGambleSpawnY", spawn.y - min.getY());
            tag.putDouble("CobblemonGambleSpawnZ", spawn.z - min.getZ());
        }
        Path path = file();
        Files.createDirectories(path.getParent());
        NbtIo.writeCompressed(tag, path);
        return size.getX() + "×" + size.getY() + "×" + size.getZ();
    }

    /**
     * Colle l'arène centrée en 0,0 dans la dimension de l'arène et retient le point d'apparition.
     * Renvoie false si aucune arène n'est disponible ou en cas d'erreur.
     */
    public static boolean prepare(MinecraftServer server) {
        preparedLevel = null;
        preparedSpawn = null;
        if (!available()) return false;
        GambleConfig.GameSettings cfg = GambleConfig.get().game;
        try {
            CompoundTag tag = NbtIo.readCompressed(file(), NbtAccounter.unlimitedHeap());
            StructureTemplate template = server.getStructureManager().readStructure(tag);
            ResourceLocation dimId = ResourceLocation.tryParse(cfg.arenaDimension);
            ServerLevel level = dimId == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dimId));
            if (level == null) level = server.overworld();

            Vec3i size = template.getSize();
            // Collée dans le ciel au-dessus de 0,0 : l'air de la structure ne détruit ni le spawn ni les bases.
            int y = cfg.arenaStructureY >= 0 ? cfg.arenaStructureY
                    : Math.max(level.getMinBuildHeight(), Math.min(200, level.getMaxBuildHeight() - size.getY() - 1));
            BlockPos origin = new BlockPos(cfg.arenaStructureX - size.getX() / 2, y, cfg.arenaStructureZ - size.getZ() / 2);
            template.placeInWorld(level, origin, origin, new StructurePlaceSettings().setIgnoreEntities(true),
                    level.getRandom(), Block.UPDATE_CLIENTS);
            if (cfg.arenaLights) addLights(level, origin, size);

            Vec3 spawn;
            if (tag.contains("CobblemonGambleSpawnX")) {
                spawn = new Vec3(origin.getX() + tag.getDouble("CobblemonGambleSpawnX"),
                        origin.getY() + tag.getDouble("CobblemonGambleSpawnY"),
                        origin.getZ() + tag.getDouble("CobblemonGambleSpawnZ"));
            } else {
                // Par défaut : au centre, sur le bloc le plus haut de la zone.
                int cx = origin.getX() + size.getX() / 2, cz = origin.getZ() + size.getZ() / 2;
                int top = origin.getY() + size.getY();
                BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(cx, top, cz);
                while (pos.getY() > origin.getY() && level.getBlockState(pos.below()).isAir()) pos.move(0, -1, 0);
                spawn = new Vec3(cx + 0.5, pos.getY(), cz + 0.5);
            }
            preparedLevel = level;
            preparedSpawn = spawn;
            CobblemonGamble.LOGGER.info("Arène {} collée en {} ({}×{}×{})", file().getFileName(), origin.toShortString(),
                    size.getX(), size.getY(), size.getZ());
            return true;
        } catch (Exception e) {
            CobblemonGamble.LOGGER.error("Impossible de coller l'arène {}", file(), e);
            return false;
        }
    }

    /** Lumières encore à poser, réparties sur plusieurs ticks pour ne pas figer le serveur. */
    private static final java.util.ArrayDeque<BlockPos> pendingLights = new java.util.ArrayDeque<>();
    private static ServerLevel lightLevel;
    private static final int LIGHTS_PER_TICK = 200;

    /**
     * Blocs de lumière invisibles (niveau 11) en grille dans l'air du stade : il est éclairé
     * comme en plein jour, même couvert ou la nuit, sans rien de visible à l'écran.
     * Les poser tous d'un coup figeait le serveur ~20 s (calcul de la lumière) : on les met en file
     * et {@link #tickLights} en pose quelques centaines par tick (~2 s au total).
     */
    private static void addLights(ServerLevel level, BlockPos origin, Vec3i size) {
        pendingLights.clear();
        lightLevel = level;
        int step = 7;
        for (int dy = 2; dy < size.getY(); dy += 5)
            for (int dx = step / 2; dx < size.getX(); dx += step)
                for (int dz = step / 2; dz < size.getZ(); dz += step)
                    pendingLights.add(origin.offset(dx, dy, dz));
        CobblemonGamble.LOGGER.info("Arène : {} lumières à poser", pendingLights.size());
    }

    public static void tickLights(MinecraftServer server) {
        if (pendingLights.isEmpty() || lightLevel == null) return;
        // Niveau 11 et pas 15 : au-dessus de 11, la lumière fait fondre la glace (plafond du stade).
        var light = Blocks.LIGHT.defaultBlockState().setValue(net.minecraft.world.level.block.LightBlock.LEVEL, 11);
        for (int n = 0; n < LIGHTS_PER_TICK && !pendingLights.isEmpty(); n++) {
            BlockPos pos = pendingLights.poll();
            if (lightLevel.getBlockState(pos).isAir()) lightLevel.setBlock(pos, light, Block.UPDATE_CLIENTS);
        }
        if (pendingLights.isEmpty()) lightLevel = null;
    }

    public static ServerLevel preparedLevel() {
        return preparedLevel;
    }

    public static Vec3 preparedSpawn() {
        return preparedSpawn;
    }

    public static void reset() {
        preparedLevel = null;
        preparedSpawn = null;
    }

    /** Zone trop grande pour être enregistrée (message traduit par la commande). */
    public static final class TooBigException extends Exception {
        public final long volume;

        TooBigException(long volume) {
            super("too big: " + volume);
            this.volume = volume;
        }
    }
}
