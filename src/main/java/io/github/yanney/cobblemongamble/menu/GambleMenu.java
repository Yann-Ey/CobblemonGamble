package io.github.yanney.cobblemongamble.menu;

import io.github.yanney.cobblemongamble.value.SpinManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Menu de la roue : un emplacement de mise + l'inventaire du joueur. */
public class GambleMenu extends AbstractContainerMenu {
    public static final int BET_X = 32;
    public static final int BET_Y = 36;
    public static final int INV_X = 44;
    public static final int INV_Y = 158;

    private final Container bet;
    /** Côté client : la case de mise est cachée quand on mise un Pokémon. */
    public boolean betSlotVisible = true;

    public GambleMenu(int containerId, Inventory playerInventory) {
        super(ModMenus.GAMBLE, containerId);
        this.bet = new SimpleContainer(1) {
            @Override
            public void setChanged() {
                super.setChanged();
                GambleMenu.this.slotsChanged(this);
            }
        };
        this.addSlot(new Slot(bet, 0, BET_X, BET_Y) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return !SpinManager.isSpinning(playerInventory.player);
            }

            @Override
            public boolean mayPickup(Player player) {
                return !SpinManager.isSpinning(player);
            }

            @Override
            public boolean isActive() {
                return betSlotVisible;
            }
        });
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInventory, col + row * 9 + 9, INV_X + col * 18, INV_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInventory, col, INV_X + col * 18, INV_Y + 58));
        }
    }

    public ItemStack getBet() {
        return bet.getItem(0);
    }

    public void setBet(ItemStack stack) {
        bet.setItem(0, stack);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        ItemStack result = ItemStack.EMPTY;
        Slot slot = this.slots.get(index);
        if (slot.hasItem()) {
            ItemStack stack = slot.getItem();
            result = stack.copy();
            if (index == 0) {
                if (!this.moveItemStackTo(stack, 1, this.slots.size(), true)) return ItemStack.EMPTY;
            } else {
                if (SpinManager.isSpinning(player) || !this.moveItemStackTo(stack, 0, 1, false)) return ItemStack.EMPTY;
            }
            if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
            else slot.setChanged();
        }
        return result;
    }

    @Override
    public boolean stillValid(Player player) {
        return player.isAlive();
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (player instanceof ServerPlayer serverPlayer) {
            SpinManager.onMenuClosed(serverPlayer);
            this.clearContainer(player, bet);
        }
    }
}
