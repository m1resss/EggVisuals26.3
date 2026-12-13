package egg.client.render.shader;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4f;

public final class ProjectionUtil {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final Matrix4f modelViewMatrix = new Matrix4f();
    private static final Matrix4f projectionMatrix = new Matrix4f();
    private static boolean matricesValid = false;
    private static Frustum frustum;
    private static final Vector4f workVec4 = new Vector4f();

    public static boolean hasValidMatrices() {
        return matricesValid;
    }

    public static void updateMatrices(Matrix4f matrix4f, Matrix4f matrix4f2) {
        modelViewMatrix.set(matrix4f);
        projectionMatrix.set(matrix4f2);
        matricesValid = true;
        Frustum frustum2 = new Frustum(matrix4f, matrix4f2);
        Vec3 vec3d = MC.gameRenderer.mainCamera().position();
        frustum2.prepare(vec3d.x, vec3d.y, vec3d.z);
        frustum = frustum2;
    }

    public static boolean isVisible(AABB box) {
        return frustum == null || frustum.isVisible(box);
    }

    public static Vector2f worldToScreen(Vec3 vec3d) {
        return worldToScreen(vec3d.x, vec3d.y, vec3d.z);
    }

    public static boolean worldToScreen(Vec3 vec3d, Vector2f out) {
        return worldToScreen(vec3d.x, vec3d.y, vec3d.z, out);
    }

    public static boolean worldToScreen(double d, double d2, double d3, Vector2f out) {
        if (!worldToClip(d, d2, d3, workVec4)) return false;
        float invW = 1.0F / workVec4.w;
        int sw = MC.getWindow().getGuiScaledWidth();
        int sh = MC.getWindow().getGuiScaledHeight();
        out.set((workVec4.x * invW + 1.0F) * 0.5F * sw, (1.0F - workVec4.y * invW) * 0.5F * sh);
        return true;
    }

    public static boolean worldToClip(double x, double y, double z, Vector4f out) {
        if (!matricesValid) return false;
        Camera camera = MC.gameRenderer.mainCamera();
        if (camera == null) return false;
        Vec3 cameraPos = camera.position();
        out.set((float) (x - cameraPos.x), (float) (y - cameraPos.y), (float) (z - cameraPos.z), 1f)
                .mul(modelViewMatrix).mul(projectionMatrix);
        return out.w > 0f;
    }

    public static Vector2f worldToScreen(double d, double d2, double d3) {
        Vector2f res = new Vector2f();
        return worldToScreen(d, d2, d3, res) ? res : null;
    }

    public static float getPixelsPerBlock(double d) {
        return !matricesValid ? 0.0F : (float)(projectionMatrix.m11() * MC.getWindow().getHeight() / (2.0 * Math.max(d, 0.5)));
    }

    public static float getScaledSize(float f, double d) {
        return Mth.clamp(f * getPixelsPerBlock(d), 1.0F, 36.0F);
    }

    public static Matrix4f getInverseViewProjection(Matrix4f out) {
        return out.set(projectionMatrix).mul(modelViewMatrix).invert();
    }

    public static boolean isZeroToOneDepth() {
        return RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();
    }

    public static Vec3 getInterpolatedPos(Entity entity, float f) {
        return new Vec3(
            Mth.lerp(f, entity.xOld, entity.getX()),
            Mth.lerp(f, entity.yOld, entity.getY()),
            Mth.lerp(f, entity.zOld, entity.getZ())
        );
    }

    private ProjectionUtil() {
    }
}
