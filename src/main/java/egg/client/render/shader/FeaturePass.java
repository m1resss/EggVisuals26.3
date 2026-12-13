package egg.client.render.shader;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import egg.client.EggClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;

import java.util.Optional;
import java.util.OptionalDouble;

public final class FeaturePass {
    private static RenderBuffers modelMaskBuffers;
    private static FeatureRenderDispatcher modelMaskDispatcher;
    private static boolean loggedFailure;

    private FeaturePass() {
    }

    public static FeatureRenderDispatcher offscreenDispatcher(Minecraft client) {
        if (modelMaskDispatcher == null) {
            modelMaskBuffers = new RenderBuffers(1);
            modelMaskDispatcher = new FeatureRenderDispatcher(modelMaskBuffers, client.getModelManager(),
                    client.getAtlasManager(), client.font, client.gameRenderer.gameRenderState());
        }
        return modelMaskDispatcher;
    }

    public static void drawModelMask(Minecraft client, SubmitNodeStorage nodes, RenderTarget target) {
        if (client == null || nodes == null || target == null
                || target.getColorTextureView() == null || target.getDepthTextureView() == null) {
            return;
        }
        try {
            draw(offscreenDispatcher(client), nodes, target);
        } catch (RuntimeException exception) {
            closeModelMaskRenderer();
            if (!loggedFailure) {
                loggedFailure = true;
                EggClient.LOGGER.warn("Failed to render offscreen model mask pass; resetting dispatcher", exception);
            }
        }
    }

    public static void endModelMaskFrame() {
        if (modelMaskBuffers != null) {
            modelMaskBuffers.endFrame();
        }
    }

    public static void closeModelMaskRenderer() {
        if (modelMaskDispatcher != null) {
            try {
                modelMaskDispatcher.close();
            } catch (RuntimeException ignored) {
            }
            modelMaskDispatcher = null;
        }
        if (modelMaskBuffers != null) {
            try {
                modelMaskBuffers.close();
            } catch (RuntimeException ignored) {
            }
            modelMaskBuffers = null;
        }
    }

    public static void draw(FeatureRenderDispatcher dispatcher, SubmitNodeStorage nodes, RenderTarget target) {
        if (dispatcher == null || nodes == null || target == null
                || target.getColorTextureView() == null || target.getDepthTextureView() == null) {
            return;
        }
        try (var frame = dispatcher.prepareFrame(nodes);
             RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                     () -> "Egg model features", target.getColorTextureView(), Optional.empty(),
                     target.getDepthTextureView(), OptionalDouble.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            FeatureRenderDispatcher.renderAllFeatures(pass, frame);
        }
    }
}
