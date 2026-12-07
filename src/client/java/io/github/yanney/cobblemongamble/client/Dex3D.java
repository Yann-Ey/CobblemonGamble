package io.github.yanney.cobblemongamble.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.model.loading.v1.FabricBakedModelManager;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;

/**
 * Le Gamble Dex en 3D (socle + couvercle articulé) pour l'animation d'ouverture.
 * Modèles : models/item/gamble_dex_base.json et gamble_dex_lid.json (16 × 1,5 × 12, charnière au fond).
 */
public final class Dex3D {
    private static final ResourceLocation BASE = ResourceLocation.fromNamespaceAndPath("cobblemongamble", "item/gamble_dex_base");
    private static final ResourceLocation LID = ResourceLocation.fromNamespaceAndPath("cobblemongamble", "item/gamble_dex_lid");
    private static final float THICK = 1.5f / 16f;
    private static final float DEPTH = 12f / 16f;

    private Dex3D() {}

    public static void register() {
        ModelLoadingPlugin.register(ctx -> ctx.addModels(BASE, LID));
    }

    private static BakedModel model(ResourceLocation id) {
        return ((FabricBakedModelManager) Minecraft.getInstance().getModelManager()).getModel(id);
    }

    /**
     * Dessine le Dex centré en (x, y) de l'écran.
     * @param size  largeur du Dex en pixels d'interface
     * @param tilt  inclinaison vers le joueur (degrés, autour de l'axe horizontal)
     * @param yaw   rotation gauche/droite (degrés)
     * @param roll  roulis (degrés)
     * @param open  ouverture du couvercle (0 = fermé, 1 = grand ouvert)
     */
    public static void render(GuiGraphics g, float x, float y, float size, float tilt, float yaw, float roll, float open) {
        BakedModel base = model(BASE), lid = model(LID);
        if (base == null || lid == null) return;
        g.flush();
        Lighting.setupFor3DItems();
        PoseStack pose = g.pose();
        pose.pushPose();
        pose.translate(x, y, 300);
        pose.scale(size, -size, size);
        pose.mulPose(Axis.ZP.rotationDegrees(roll));
        pose.mulPose(Axis.XP.rotationDegrees(tilt));
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        pose.translate(-0.5f, 0, -DEPTH / 2);
        var buffer = g.bufferSource().getBuffer(Sheets.cutoutBlockSheet());
        var renderer = Minecraft.getInstance().getBlockRenderer().getModelRenderer();
        renderer.renderModel(pose.last(), buffer, null, base, 1f, 1f, 1f, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        // Couvercle posé sur le socle, articulé sur l'arête du fond (z = 0)
        pose.pushPose();
        pose.translate(0, THICK, 0);
        pose.mulPose(Axis.XP.rotationDegrees(-105f * open));
        renderer.renderModel(pose.last(), buffer, null, lid, 1f, 1f, 1f, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        pose.popPose();
        g.flush();
        Lighting.setupForFlatItems();
    }
}
