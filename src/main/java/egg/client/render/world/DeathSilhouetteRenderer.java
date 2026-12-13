package egg.client.render.world;

import com.mojang.renderpearl.api.GpuFormat;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.PoseStack;
import egg.client.render.shader.FlameUniformStorage;
import egg.client.render.shader.FlameUniforms;
import egg.client.render.shader.FullscreenPass;
import egg.client.render.shader.GlStateSnapshot;
import egg.client.render.shader.Pipelines;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public final class DeathSilhouetteRenderer {
    private static final int MAX_SILHOUETTES = 8;

    private final List<Silhouette> entries = new ArrayList<>();
    private TextureTarget target;

    public void capture(Player player) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || player == null) return;

        float tickDelta = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        EntityRenderState model = captureModel(client.getEntityRenderDispatcher().getRenderer(player), player, tickDelta);
        model.nameTag = null;
        model.outlineColor = EntityRenderState.NO_OUTLINE;
        model.shadowPieces.clear();
        model.shadowRadius = 0;
        model.leashStates = null;
        model.displayFireAnimation = false;
        model.lightCoords = LightCoordsUtil.FULL_BRIGHT;
        if (model instanceof LivingEntityRenderState living) living.hasRedOverlay = false;

        float yawRad = player.getViewYRot(tickDelta) * Mth.DEG_TO_RAD;
        Vec3 backDir = new Vec3(Mth.sin(yawRad), 0.18, -Mth.cos(yawRad));

        if (entries.size() >= MAX_SILHOUETTES) {
            entries.removeFirst();
        }
        entries.add(new Silhouette(client.level, new Vec3(model.x, model.y, model.z), backDir, model, System.nanoTime()));
    }

    private static <S extends EntityRenderState> S captureModel(EntityRenderer<? super Player, S> renderer,
                                                               Player player, float tickDelta) {
        S snapshot = renderer.createRenderState();
        renderer.extractRenderState(player, snapshot, tickDelta);
        return snapshot;
    }

    public void render(Camera camera, GpuBufferSlice fog, float durationSeconds, int colorRgb,
                       boolean glitchEnabled, boolean glowEnabled, int motionMode) {
        if (entries.isEmpty()) return;
        Minecraft client = Minecraft.getInstance();
        long durationNanos = Math.max(200_000_000L, (long) (durationSeconds * 1_000_000_000.0));
        long now = System.nanoTime();
        entries.removeIf(e -> e.world() != client.level || now - e.started() >= durationNanos);
        if (entries.isEmpty()) return;

        RenderTarget screen = client.gameRenderer.mainRenderTarget();
        if (screen.getDepthTexture() == null || screen.width <= 0 || screen.height <= 0) return;
        if (target == null) {
            target = new TextureTarget("egg_death_silhouette", screen.width, screen.height, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
        } else if (target.width != screen.width || target.height != screen.height) {
            target.resize(screen.width, screen.height);
        }

        Vec3 cameraPos = camera.position();
        CameraRenderState cameraState = new CameraRenderState();
        cameraState.pos = cameraPos;

        cameraState.blockPos = BlockPos.containing(cameraPos);
        cameraState.initialized = camera.isInitialized();
        cameraState.orientation = camera.rotation();

        entries.sort(Comparator.comparingDouble((Silhouette s) -> s.origin().distanceToSqr(cameraPos)).reversed());
        EntityRenderDispatcher manager = client.getEntityRenderDispatcher();

        var encoder = RenderSystem.getDevice().createCommandEncoder();
        var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        GpuBufferSlice previousFog = RenderSystem.getShaderFog();


        GlStateSnapshot glState = GlStateSnapshot.capture();

        try {
            RenderSystem.setShaderFog(fog);
            for (Silhouette s : entries) {
                float elapsedSec = (now - s.started()) / 1_000_000_000.0f;
                float progress = Mth.clamp(elapsedSec / durationSeconds, 0.0f, 1.0f);
                float ease = 1.0f - (1.0f - progress) * (1.0f - progress) * (1.0f - progress);
                float opacity = 0.72f * smoothstep(progress / 0.08f) * (1.0f - smoothstep((progress - 0.35f) / 0.65f));
                if (opacity <= 0.004f) continue;

                Vec3 drift = switch (motionMode) {
                    case 1 -> new Vec3(0.0, 0.06 + 1.35 * ease, 0.0); // Взлёт
                    case 2 -> s.backDir().scale(0.95 * ease).add(0.0, 0.25 * ease, 0.0); // Отдача
                    default -> Vec3.ZERO; // На месте
                };
                Vec3 offset = s.origin().add(drift).subtract(cameraPos);
                PoseStack matrices = new PoseStack();
                matrices.translate(offset.x, offset.y, offset.z);

                encoder.clearColorTexture(target.getColorTexture(), new org.joml.Vector4f(0.0f));
                target.copyDepthFrom(screen);


                var nodes = new net.minecraft.client.renderer.SubmitNodeStorage();
                EntityRenderState model = s.model();
                manager.getRenderer(model).submit(model, matrices, nodes, cameraState);
                egg.client.render.shader.FeaturePass.drawModelMask(client, nodes, target);




                int tint = (Math.round(opacity * 255.0f) << 24) | (colorRgb & 0x00FFFFFF);
                GpuBufferSlice uniforms = FlameUniformStorage.write(new FlameUniforms(
                        elapsedSec,
                        progress,
                        glitchEnabled ? 1.0f : 0.0f,
                        glowEnabled ? 1.0f : 0.0f,
                        0.0f, 0.0f, 0.0f, 0.0f, 0.0f
                ));
                FullscreenPass.compositeWithFlame(Pipelines.TOTEM_SILHOUETTE, screen.getColorTextureView(),
                        target.getColorTextureView(), sampler, tint, uniforms);
            }
        } finally {


            RenderSystem.setShaderFog(previousFog);
            glState.restore();
        }
    }

    public void clear() {
        entries.clear();
        if (target != null) {
            target.destroyBuffers();
            target = null;
        }
    }

    private static float smoothstep(float progress) {
        float t = Mth.clamp(progress, 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }

    private record Silhouette(ClientLevel world, Vec3 origin, Vec3 backDir, EntityRenderState model, long started) {
    }
}
