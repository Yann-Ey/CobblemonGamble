package io.github.yanney.cobblemongamble.item;

import io.github.yanney.cobblemongamble.menu.GambleMenu;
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
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
