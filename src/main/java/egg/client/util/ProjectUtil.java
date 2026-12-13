package egg.client.util;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;

public final class ProjectUtil {
    private ProjectUtil() {}

    private static Minecraft mc() {
        return Minecraft.getInstance();
    }

    private static final Vector2f OUT_VEC2 = new Vector2f();
    private static final Vector3f WORK_VEC3 = new Vector3f();
    private static final Quaternionf WORK_QUAT = new Quaternionf();
    private static final Quaternionf BOB_QUAT = new Quaternionf();

    public static boolean toScreen(double x, double y, double z, Vector2f out) {
        Minecraft mc = mc();
        if (mc == null || mc.level == null || mc.getEntityRenderDispatcher() == null) {
            out.set(Float.MAX_VALUE, Float.MAX_VALUE);
            return false;
        }
        return toScreen(x, y, z, mc.getDeltaTracker().getGameTimeDeltaPartialTick(true), out);
    }

    private static final org.joml.Vector4f WORK_CLIP = new org.joml.Vector4f();

    public static boolean toScreen(double x, double y, double z, float tickDelta, Vector2f out) {
        Minecraft mc = mc();
        if (mc == null || mc.getWindow() == null || mc.getEntityRenderDispatcher() == null || mc.gameRenderer == null) {
            lastScale = 0.0f;
            out.set(Float.MAX_VALUE, Float.MAX_VALUE);
            return false;
        }
        if (egg.client.render.shader.ProjectionUtil.hasValidMatrices()) {
            if (!egg.client.render.shader.ProjectionUtil.worldToClip(x, y, z, WORK_CLIP)) {
                lastScale = 0.0f;
                out.set(Float.MAX_VALUE, Float.MAX_VALUE);
                return false;
            }
            float invW = 1.0f / WORK_CLIP.w;
            float sw = mc.getWindow().getGuiScaledWidth();
            float sh = mc.getWindow().getGuiScaledHeight();
            out.set((WORK_CLIP.x * invW + 1.0f) * 0.5f * sw, (1.0f - WORK_CLIP.y * invW) * 0.5f * sh);
            float scaleFactor = Math.max(1.0f, (float) mc.getWindow().getGuiScale());
            lastScale = Math.abs(egg.client.render.shader.ProjectionUtil.getPixelsPerBlock(Math.abs(WORK_CLIP.w)) / scaleFactor);
            return true;
        }
        Camera camera = mc.getEntityRenderDispatcher().camera;
        if (camera == null) {
            lastScale = 0.0f;
            out.set(Float.MAX_VALUE, Float.MAX_VALUE);
            return false;
        }

        Vec3 cameraPos = camera.position();
        camera.rotation().conjugate(WORK_QUAT);

        WORK_VEC3.set((float) (x - cameraPos.x), (float) (y - cameraPos.y), (float) (z - cameraPos.z));
        WORK_VEC3.rotate(WORK_QUAT);

        if (mc.options.bobView().get() && mc.getCameraEntity() instanceof AbstractClientPlayer player) {
            applyBobbing(player, WORK_VEC3, tickDelta);
        }

        float projectionScale = mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState.projectionMatrix.m11();
        double fov = projectionScale > 0 ? Math.toDegrees(2 * Math.atan(1 / projectionScale)) : mc.options.fov().get();
        return projectToScreen(WORK_VEC3, fov, out);
    }

    public static Vector2f toScreen(double x, double y, double z) {
        Vector2f res = new Vector2f();
        toScreen(x, y, z, res);
        return res;
    }

    public static Vector2f toScreen(double x, double y, double z, float tickDelta) {
        Vector2f res = new Vector2f();
        toScreen(x, y, z, tickDelta, res);
        return res;
    }

    private static void applyBobbing(AbstractClientPlayer player, Vector3f result, float tickDelta) {
        float distance = player.avatarState().getBackwardsInterpolatedWalkDistance(tickDelta);
        float stride = player.avatarState().getInterpolatedBob(tickDelta);
        float phase = distance * ((float) Math.PI);
        float xRotation = Math.abs(Mth.cos(phase - 0.2f) * stride) * 5.0f;
        float zRotation = Mth.sin(phase) * stride * 3.0f;

        BOB_QUAT.rotationX((float) Math.toRadians(xRotation));
        result.rotate(BOB_QUAT);
        BOB_QUAT.rotationZ((float) Math.toRadians(zRotation));
        result.rotate(BOB_QUAT);
        result.add(Mth.sin(phase) * stride * 0.5f, -Math.abs(Mth.cos(phase) * stride), 0.0f);
    }

    private static float lastScale = 1.0f;

    private static boolean projectToScreen(Vector3f result, double fov, Vector2f out) {
        Minecraft mc = mc();
        float halfWidth = mc.getWindow().getGuiScaledWidth() / 2.0f;
        float halfHeight = mc.getWindow().getGuiScaledHeight() / 2.0f;
        float tanHalfFov = (float) Math.tan(Math.toRadians(fov / 2.0d));
        float scaleY = halfHeight / (result.z * tanHalfFov);
        float windowAspect = halfHeight > 0.0f ? (halfWidth / halfHeight) : (16.0f / 9.0f);
        egg.client.module.render.AspectRatio ar = egg.client.module.ModuleManager.getInstance().getModule(egg.client.module.render.AspectRatio.class);
        float targetAspect = (ar != null && ar.isEnabled()) ? ar.getRatio() : windowAspect;
        float scaleX = scaleY * (windowAspect / Math.max(0.01f, targetAspect));
        if (result.z < 0.0f) {
            lastScale = Math.abs(scaleY);
            out.set((-result.x * scaleX) + halfWidth, (result.y * scaleY) + halfHeight);
            return true;
        }
        lastScale = 0.0f;
        out.set(Float.MAX_VALUE, Float.MAX_VALUE);
        return false;
    }

    public static float getLastScale() {
        return lastScale;
    }

    public static boolean isOnScreen(Vector2f screen) {
        if (screen == null) return false;
        Minecraft mc = mc();
        if (mc == null || mc.getWindow() == null) return false;
        return screen.x != Float.MAX_VALUE && screen.y != Float.MAX_VALUE
                && screen.x >= 0.0f && screen.y >= 0.0f
                && screen.x <= mc.getWindow().getGuiScaledWidth()
                && screen.y <= mc.getWindow().getGuiScaledHeight();
    }
}
