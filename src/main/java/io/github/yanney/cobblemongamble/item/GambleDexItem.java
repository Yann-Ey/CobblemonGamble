package io.github.yanney.cobblemongamble.item;

import io.github.yanney.cobblemongamble.menu.GambleMenu;
import io.github.yanney.cobblemongamble.pokemon.PokemonBets;
import io.github.yanney.cobblemongamble.value.Catalog;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** L'appareil portable : clic droit pour ouvrir la roue. */
public class GambleDexItem extends Item {
    public GambleDexItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide) {
            player.openMenu(new SimpleMenuProvider(
                    (id, inventory, p) -> new GambleMenu(id, inventory),
                    Component.translatable("container.cobblemongamble.gamble_dex")));
            if (player instanceof ServerPlayer serverPlayer) {
                Catalog.send(serverPlayer);
                PokemonBets.sendParty(serverPlayer);
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
