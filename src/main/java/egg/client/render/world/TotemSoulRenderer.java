package egg.client.render.world;

import com.mojang.renderpearl.api.GpuFormat;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.PoseStack;
import egg.client.render.shader.FlameUniforms;
import egg.client.render.shader.FlameUniformStorage;
import egg.client.render.shader.ProjectionUtil;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.Pose;
import org.joml.Vector2f;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public final class TotemSoulRenderer {
    private static final long DURATION = 1_550_000_000L;
    private static final int MAX_SOULS = 6;
    private static EntityRenderState renderingModel;

    private final List<Soul> souls = new ArrayList<>();
    private TextureTarget target;
    private final Vector2f feet = new Vector2f(), crown = new Vector2f();

    public static boolean isRenderingSoul(EntityRenderState state) {
        return state != null && state == renderingModel;
    }

    public void capture(Player player) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null) return;

        float tickDelta = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        EntityRenderState model = captureModel(client.getEntityRenderDispatcher().getRenderer(player), player, tickDelta);
        model.nameTag = null;
        model.outlineColor = EntityRenderState.NO_OUTLINE;
        model.shadowPieces.clear();
        model.shadowRadius = 0;
        model.leashStates = null;
        model.displayFireAnimation = false;
        model.lightCoords = LightCoordsUtil.FULL_BRIGHT;
        if (model instanceof LivingEntityRenderState living) {
            living.hasRedOverlay = false;
            living.pose = Pose.STANDING;
            living.bedOrientation = null;
            living.deathTime = 0;
            living.isAutoSpinAttack = false;
            living.isUpsideDown = false;
            living.walkAnimationSpeed = 0;
            living.walkAnimationPos = 0;
            living.xRot = 0;
        }
        if (model instanceof HumanoidRenderState body) {
            body.isFallFlying = body.isVisuallySwimming = body.isCrouching = body.isPassenger = false;
            body.swimAmount = 0;
        }
        if (model instanceof AvatarRenderState avatar) {
            avatar.fallFlyingTimeInTicks = 0;
            avatar.shouldApplyFlyingYRot = false;
        }
        if (model instanceof egg.client.render.BedrockRunState running) {
            running.egg$setBedrockRunning(false);
        }
        if (model instanceof egg.client.render.BendsRenderState bends) {
            bends.egg$setSprintBlend(0);
            bends.egg$setAirBlend(0);
            bends.egg$setVerticalVel(0);
            bends.egg$setLandImpact(0);
            bends.egg$setTurnStepActivity(0);
            bends.egg$setBodyYawDelta(0);
        }

        if (souls.size() >= MAX_SOULS) souls.removeFirst();
        souls.add(new Soul(client.level, player, model));
    }

    private static <S extends EntityRenderState> S captureModel(EntityRenderer<? super Player, S> renderer,
                                                               Player player, float tickDelta) {
        S snapshot = renderer.createRenderState();
        renderer.extractRenderState(player, snapshot, tickDelta);
        return snapshot;
    }

    public void render(Camera camera, GpuBufferSlice fog) {
        if (souls.isEmpty()) return;
        Minecraft client = Minecraft.getInstance();
        long now = System.nanoTime();
        souls.removeIf(soul -> soul.world != client.level || now - soul.started >= DURATION);
        if (souls.isEmpty()) return;

        RenderTarget screen = client.gameRenderer.mainRenderTarget();
        if (screen.getDepthTexture() == null || screen.width <= 0 || screen.height <= 0) return;
        if (target == null) {
            target = new TextureTarget("egg_totem_soul", screen.width, screen.height, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
        } else if (target.width != screen.width || target.height != screen.height) {
            target.resize(screen.width, screen.height);
        }

        Vec3 cameraPos = camera.position();
        CameraRenderState cameraState = new CameraRenderState();
        cameraState.pos = cameraPos;

        cameraState.blockPos = BlockPos.containing(cameraPos);
        cameraState.initialized = camera.isInitialized();
        cameraState.orientation = camera.rotation();

        float delta = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        for (Soul soul : souls) soul.follow(delta, now);
        souls.sort(Comparator.comparingDouble((Soul soul) -> soul.anchor.distanceToSqr(cameraPos)).reversed());
        EntityRenderDispatcher manager = client.getEntityRenderDispatcher();

        var encoder = RenderSystem.getDevice().createCommandEncoder();
        var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        GpuBufferSlice previousFog = RenderSystem.getShaderFog();

        GlStateSnapshot glState = GlStateSnapshot.capture();

        try {
            RenderSystem.setShaderFog(fog);
            for (Soul soul : souls) {
                float progress = Math.clamp((now - soul.started) / (float) DURATION, 0, 1);
                float opacity = .68f * smoothstep(progress / .14f) * (1 - smoothstep((progress - .38f) / .62f));
                if (opacity <= .004f) continue;

                double riseEase = 1.0 - Math.pow(1.0 - progress, 2.2);
                double lift = 0.45 + 1.65 * riseEase;
                Vec3 base = soul.anchor.add(0, lift, 0);
                Vec3 offset = base.subtract(cameraPos);
                PoseStack matrices = new PoseStack();
                matrices.translate(offset.x, offset.y, offset.z);

                encoder.clearColorTexture(target.getColorTexture(), new org.joml.Vector4f(0.0f));
                target.copyDepthFrom(screen);

                var nodes = new net.minecraft.client.renderer.SubmitNodeStorage();
                EntityRenderState model = soul.model;
                renderingModel = model;
                try {
                    manager.getRenderer(model).submit(model, matrices, nodes, cameraState);
                    egg.client.render.shader.FeaturePass.drawModelMask(client, nodes, target);
                } finally {
                    renderingModel = null;
                }

                int tint = (Math.round(opacity * 255) << 24) | 0x62DCFF;
                double bodyHeight = 1.8 * soul.player.getScale();
                boolean hasFeet = ProjectionUtil.worldToScreen(base, feet);
                boolean hasCrown = ProjectionUtil.worldToScreen(base.add(0, bodyHeight, 0), crown);
                if (!hasFeet && hasCrown && ProjectionUtil.worldToScreen(base.add(0, bodyHeight * 0.5, 0), feet)) {
                    feet.set(feet.x * 2f - crown.x, feet.y * 2f - crown.y);
                    hasFeet = true;
                }
                float h = Math.max(1f, client.getWindow().getGuiScaledHeight());
                float w = Math.max(1f, client.getWindow().getGuiScaledWidth());
                float span = (hasFeet && hasCrown) ? (feet.y - crown.y) / h : 0f;
                float elapsedSec = (now - soul.started) * 1.0e-9f;
                var uniforms = FlameUniformStorage.write(new FlameUniforms(
                        progress, feet.y / h, span, feet.x / w, h / w,
                        GlStateSnapshot.isOpenGl() ? 1f : 0f, elapsedSec, 0, 0));
                FullscreenPass.compositeWithFlame(Pipelines.TOTEM_SOUL, screen.getColorTextureView(),
                        target.getColorTextureView(), sampler, tint, uniforms);
            }
        } finally {

            RenderSystem.setShaderFog(previousFog);
            glState.restore();
        }
    }

    public void clear() {
        souls.clear();
        if (target != null) {
            target.destroyBuffers();
            target = null;
        }
    }

    private static float smoothstep(float progress) {
        float t = Math.clamp(progress, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static final class Soul {
        final ClientLevel world;
        final Player player;
        final EntityRenderState model;
        final long started = System.nanoTime();
        long lastFrame = started;
        Vec3 anchor;

        Soul(ClientLevel world, Player player, EntityRenderState model) {
            this.world = world;
            this.player = player;
            this.model = model;
            anchor = new Vec3(model.x, model.y, model.z);
        }

        void follow(float delta, long now) {
            if (player.isRemoved() || player.level() != world || !player.isAlive()) return;
            Vec3 pos = player.getPosition(delta);
            double dt = Math.max(0, (now - lastFrame) * 1e-9);
            lastFrame = now;
            double distance = anchor.distanceToSqr(pos);
            if (distance > 12.0 || dt > .3) {
                anchor = pos;
                return;
            }
            // Time-based lag, limited during sprinting and knockback.
            double lag = Math.min(Math.exp(-dt / .125), .76 / Math.sqrt(Math.max(1e-8, distance)));
            anchor = pos.lerp(anchor, lag);
        }
    }
}
