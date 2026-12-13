package egg.client.render.world;

import com.mojang.renderpearl.api.GpuFormat;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.TextureFilteringMethod;
import net.minecraft.client.renderer.GlobalSettingsUniform;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector4f;

public final class PearlCameraRenderer {
    public static final int WIDTH = 384;
    public static final int HEIGHT = 216;
    private static RenderTarget activeTarget;

    private final PreviewCamera camera = new PreviewCamera();
    private final Matrix4f projection = new Matrix4f();
    private final Matrix4f view = new Matrix4f();
    private TextureTarget framebuffer;
    private ProjectionMatrixBuffer projectionBuffer;
    private GlobalSettingsUniform globals;

    public record View(Vec3 position, Vec3 focus) {}

    @FunctionalInterface
    public interface TerrainPass {
        boolean render(Matrix4f view, Matrix4f projection, Vec3 position);
    }

    public static RenderTarget getActiveTarget() {
        return activeTarget;
    }

    public GpuTextureView getTexture() {
        return framebuffer == null ? null : framebuffer.getColorTextureView();
    }

    public boolean render(View frame, DeltaTracker ticks, GpuBufferSlice fog, Vector4f fogColor, TerrainPass terrain) {
        if (framebuffer == null) {
            Projection preview = new Projection();
            preview.setupPerspective(0.04f, 96.0f, 68.0f, WIDTH, HEIGHT);
            preview.getMatrix(projection);
            framebuffer = new TextureTarget("egg_pearl_camera", WIDTH, HEIGHT, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
            projectionBuffer = new ProjectionMatrixBuffer("egg_pearl_projection");
            globals = new GlobalSettingsUniform();
        }

        Minecraft client = Minecraft.getInstance();
        camera.place(frame);
        view.rotation(camera.rotation().conjugate(new Quaternionf()));
        var previousProjection = RenderSystem.getProjectionMatrixBuffer();
        var previousProjectionType = RenderSystem.getProjectionType();
        var previousGlobals = RenderSystem.getGlobalSettingsUniform();
        var previousFog = RenderSystem.getShaderFog();
        try {
            activeTarget = framebuffer;
            globals.update(WIDTH, HEIGHT, 1.0, client.level.getGameTime(), ticks.getGameTimeDeltaPartialTick(false), 0, camera.position(),
                    client.options.textureFiltering().get() == TextureFilteringMethod.RGSS);
            RenderSystem.setProjectionMatrix(projectionBuffer.getBuffer(projection), ProjectionType.PERSPECTIVE);
            RenderSystem.setShaderFog(fog);
            RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(
                    framebuffer.getColorTexture(), new Vector4f(fogColor.x, fogColor.y, fogColor.z, 1), framebuffer.getDepthTexture(), 0.0);
            return terrain.render(view, projection, frame.position());
        } finally {
            activeTarget = null;
            RenderSystem.setProjectionMatrix(previousProjection, previousProjectionType);
            RenderSystem.setGlobalSettingsUniform(previousGlobals);
            RenderSystem.setShaderFog(previousFog);
        }
    }

    public Vector2f project(Vec3 point) {
        Vec3 relative = point.subtract(camera.position());
        Vector4f clip = new Vector4f((float) relative.x, (float) relative.y, (float) relative.z, 1).mul(view).mul(projection);
        if (clip.w <= 0 || Math.abs(clip.x) >= clip.w * 0.92f || Math.abs(clip.y) >= clip.w * 0.88f) return null;
        return new Vector2f(0.5f + clip.x / (2 * clip.w), 0.5f - clip.y / (2 * clip.w));
    }

    public void close() {
        if (framebuffer == null) return;
        framebuffer.destroyBuffers();
        projectionBuffer.close();
        globals.close();
        framebuffer = null;
        projectionBuffer = null;
        globals = null;
    }

    private static final class PreviewCamera extends Camera {
        void place(View frame) {
            Vec3 direction = frame.focus().subtract(frame.position());
            setPosition(frame.position());
            setRotation((float) Math.toDegrees(Math.atan2(-direction.x, direction.z)),
                    (float) -Math.toDegrees(Math.atan2(direction.y, direction.horizontalDistance())));
        }
    }
}
