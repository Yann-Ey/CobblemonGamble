package io.github.yanney.cobblemongamble.menu;

import io.github.yanney.cobblemongamble.CobblemonGamble;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;

public final class ModMenus {
    public static final MenuType<GambleMenu> GAMBLE = new MenuType<>(GambleMenu::new, FeatureFlags.VANILLA_SET);

    private ModMenus() {}

    public static void register() {
        Registry.register(BuiltInRegistries.MENU, CobblemonGamble.id("gamble"), GAMBLE);
    }
}
