package egg.client.render.world;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;

public record ItemGroundPose(float yaw, float pitch, float settled) {
    public static final float FLAT_ANGLE = Mth.HALF_PI;

    public static float restingPitch(AABB box) {
        return box.getZsize() < Math.min(box.getXsize(), box.getYsize()) * 0.65 ? FLAT_ANGLE : 0f;
    }

    public void place(PoseStack matrices, AABB box, float scale) {
        float sine = Mth.sin(pitch);
        float cosine = Mth.cos(pitch);
        double bottom = Math.min(box.minY * cosine, box.maxY * cosine)
                + Math.min(-box.minZ * sine, -box.maxZ * sine);
        matrices.translate(0, -bottom * scale + 0.006, 0);
        matrices.scale(scale, scale, scale);
        matrices.rotate(Axis.YP.rotation(yaw));
        matrices.rotate(Axis.XP.rotation(pitch));
    }

    public static void renderStack(ItemEntityRenderState state, PoseStack matrices, SubmitNodeCollector queue,
                                   int light, AABB bounds, RandomSource random) {
        if (state.count <= 0) return;
        state.item.submit(matrices, queue, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
        boolean flat = restingPitch(bounds) == FLAT_ANGLE;
        random.setSeed(state.seed);
        for (int i = 1; i < state.count; i++) {
            float side = (random.nextFloat() - 0.5f) * 0.16f;
            float depth = (random.nextFloat() - 0.5f) * 0.16f;
            matrices.pushPose();
            if (flat) matrices.translate(side, depth, -(bounds.getZsize() + 0.005) * i);
            else matrices.translate(side, Math.min(0.12, bounds.getYsize() * 0.2) * i, depth);
            state.item.submit(matrices, queue, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
            matrices.popPose();
        }
    }

    public interface Carrier {
        ItemGroundPose egg$getPose();
        void egg$setPose(ItemGroundPose pose);
        int egg$getRareColor();
        void egg$setRareColor(int color);
    }
}
