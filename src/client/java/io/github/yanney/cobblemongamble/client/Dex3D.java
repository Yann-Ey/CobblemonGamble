package io.github.yanney.cobblemongamble.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import io.github.yanney.cobblemongamble.item.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/** Dessine le vrai modèle 3D du Gamble Dex (celui de la main) à l'écran, pour l'animation d'ouverture. */
public final class Dex3D {
    /** Centre de l'écran du Dex dans le modèle (en blocs, depuis le centre du modèle) : x 8, y 10,5, z 10 sur 16. */
    public static final float SCREEN_Y = (10.5f - 8f) / 16f;
    /** Largeur de l'écran du Dex (8 px sur 16). */
    public static final float SCREEN_W = 8f / 16f;
    public static final float SCREEN_H = 6f / 16f;

    private static final ItemStack STACK = new ItemStack(ModItems.GAMBLE_DEX);

    private Dex3D() {}

    /**
     * @param size taille d'un bloc en pixels d'interface
     * @param yaw  rotation gauche/droite ; 0 = écran face au joueur
     */
    public static void render(GuiGraphics g, float x, float y, float size, float tilt, float yaw, float roll) {
        Minecraft mc = Minecraft.getInstance();
        BakedModel model = mc.getItemRenderer().getModel(STACK, null, null, 0);
        g.flush();
        Lighting.setupFor3DItems();
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(x, y, 300);
        pose.scale(size, -size, size);
        pose.mulPose(Axis.ZP.rotationDegrees(roll));
        pose.mulPose(Axis.XP.rotationDegrees(tilt));
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        mc.getItemRenderer().render(STACK, ItemDisplayContext.NONE, false, pose, g.bufferSource(),
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, model);
        pose.popPose();
        g.flush();
        Lighting.setupForFlatItems();
    }
}
