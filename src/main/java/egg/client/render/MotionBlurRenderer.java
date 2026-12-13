package egg.client.render;

import com.mojang.renderpearl.api.GpuFormat;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import egg.client.module.ModuleManager;
import egg.client.module.render.MotionBlur;
import egg.client.render.shader.*;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public enum MotionBlurRenderer {
    INSTANCE;

    private static final BlurRectUniforms DEFAULT_RECT_UNIFORMS = new BlurRectUniforms(0.0F, 0.0F, 1.0F, 1.0F, 0.0F);
    private final Matrix4f projection = new Matrix4f();
    private final Vector3f velocity = new Vector3f();
    private final Vector3f tempVelocity = new Vector3f();
    private TextureTarget captureTarget;
    private TextureTarget accumTarget;
    private boolean firstFrame = true;
    private long lastTime;
    private ClientLevel lastWorld;
    private Vec3 lastPos;
    private float lastYaw;
    private float lastPitch;
    private float yawSpeed;
    private float pitchSpeed;

    public void setProjection(Matrix4f matrix4f) {
        this.projection.set(matrix4f);
    }

    public void render(GameRenderer gameRenderer) {
        Minecraft mc = Minecraft.getInstance();
        MotionBlur module = ModuleManager.getInstance().getModule(MotionBlur.class);
        if (module == null || !module.isEnabled() || mc.player == null || mc.level == null) {
            this.reset();
            return;
        }

        if (module.getDisableInGui().isEnabled() && mc.gui.screen() != null) {
            this.reset();
            return;
        }

        if (module.getMode().is("Natural")) {
            this.reset();
            return;
        }

        RenderTarget framebuffer = mc.gameRenderer.mainRenderTarget();
        if (!isFramebufferUsable(framebuffer)) {
            return;
        }

        int w = framebuffer.width;
        int h = framebuffer.height;

        GpuSampler linearSampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        GpuSampler nearestSampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);

        if (module.getMode().is("Лунар")) {
            this.renderLunar(framebuffer, module, w, h, linearSampler, nearestSampler);
        } else {
            this.renderShader(gameRenderer, framebuffer, module, w, h, linearSampler, nearestSampler);
        }

        AccumBlurUniformStorage.clear();
        MotionBlurUniformStorage.clear();
    }

    private void renderLunar(RenderTarget framebuffer, MotionBlur module, int w, int h, GpuSampler linearSampler, GpuSampler nearestSampler) {
        this.captureTarget = ensureTarget(this.captureTarget, "egg_motion_blur_capture", w, h);
        this.accumTarget = ensureTarget(this.accumTarget, "egg_motion_blur_accum", w, h);

        GpuBufferSlice rectUbo = BlurRectUniformStorage.write(DEFAULT_RECT_UNIFORMS);

        if (this.firstFrame) {
            try (FullscreenPass.RenderStateGuard guard = FullscreenPass.guardState()) {
                FullscreenPass.blitWithUniforms(Pipelines.CLAMP_COPY, this.accumTarget, framebuffer.getColorTextureView(), nearestSampler, rectUbo);
            }
            this.firstFrame = false;
            return;
        }

        float strength = (float) module.getStrength().getValue();
        float factor = Math.clamp(strength / 10.0f, 0.05f, 0.95f);
        GpuBufferSlice accumUbo = AccumBlurUniformStorage.write(new AccumBlurUniforms(factor));

        try (FullscreenPass.RenderStateGuard guard = FullscreenPass.guardState()) {
            FullscreenPass.blitWithUniforms(Pipelines.CLAMP_COPY, this.captureTarget, framebuffer.getColorTextureView(), nearestSampler, rectUbo);
            FullscreenPass.drawMotionBlurAccum(
                Pipelines.MOTION_BLUR_ACCUM, framebuffer, this.captureTarget.getColorTextureView(), this.accumTarget.getColorTextureView(), linearSampler, accumUbo
            );
            FullscreenPass.blitWithUniforms(Pipelines.CLAMP_COPY, this.accumTarget, framebuffer.getColorTextureView(), nearestSampler, rectUbo);
        }
    }

    private void renderShader(GameRenderer gameRenderer, RenderTarget framebuffer, MotionBlur module, int w, int h, GpuSampler linearSampler, GpuSampler nearestSampler) {
        Camera camera = gameRenderer.mainCamera();
        Minecraft mc = Minecraft.getInstance();
        this.updateVelocity(camera, mc.level);

        float strength = (float) module.getStrength().getValue();
        float f = (strength / 10.0f) * (1.0f / 60.0f);
        boolean flag = Math.abs(this.yawSpeed) + Math.abs(this.pitchSpeed) > 0.5F;

        if (this.velocity.length() > 0.5F || flag) {
            GpuBufferSlice gpuBufferSlice = MotionBlurUniformStorage.write(this.buildUniforms(camera, f));
            this.captureTarget = ensureTarget(this.captureTarget, "egg_motion_blur_capture", w, h);

            try (FullscreenPass.RenderStateGuard guard = FullscreenPass.guardState()) {
                GpuBufferSlice gpuBufferSlice2 = BlurRectUniformStorage.write(DEFAULT_RECT_UNIFORMS);
                FullscreenPass.blitWithUniforms(Pipelines.CLAMP_COPY, this.captureTarget, framebuffer.getColorTextureView(), nearestSampler, gpuBufferSlice2);
                FullscreenPass.drawMotionBlur(
                    Pipelines.MOTION_BLUR, framebuffer, this.captureTarget.getColorTextureView(), framebuffer.getDepthTextureView(), linearSampler, nearestSampler, gpuBufferSlice
                );
            }
        }
    }

    public void reset() {
        if (this.captureTarget != null) {
            this.captureTarget.destroyBuffers();
            this.captureTarget = null;
        }
        if (this.accumTarget != null) {
            this.accumTarget.destroyBuffers();
            this.accumTarget = null;
        }

        this.firstFrame = true;
        this.lastTime = 0L;
        this.lastWorld = null;
        this.lastPos = null;
        this.yawSpeed = 0.0F;
        this.pitchSpeed = 0.0F;
        this.velocity.zero();
    }

    private void updateVelocity(Camera camera, ClientLevel clientWorld) {
        long l = System.nanoTime();
        float f = this.lastTime == 0L ? 0.0F : (float)(l - this.lastTime) / 1.0E9F;
        this.lastTime = l;
        Vec3 vec3d = camera.position();
        float f2 = camera.yRot();
        float f3 = camera.xRot();
        boolean flag = this.lastPos != null && clientWorld == this.lastWorld && f > 0.0F && f < 0.2F && vec3d.distanceToSqr(this.lastPos) < 100.0;
        if (flag) {
            float f4 = 1.0F - (float)Math.exp(-f / 0.05F);
            this.yawSpeed = Mth.lerp(f4, this.yawSpeed, Mth.wrapDegrees(f2 - this.lastYaw) / f);
            this.pitchSpeed = Mth.lerp(f4, this.pitchSpeed, (f3 - this.lastPitch) / f);
            this.tempVelocity.set((float)(vec3d.x - this.lastPos.x), (float)(vec3d.y - this.lastPos.y), (float)(vec3d.z - this.lastPos.z)).div(f);
            this.velocity.lerp(this.tempVelocity, f4);
        } else {
            this.yawSpeed = 0.0F;
            this.pitchSpeed = 0.0F;
            this.velocity.zero();
        }

        this.lastWorld = clientWorld;
        this.lastPos = vec3d;
        this.lastYaw = f2;
        this.lastPitch = f3;
    }

    private MotionBlurUniforms buildUniforms(Camera camera, float f) {
        Matrix4f matrix4f;
        Matrix4f matrix4f2;
        Vector3f vector3f;
        Vector3f vector3f2;
        Entity entity;
        boolean flag;
        label31: {
            float f2 = camera.yRot() - this.yawSpeed * f;
            float f3 = Mth.clamp(camera.xRot() - this.pitchSpeed * f, -90.0F, 90.0F);
            matrix4f = viewRotation(camera.yRot(), camera.xRot()).invert();
            Vector3f vector3f3 = new Vector3f(this.velocity).mul(f * 0.02F);
            matrix4f2 = viewRotation(f2, f3).translate(vector3f3).mul(matrix4f);
            vector3f = new Vector3f(Float.MAX_VALUE);
            vector3f2 = new Vector3f(-Float.MAX_VALUE);
            entity = camera.entity();
            boolean flag2;
            if (entity != null) {
                if (!camera.isDetached()) {
                    flag = entity.isPassenger();
                    break label31;
                }
                flag2 = true;
            } else {
                flag2 = false;
            }
            flag = flag2;
        }

        if (flag) {
            Vec3 vec3d = camera.position();
            float f4 = camera.getCameraEntityPartialTicks(Minecraft.getInstance().getDeltaTracker());

            for (Entity entity2 : new Entity[]{entity, entity.getRootVehicle()}) {
                Vec3 vec3d2 = entity2.getPosition(f4).subtract(vec3d);
                float f5 = entity2.getBbWidth() * 0.5F + 0.4F;
                vector3f.min(new Vector3f((float)vec3d2.x - f5, (float)vec3d2.y - 0.2F, (float)vec3d2.z - f5));
                vector3f2.max(new Vector3f((float)vec3d2.x + f5, (float)vec3d2.y + entity2.getBbHeight() + 0.4F, (float)vec3d2.z + f5));
            }
        }

        return new MotionBlurUniforms(
            this.projection,
            new Matrix4f(this.projection).invert(),
            matrix4f2,
            matrix4f,
            vector3f,
            vector3f2,
            flag,
            GlStateSnapshot.isOpenGl() ? 0.0F : 1.0F,
            0.25F,
            ProjectionUtil.isZeroToOneDepth()
        );
    }

    private static Matrix4f viewRotation(float f, float f2) {
        Quaternionf quaternionf = new Quaternionf().rotationYXZ((float) Math.PI - f * (float) (Math.PI / 180.0), -f2 * (float) (Math.PI / 180.0), 0.0F);
        return new Matrix4f().rotation(quaternionf.conjugate());
    }

    private static TextureTarget ensureTarget(TextureTarget simpleFramebuffer, String name, int i, int i2) {
        int i3 = Math.max(1, i);
        int i4 = Math.max(1, i2);
        if (simpleFramebuffer == null) {
            return new TextureTarget(name, i3, i4, GpuFormat.RGBA8_UNORM, null);
        }

        if (simpleFramebuffer.width != i3 || simpleFramebuffer.height != i4) {
            simpleFramebuffer.resize(i3, i4);
        }

        return simpleFramebuffer;
    }

    private static boolean isFramebufferUsable(RenderTarget framebuffer) {
        return framebuffer != null && framebuffer.getColorTexture() != null && framebuffer.width > 0 && framebuffer.height > 0;
    }
}
