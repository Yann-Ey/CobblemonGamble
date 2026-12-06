package io.github.yanney.cobblemongamble.item;

import io.github.yanney.cobblemongamble.CobblemonGamble;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;

public final class ModItems {
    public static final Item GAMBLE_DEX = new GambleDexItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC));

    private ModItems() {}

    public static void register() {
        Registry.register(BuiltInRegistries.ITEM, CobblemonGamble.id("gamble_dex"), GAMBLE_DEX);
        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(e -> e.accept(GAMBLE_DEX));
    }
}
