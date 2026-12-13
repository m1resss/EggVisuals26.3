package egg.client.render.world;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import egg.client.util.ColorUtil;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

public final class ItemExhibitRenderer {
    private static final int SEGMENTS = 20;

    private ItemExhibitRenderer() {
    }

    public static void render(PoseStack matrices, SubmitNodeCollector queue, AABB bounds, ItemGroundPose pose,
                              float age, int accent, float strength) {
        if (strength <= 0.01f || pose.settled() <= 0.01f) return;
        boolean flat = ItemGroundPose.restingPitch(bounds) == ItemGroundPose.FLAT_ANGLE;
        float radiusX = Math.max(0.14f, (float) bounds.getXsize() * 0.68f + 0.09f);
        float radiusZ = Math.max(0.15f, (float) (flat ? bounds.getYsize() : bounds.getZsize()) * 0.66f + 0.09f);
        float centerX = (float) ((bounds.minX + bounds.maxX) * 0.5);
        float centerZ = flat ? (float) ((bounds.minY + bounds.maxY) * 0.5) : (float) ((bounds.minZ + bounds.maxZ) * 0.5);
        float floor = flat ? (float) -bounds.maxZ : (float) bounds.minY;
        float height = flat ? 0.055f : Math.min(0.13f, (float) bounds.getYsize() * 0.28f + 0.04f);

        matrices.pushPose();
        matrices.rotate(com.mojang.math.Axis.XP.rotation(-pose.pitch()));
        matrices.translate(centerX, floor, centerZ);
        queue.submitCustomGeometry(matrices, RenderTypes.debugQuads(), (entry, consumer) -> {
            float phase = age * 0.052f;
            float opacity = strength * pose.settled();
            orbit(entry, consumer, radiusX, radiusZ, height, phase, accent, opacity);
            orbit(entry, consumer, radiusX, radiusZ, height, phase + Mth.PI, accent, opacity);
        });
        matrices.popPose();
    }

    private static void orbit(PoseStack.Pose entry, VertexConsumer consumer, float radiusX, float radiusZ,
                              float height, float phase, int accent, float opacity) {
        for (int i = 0; i < SEGMENTS; i++) {
            float start = i / (float) SEGMENTS;
            float end = (i + 1) / (float) SEGMENTS;
            float a = phase + start * 1.36f;
            float b = phase + end * 1.36f;
            float liftA = 0.012f + height * Mth.sin(start * Mth.PI);
            float liftB = 0.012f + height * Mth.sin(end * Mth.PI);
            int colorA = orbitColor(accent, opacity, start);
            int colorB = orbitColor(accent, opacity, end);
            vertex(entry, consumer, radiusX, radiusZ, a, liftA, 0f, colorA);
            vertex(entry, consumer, radiusX, radiusZ, b, liftB, 0f, colorB);
            vertex(entry, consumer, radiusX, radiusZ, b, liftB, 0.016f, colorB);
            vertex(entry, consumer, radiusX, radiusZ, a, liftA, 0.016f, colorA);
        }
    }

    private static void vertex(PoseStack.Pose entry, VertexConsumer consumer, float radiusX, float radiusZ,
                               float angle, float y, float edge, int color) {
        consumer.addVertex(entry, Mth.cos(angle) * (radiusX + edge), y, Mth.sin(angle) * (radiusZ + edge)).setColor(color);
    }

    private static int orbitColor(int accent, float opacity, float progress) {
        float fade = Mth.sin(progress * Mth.PI);
        int base = ColorUtil.lerp(accent, 0xFFF3EBFF, fade * 0.65f);
        return ColorUtil.withAlpha(base, Math.clamp(Math.round(opacity * fade * 230f), 0, 255));
    }
}
