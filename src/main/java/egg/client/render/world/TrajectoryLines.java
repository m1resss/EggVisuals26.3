package egg.client.render.world;

import com.mojang.blaze3d.vertex.BufferBuilder;
import egg.client.util.ColorUtil;
import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public final class TrajectoryLines {
    private static final double NEAR_PLANE = 0.075;
    private static final double HAND_MERGE_LENGTH = 2.4;

    private final BufferBuilder mesh;
    private final Vec3 camera;
    private final Vec3 cameraForward;
    private final float width;
    private final float pixelScale;
    private final boolean glow;

    public TrajectoryLines(BufferBuilder mesh, Vec3 camera, Vec3 cameraForward, float width, float pixelScale, boolean glow) {
        this.mesh = mesh;
        this.camera = camera;
        this.cameraForward = cameraForward;
        this.width = width * pixelScale;
        this.pixelScale = pixelScale;
        this.glow = glow;
    }

    public void path(List<Vec3> points, Vec3 handOffset, int color) {
        int stroke = ColorUtil.interpolate(color, 0xFFFFFFFF, 0.20f);
        if (handOffset.lengthSqr() < 1e-7) {
            for (int i = 1; i < points.size(); i++) {
                segment(points.get(i - 1), points.get(i), stroke, width, 0.84f, 0.84f);
            }
            return;
        }

        double mergeLength = 0.0;
        for (int i = 1; i < points.size() && mergeLength < HAND_MERGE_LENGTH; i++) {
            mergeLength += points.get(i - 1).distanceTo(points.get(i));
        }
        mergeLength = Math.min(mergeLength, HAND_MERGE_LENGTH);
        if (mergeLength < 1e-5) return;

        Vec3 offset = handOffset.scale(Math.min(1.0, mergeLength / 0.60));
        Vec3 previous = points.getFirst().add(offset);
        double travelled = 0.0;
        for (int i = 1; i < points.size(); i++) {
            Vec3 a = points.get(i - 1);
            Vec3 b = points.get(i);
            double length = a.distanceTo(b);
            if (length < 1e-5) continue;
            int slices = travelled < mergeLength ? Math.min(16, Math.max(1, (int) Math.ceil(length / 0.19))) : 1;
            for (int j = 1; j <= slices; j++) {
                double distance = travelled + length * j / slices;
                Vec3 point = j == slices ? b : a.lerp(b, (double) j / slices);
                if (distance < mergeLength) {
                    point = point.add(offset.scale(1.0 - smooth(distance / mergeLength)));
                }
                float alphaStart = handAlpha(distance - length / slices);
                segment(previous, point, stroke, width, alphaStart, handAlpha(distance));
                previous = point;
            }
            travelled += length;
        }
    }

    public void impactRay(Vec3 start, Vec3 end, int color) {
        segment(start, end, ColorUtil.interpolate(color, 0xFFFFFFFF, 0.3f), Math.min(width, 1.15f * pixelScale), 0.70f, 0f);
    }

    private void segment(Vec3 from, Vec3 to, int color, float thickness, float startAlpha, float endAlpha) {
        Vec3 a = from.subtract(camera);
        Vec3 b = to.subtract(camera);
        double aDepth = a.dot(cameraForward);
        double bDepth = b.dot(cameraForward);
        if (aDepth > bDepth) {
            Vec3 previous = a;
            a = b;
            b = previous;
            double depth = aDepth;
            aDepth = bDepth;
            bDepth = depth;
            float alpha = startAlpha;
            startAlpha = endAlpha;
            endAlpha = alpha;
        }
        if (bDepth < NEAR_PLANE) return;
        if (aDepth < NEAR_PLANE) {
            double t = (NEAR_PLANE - aDepth) / (bDepth - aDepth);
            a = a.lerp(b, t);
            startAlpha = (float) Mth.lerp(t, startAlpha, endAlpha);
        }
        Vec3 delta = b.subtract(a);
        if (delta.lengthSqr() < 1e-10) return;
        Vec3 direction = delta.normalize();
        if (glow) {
            emit(a, direction, color, startAlpha * 0.16f, thickness + 1.8f * pixelScale);
            emit(b, direction, color, endAlpha * 0.16f, thickness + 1.8f * pixelScale);
        }
        emit(a, direction, color, startAlpha, thickness);
        emit(b, direction, color, endAlpha, thickness);
    }

    private void emit(Vec3 pos, Vec3 direction, int color, float alpha, float thickness) {
        mesh.addVertex((float) pos.x, (float) pos.y, (float) pos.z).setColor(ColorUtil.withAlpha(color, Math.round(255f * alpha)))
                .setNormal((float) direction.x, (float) direction.y, (float) direction.z).setLineWidth(thickness);
    }

    private static float handAlpha(double distance) {
        return 0.20f + 0.68f * (float) smooth(distance / 0.72);
    }

    private static double smooth(double value) {
        double t = Math.clamp(value, 0.0, 1.0);
        return t * t * (3.0 - 2.0 * t);
    }
}
