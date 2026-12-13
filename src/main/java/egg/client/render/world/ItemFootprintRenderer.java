package egg.client.render.world;

import egg.client.mixin.ItemLayerQuadsAccessor;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import egg.client.mixin.ItemRenderStateAccessor;
import egg.client.util.ColorUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class ItemFootprintRenderer {
    private static final float RANGE = 24f;

    private ItemFootprintRenderer() {
    }

    public static boolean isInRange(ItemEntityRenderState state) {
        return state.distanceToCameraSq < RANGE * RANGE;
    }

    public static void render(ItemEntityRenderState state, PoseStack matrices, SubmitNodeCollector queue,
                              int accent, float intensity) {
        var client = Minecraft.getInstance();
        if (client.level == null || client.player == null || state.item.isEmpty()) return;

        Vec3 center = new Vec3(state.x, state.y + 0.1, state.z);
        var hit = client.level.clip(new ClipContext(center, center.add(0, -1.35, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, client.player));
        if (hit.getType() != HitResult.Type.BLOCK || hit.getDirection() != Direction.UP) return;

        float distance = (float) Math.sqrt(state.distanceToCameraSq);
        float strength = Mth.clamp((RANGE - distance) / 7f, 0f, 1f)
                * Mth.clamp(state.ageInTicks / 8f, 0f, 1f) * intensity;
        if (strength <= 0.01f) return;

        TextureAtlasSprite sprite = findSprite((ItemRenderStateAccessor) state.item);
        float phase = Mth.frac(state.ageInTicks / 57f + state.bobOffset);
        int ink = ColorUtil.withAlpha(ColorUtil.lerp(0xFFFFFFFF, accent, 0.30f), alpha(132f * strength));
        int glint = ColorUtil.withAlpha(0xFFF1F7FF, alpha(110f * strength * Mth.sin(phase * Mth.PI)));
        int frame = ColorUtil.withAlpha(accent, alpha((140f + 35f * Mth.sin(phase * Mth.TWO_PI)) * strength));

        matrices.pushPose();
        matrices.translate(0, hit.getLocation().y - state.y + 0.012 + Mth.frac(state.bobOffset) * 0.003, 0);
        if (sprite != null) {
            float width = sprite.contents().width();
            float height = sprite.contents().height();
            float side = Math.max(width, height);
            float halfX = 0.265f * width / side;
            float halfZ = 0.265f * height / side;
            queue.submitCustomGeometry(matrices, RenderTypes.breezeEyes(sprite.atlasLocation()), (entry, vertices) -> {
                drawSprite(entry, vertices, sprite, halfX, halfZ, 0f, 1f, 0f, ink);
                float sweep = phase * 1.26f - 0.13f;
                float from = Math.max(0f, sweep - 0.075f);
                float to = Math.min(1f, sweep + 0.075f);
                if (to > from && (glint >>> 24) > 0) drawSprite(entry, vertices, sprite, halfX, halfZ, from, to, 0.002f, glint);
            });
        }
        queue.submitCustomGeometry(matrices, RenderTypes.debugQuads(), (entry, vertices) -> drawCorners(entry, vertices, frame));
        matrices.popPose();
    }

    private static TextureAtlasSprite findSprite(ItemRenderStateAccessor item) {
        TextureAtlasSprite fallback = null;
        for (int layer = 0; layer < item.getLayerCount(); layer++) {
            for (var quad : ((ItemLayerQuadsAccessor) (Object) item.getLayers()[layer]).egg$getQuads().all()) {
                TextureAtlasSprite sprite = quad.materialInfo().sprite();
                if (sprite == null || sprite.contents().name().getPath().equals("missingno")) continue;
                if (quad.direction() == Direction.SOUTH || quad.direction() == Direction.NORTH) return sprite;
                if (fallback == null) fallback = sprite;
            }
        }
        return fallback;
    }

    private static void drawSprite(PoseStack.Pose entry, VertexConsumer vertices, TextureAtlasSprite sprite, float halfX,
                                   float halfZ, float from, float to, float y, int color) {
        float z0 = Mth.lerp(from, -halfZ, halfZ);
        float z1 = Mth.lerp(to, -halfZ, halfZ);
        float v0 = Mth.lerp(from, sprite.getV0(), sprite.getV1());
        float v1 = Mth.lerp(to, sprite.getV0(), sprite.getV1());
        float u0 = sprite.getU0();
        float u1 = sprite.getU1();
        texturedVertex(entry, vertices, -halfX, y, z0, u0, v0, color);
        texturedVertex(entry, vertices, -halfX, y, z1, u0, v1, color);
        texturedVertex(entry, vertices, halfX, y, z1, u1, v1, color);
        texturedVertex(entry, vertices, halfX, y, z0, u1, v0, color);
    }

    private static void texturedVertex(PoseStack.Pose entry, VertexConsumer vertices, float x, float y, float z,
                                       float u, float v, int color) {
        vertices.addVertex(entry, x, y, z).setColor(color).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(15728880).setNormal(entry, 0f, 1f, 0f);
    }

    private static void drawCorners(PoseStack.Pose entry, VertexConsumer vertices, int color) {
        float outer = 0.33f;
        float inset = 0.018f;
        float inner = 0.225f;
        for (int x = -1; x <= 1; x += 2) {
            for (int z = -1; z <= 1; z += 2) {
                quad(entry, vertices, x * outer, z * outer, x * inner, z * (outer - inset), color);
                quad(entry, vertices, x * outer, z * (outer - inset), x * (outer - inset), z * inner, color);
            }
        }
    }

    private static void quad(PoseStack.Pose entry, VertexConsumer vertices, float x0, float z0, float x1, float z1, int color) {
        float left = Math.min(x0, x1);
        float right = Math.max(x0, x1);
        float near = Math.min(z0, z1);
        float far = Math.max(z0, z1);
        vertices.addVertex(entry, left, 0f, near).setColor(color);
        vertices.addVertex(entry, left, 0f, far).setColor(color);
        vertices.addVertex(entry, right, 0f, far).setColor(color);
        vertices.addVertex(entry, right, 0f, near).setColor(color);
    }

    private static int alpha(float value) {
        return Mth.clamp(Math.round(value), 0, 255);
    }
}
