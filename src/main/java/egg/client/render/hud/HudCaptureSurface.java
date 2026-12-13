package egg.client.render.hud;

import com.mojang.renderpearl.api.GpuFormat;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import egg.client.mixin.GameRendererInvoker;
import egg.client.render.msdf.pipeline.DrawBatcher;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import egg.client.render.shader.FeaturePass;
import net.minecraft.client.renderer.fog.FogRenderer;
import java.util.List;
import java.util.function.Consumer;

public final class HudCaptureSurface implements AutoCloseable {
    private static HudCaptureSurface active;

    private TextureTarget framebuffer;
    private GuiRenderState guiState;
    private GuiRenderer guiRenderer;
    private int width;
    private int height;

    public static RenderTarget framebuffer(RenderTarget original) {
        return active == null ? original : active.framebuffer;
    }

    public static int width(int original) {
        return active == null ? original : active.width;
    }

    public static int height(int original) {
        return active == null ? original : active.height;
    }

    public static boolean isActive() {
        return active != null;
    }

    public RenderTarget capture(int width, int height, Consumer<GuiGraphicsExtractor> draw) {
        Minecraft client = Minecraft.getInstance();
        this.width = width;
        this.height = height;
        int scale = Math.max(1, client.getWindow().getGuiScale());
        int textureWidth = Math.max(1, width * scale);
        int textureHeight = Math.max(1, height * scale);
        if (framebuffer == null) {
            framebuffer = new TextureTarget("egg_target_hud", textureWidth, textureHeight, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
        } else if (framebuffer.width != textureWidth || framebuffer.height != textureHeight) {
            framebuffer.resize(textureWidth, textureHeight);
        }
        if (guiRenderer == null) {
            guiState = new GuiRenderState();
            guiRenderer = new GuiRenderer(guiState, FeaturePass.offscreenDispatcher(client), List.of());
        }

        DrawBatcher.flushPending();
        boolean wasBatching = DrawBatcher.isEnabled();
        var projection = RenderSystem.getProjectionMatrixBuffer();
        var projectionType = RenderSystem.getProjectionType();
        var originalFog = RenderSystem.getShaderFog();
        var originalLights = RenderSystem.getShaderLights();
        var noFog = ((GameRendererInvoker) client.gameRenderer).egg$getFogRenderer().getBuffer(FogRenderer.FogMode.NONE);
        var modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.identity();
        active = this;
        try {
            RenderSystem.setShaderFog(noFog);
            RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(
                    framebuffer.getColorTexture(), new org.joml.Vector4f(0.0f), framebuffer.getDepthTexture(), 0.0);
            DrawBatcher.setEnabledSilent(true);
            draw.accept(new GuiGraphicsExtractor(client, guiState, -1, -1));
            DrawBatcher.flushPending();
            guiRenderer.render();
            guiRenderer.endFrame();
            return framebuffer;
        } catch (RuntimeException exception) {
            resetRenderer();
            FeaturePass.closeModelMaskRenderer();
            throw exception;
        } finally {
            DrawBatcher.setEnabledSilent(wasBatching);
            active = null;
            if (guiState != null) {
                guiState.reset();
            }
            modelView.popMatrix();
            RenderSystem.setProjectionMatrix(projection, projectionType);
            RenderSystem.setShaderFog(originalFog);
            RenderSystem.setShaderLights(originalLights);
        }
    }

    private void resetRenderer() {
        if (guiRenderer != null) {
            try {
                guiRenderer.close();
            } catch (RuntimeException ignored) {
            }
            guiRenderer = null;
            guiState = null;
        }
    }

    @Override
    public void close() {
        resetRenderer();
        if (framebuffer != null) {
            framebuffer.destroyBuffers();
            framebuffer = null;
        }
    }
}
