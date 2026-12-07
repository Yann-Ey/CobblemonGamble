package io.github.yanney.cobblemongamble;

import io.github.yanney.cobblemongamble.value.Catalog;
import io.github.yanney.cobblemongamble.config.GambleConfig;
import io.github.yanney.cobblemongamble.game.GambleCommands;
import io.github.yanney.cobblemongamble.game.DuelManager;
import io.github.yanney.cobblemongamble.game.GameManager;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import io.github.yanney.cobblemongamble.item.ModItems;
import io.github.yanney.cobblemongamble.menu.ModMenus;
import io.github.yanney.cobblemongamble.network.GambleNetworking;
import io.github.yanney.cobblemongamble.value.ItemValues;
import io.github.yanney.cobblemongamble.value.SpinManager;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class CobblemonGamble implements ModInitializer {
    public static final String MOD_ID = "cobblemongamble";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        GambleConfig.load();
        ModItems.register();
        ModMenus.register();
        GambleNetworking.registerCommon();
        GambleNetworking.registerServerReceivers();

        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            ItemValues.recompute(server);
            Catalog.prebuild(server);
        });
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resourceManager, success) -> {
            GambleConfig.load();
            ItemValues.recompute(server);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> SpinManager.clear());
        ServerTickEvents.END_SERVER_TICK.register(SpinManager::tick);
        ServerTickEvents.END_SERVER_TICK.register(GameManager::tick);
        ServerTickEvents.END_SERVER_TICK.register(DuelManager::tick);
        ServerTickEvents.END_SERVER_TICK.register(io.github.yanney.cobblemongamble.game.ArenaBattles::tick);
        ServerTickEvents.END_SERVER_TICK.register(io.github.yanney.cobblemongamble.game.ArenaStructure::tickPaste);
        ServerTickEvents.END_SERVER_TICK.register(io.github.yanney.cobblemongamble.game.ArenaStructure::tickLights);
        io.github.yanney.cobblemongamble.game.ArenaBattles.register();
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            SpinManager.settleAll(server);
            GameManager.stop(server, false);
            // Sinon l'objectif du classement est sauvegardé avec le monde et reste affiché, figé, à la session suivante.
            io.github.yanney.cobblemongamble.game.Leaderboard.hide(server);
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> GameManager.onJoin(handler.getPlayer()));
        // Déconnexion pendant l'animation : le gain est remis avant la sauvegarde du joueur.
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SpinManager.onMenuClosed(handler.getPlayer()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> Catalog.forget(handler.getPlayer()));
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                GambleCommands.register(dispatcher));

        LOGGER.info("Cobblemon Gamble chargé");
    }
}
