package egg.client.render.hud;

import com.mojang.blaze3d.vertex.PoseStack;
import egg.client.render.msdf.Draw2DProcessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix3x2f;

public record TargetPortrait(Identifier texture, float u0, float v0, float u1, float v1) {
    private static final Identifier FALLBACK = Identifier.fromNamespaceAndPath("egg", "textures/icons/menu_singleplayer.png");

    public static TargetPortrait of(LivingEntity target) {
        Minecraft client = Minecraft.getInstance();
        if (target instanceof Player player) {
            var network = client.getConnection();
            var entry = network == null ? null : network.getPlayerInfo(player.getUUID());
            var skin = entry == null ? null : entry.getSkin();
            if (skin == null && player instanceof AbstractClientPlayer clientPlayer) skin = clientPlayer.getSkin();
            if (skin == null || skin.body() == null) skin = DefaultPlayerSkin.get(player.getUUID());
            return new TargetPortrait(skin.body().texturePath(), 0.125f, 0.125f, 0.25f, 0.25f);
        }

        if (client.getEntityRenderDispatcher().getRenderer(target) instanceof LivingEntityRenderer<?, ?, ?> renderer) {
            var parts = renderer.getModel().root().createPartLookup();
            ModelPart head = parts.apply("head");
            if (head == null) head = parts.apply("head0");
            if (head == null) head = parts.apply("head_0");
            if (head == null) head = parts.apply("main");
            if (head == null) head = parts.apply("cube");
            if (head == null) head = parts.apply("body");
            if (head == null) head = renderer.getModel().root();
            HeadFace face = new HeadFace();
            head.visit(new PoseStack(), (entry, path, index, cuboid) -> face.consider(path, cuboid));
            if (face.quad != null) return fromFace(texture(renderer, target), face.quad);
        }
        return new TargetPortrait(FALLBACK, 0f, 0f, 1f, 1f);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Identifier texture(LivingEntityRenderer renderer, LivingEntity entity) {
        LivingEntityRenderState state = (LivingEntityRenderState) renderer.createRenderState();
        renderer.extractRenderState(entity, state, 1f);
        return renderer.getTextureLocation(state);
    }

    private static TargetPortrait fromFace(Identifier texture, ModelPart.Polygon quad) {
        float u0 = Float.POSITIVE_INFINITY;
        float v0 = Float.POSITIVE_INFINITY;
        float u1 = Float.NEGATIVE_INFINITY;
        float v1 = Float.NEGATIVE_INFINITY;
        for (ModelPart.Vertex vertex : quad.vertices()) {
            u0 = Math.min(u0, vertex.u());
            v0 = Math.min(v0, vertex.v());
            u1 = Math.max(u1, vertex.u());
            v1 = Math.max(v1, vertex.v());
        }
        return new TargetPortrait(texture, u0, v0, u1, v1);
    }

    public void draw(Matrix3x2f matrices, LivingEntity target, float x, float y, float size, float radius, float alpha) {
        Draw2DProcessor.INSTANCE.drawTargetFace(matrices, texture, target, x, y, size, size, radius, alpha, u0, v0, u1, v1);
    }

    private static final class HeadFace {
        private ModelPart.Polygon quad;
        private float area;

        private void consider(String path, ModelPart.Cube cube) {
            if (path.contains("hat") || path.contains("overlay") || path.contains("nose")) return;
            float candidateArea = Math.abs((cube.maxX - cube.minX) * (cube.maxY - cube.minY));
            if (!path.isEmpty()) candidateArea *= 0.5f;
            if (candidateArea <= area) return;
            for (ModelPart.Polygon side : cube.polygons) {
                if (side.normal().z() < -0.9f) {
                    quad = side;
                    area = candidateArea;
                    break;
                }
            }
        }
    }
}
