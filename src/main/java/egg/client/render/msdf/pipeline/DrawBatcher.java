package egg.client.render.msdf.pipeline;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import egg.client.render.msdf.ScissorUtil;
import egg.client.render.hud.HudCaptureSurface;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Optional;
import net.minecraft.client.Minecraft;

public final class DrawBatcher {

    public interface Batched {
        default int batchLayer() {
            return 0;
        }
        void uploadBatch(CommandEncoder encoder);
        void drawBatch(RenderPass pass);
        void discardBatch();
    }

    private static final Vector4f COLOR_MODULATOR = new Vector4f(1f, 1f, 1f, 1f);
    private static final Vector3f MODEL_OFFSET = new Vector3f(0, 0, 0);
    private static final Matrix4f TEXTURE_MATRIX = new Matrix4f();
    private static final Comparator<Batched> LAYER_COMPARATOR = Comparator.comparingInt(Batched::batchLayer);

    private static final ArrayList<Batched> active = new ArrayList<>(8);
    private static boolean enabled = false;

    private DrawBatcher() {
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static void setEnabled(boolean value) {
        if (!value) {
            flushPending();
        }
        enabled = value;
    }

    public static void setEnabledSilent(boolean value) {
        enabled = value;
    }

    public static void register(Batched owner) {
        if (!active.contains(owner)) {
            active.add(owner);
        }
    }

    public static void flushPending() {
        if (active.isEmpty()) return;
        try {
            var clip = ScissorUtil.getActiveScissor();
            Minecraft client = Minecraft.getInstance();
            if ((clip != null && clip.isEmpty()) || client == null || client.gameRenderer.mainRenderTarget() == null) return;

            active.sort(LAYER_COMPARATOR);
            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            for (Batched owner : active) owner.uploadBatch(encoder);
            GpuBufferSlice dynamicTransforms = writeDynamicTransforms();

            try (RenderPass pass = encoder.createRenderPass(
                    () -> "egg:2d_batch",
                    HudCaptureSurface.framebuffer(client.gameRenderer.mainRenderTarget()).getColorTextureView(),
                    Optional.empty())) {
                if (clip != null) pass.enableScissor(clip.a(), clip.b(), clip.c(), clip.d());
                RenderSystem.bindDefaultUniforms(pass);
                pass.setUniform("DynamicTransforms", dynamicTransforms);
                for (Batched owner : active) owner.drawBatch(pass);
            }
        } finally {
            for (int i = 0; i < active.size(); i++) {
                active.get(i).discardBatch();
            }
            active.clear();
        }
    }

    public static void drawImmediate(Batched owner) {
        drawImmediate(owner, true);
    }

    public static void drawImmediate(Batched owner, boolean upload) {
        try {
            var clip = ScissorUtil.getActiveScissor();
            Minecraft client = Minecraft.getInstance();
            if ((clip != null && clip.isEmpty()) || client == null || client.gameRenderer.mainRenderTarget() == null) return;

            CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
            if (upload) owner.uploadBatch(encoder);
            GpuBufferSlice dynamicTransforms = writeDynamicTransforms();

            try (RenderPass pass = encoder.createRenderPass(
                    () -> "egg:2d_immediate",
                    HudCaptureSurface.framebuffer(client.gameRenderer.mainRenderTarget()).getColorTextureView(),
                    Optional.empty())) {
                if (clip != null) pass.enableScissor(clip.a(), clip.b(), clip.c(), clip.d());
                RenderSystem.bindDefaultUniforms(pass);
                pass.setUniform("DynamicTransforms", dynamicTransforms);
                owner.drawBatch(pass);
            }
        } finally {
            owner.discardBatch();
        }
    }

    private static GpuBufferSlice writeDynamicTransforms() {
        return RenderSystem.getDynamicUniforms().writeTransform(
                RenderSystem.getModelViewMatrixCopy(),
                COLOR_MODULATOR,
                MODEL_OFFSET,
                TEXTURE_MATRIX
        );
    }
}
