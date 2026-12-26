package io.github.yanney.cobblemongamble.mixin;

import io.github.yanney.cobblemongamble.game.ArenaZone;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.NaturalSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Pas d'apparition naturelle dans le stade. */
@Mixin(NaturalSpawner.class)
public class NaturalSpawnerMixin {
    @Inject(method = "isValidPositionForMob", at = @At("HEAD"), cancellable = true)
    private static void cobblemongamble$noSpawnInStadium(ServerLevel level, Mob mob, double distance, CallbackInfoReturnable<Boolean> cir) {
        if (ArenaZone.noSpawn(level, mob.blockPosition())) cir.setReturnValue(false);
    }
}
