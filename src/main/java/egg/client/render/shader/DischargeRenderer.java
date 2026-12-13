package egg.client.render.shader;

import com.mojang.renderpearl.api.GpuFormat;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector2f;

public enum DischargeRenderer {
    INSTANCE;

    private TextureTarget captureTarget;
    private final PingPongBlurTarget blur = new PingPongBlurTarget("egg_discharge_blur");
    private final Vector2f center = new Vector2f();

    public void render(PoseStack matrices, Camera camera, float partialTick, Entity entity,
                       int color, float clock, float impactAge, float radius) {
        Vec3 chest = ProjectionUtil.getInterpolatedPos(entity,partialTick)
                .add(0,entity.getBbHeight()*.59,0);
        if (!ProjectionUtil.worldToScreen(chest,center) || !prepareTargets()) return;
        Minecraft mc = Minecraft.getInstance();
        var frame = mc.gameRenderer.mainRenderTarget();
        float x = center.x/mc.getWindow().getGuiScaledWidth();
        float y = 1-center.y/mc.getWindow().getGuiScaledHeight();
        float block = Math.abs(ProjectionUtil.getPixelsPerBlock(camera.position().distanceTo(chest)));
        if (block < .01f || !Float.isFinite(block)) return;
        float height = Math.max(.25f,entity.getBbHeight());
        float width = Math.max(.15f,entity.getBbWidth());
        float spread = Mth.clamp(block*height*.011f*radius,1.15f,12f);
        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        EntityMaskRenderer.renderEntities(captureTarget,matrices,camera,partialTick,List.of(entity));
        try (var ignored = FullscreenPass.guardState()) {
            FullscreenPass.blitUnflipped(Pipelines.GLOW_MASK,blur.getFramebuffer(),
                    captureTarget.getColorTextureView(),sampler,spread);
            blur.blur(blur.getColorView(),spread,spread,sampler);
            FullscreenPass.drawDischargeShell(Pipelines.DISCHARGE_SHELL,frame.getColorTextureView(),
                    blur.getColorView(),captureTarget.getColorTextureView(),sampler,
                    color,clock,impactAge,x,y,block/frame.height,(float)frame.width/frame.height,
                    width,height,radius,(entity.getId() & 1023)*.131f);
        }
    }

    private boolean prepareTargets() {
        Minecraft minecraftClient = Minecraft.getInstance();
        RenderTarget framebuffer = minecraftClient.gameRenderer.mainRenderTarget();
        if (framebuffer != null && framebuffer.getColorTextureView() != null) {
            int i = framebuffer.width;
            int i2 = framebuffer.height;
            if (this.captureTarget == null) {
                this.captureTarget = new TextureTarget("egg_discharge_capture", i, i2, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
            } else if (this.captureTarget.width != i || this.captureTarget.height != i2) {
                this.captureTarget.resize(i, i2);
            }

            this.blur.resize(Math.max(1,i / 2), Math.max(1,i2 / 2));
            return true;
        } else {
            return false;
        }
    }

    public void reset() {
        if (this.captureTarget != null) {
            this.captureTarget.destroyBuffers();
        }

        this.captureTarget = null;
        this.blur.close();
    }
}
