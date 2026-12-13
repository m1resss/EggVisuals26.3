package egg.client.render.world;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.math.Axis;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.Pipelines;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import egg.client.render.WorldMeshBuffer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class ShahedKillRenderer {
    private static final float WALK_END_SEC = 1.90f;
    private static final float TURN_START_SEC = 1.90f;
    private static final float TURN_DUR_SEC = 0.48f;
    private static final float LOOK_START_SEC = 2.02f;
    private static final float LOOK_DUR_SEC = 0.44f;
    private static final float DRONE_START_SEC = 1.35f;
    private static final float IMPACT_SEC = 2.75f;
    private static final float TOTAL_SEC = 4.95f;
    private static final long TOTAL_NANOS = (long) (TOTAL_SEC * 1_000_000_000.0);
    private static final int MAX_EFFECTS = 4;
    private static final float PX = 0.9375f / 16.0f;

    private static final int[] SOIL_PALETTE = {
            0x18130E,
            0x120E0B,
            0x201812,
            0x0E0B09,
            0x281F17,
            0x1A1410
    };

    private final List<ShahedInstance> instances = new ArrayList<>();
    private final Map<EntityRenderState, PoseSnapshot> pendingPoses = new IdentityHashMap<>();
    private final Random random = new Random();
    private final ByteBufferBuilder fireAlloc = new ByteBufferBuilder(8192);

    public boolean spawn(Minecraft mc, Vec3 origin, EntityRenderState model, boolean sound, int fireColor) {
        if (mc == null || mc.level == null || mc.player == null || model == null) return false;
        if (instances.size() >= MAX_EFFECTS) {
            instances.removeFirst();
        }

        float initialYaw = model instanceof LivingEntityRenderState living ? living.bodyRot : 0.0f;
        PathResult path = buildWalkPath(mc, mc.level, origin, initialYaw);
        float behindRad = (float) Math.toRadians(path.walkYaw + 180.0f + (random.nextBoolean() ? 14.0f : -14.0f));
        float bx = -Mth.sin(behindRad);
        float bz = Mth.cos(behindRad);

        Vec3 endPos = path.points[path.points.length - 1];
        Vec3 impactPos = endPos.add(0.0, 0.88, 0.0);
        Vec3 skyStart = endPos.add(bx * 14.5, 22.0, bz * 14.5);

        instances.add(new ShahedInstance(
                mc.level,
                System.nanoTime(),
                model,
                path.walkYaw,
                path.points,
                endPos,
                impactPos,
                skyStart,
                sound,
                fireColor
        ));
        return true;
    }

    public boolean isRendering(EntityRenderState state) {
        return pendingPoses.containsKey(state);
    }

    public boolean applyPose(HumanoidRenderState state, HumanoidModel<?> model) {
        PoseSnapshot pose = pendingPoses.get(state);
        if (pose == null) {
            return false;
        }
        model.body.yRot = pose.chestYaw;
        model.body.zRot = pose.chestRoll;
        model.body.xRot = pose.chestPitch;

        model.rightLeg.xRot = pose.rThigh;
        model.leftLeg.xRot = pose.lThigh;
        model.rightLeg.zRot = -0.025f;
        model.leftLeg.zRot = 0.025f;

        model.rightArm.xRot = pose.rShoulderPitch;
        model.leftArm.xRot = pose.lShoulderPitch;
        model.rightArm.yRot = pose.rShoulderYaw;
        model.leftArm.yRot = pose.lShoulderYaw;
        model.rightArm.zRot = pose.rShoulderRoll;
        model.leftArm.zRot = pose.lShoulderRoll;

        model.head.yRot = pose.headYaw;
        model.head.xRot = pose.headPitch;
        model.head.zRot = pose.headRoll;
        return true;
    }

    public void queueModels(Minecraft mc, PoseStack matrices, SubmitNodeCollector queue, CameraRenderState camera) {
        pendingPoses.clear();
        if (mc == null || mc.level == null || instances.isEmpty()) return;
        long now = System.nanoTime();
        instances.removeIf(inst -> inst.world != mc.level || now - inst.startedNanos >= TOTAL_NANOS);
        if (instances.isEmpty()) return;

        EntityRenderDispatcher manager = mc.getEntityRenderDispatcher();
        for (ShahedInstance inst : instances) {
            float t = (now - inst.startedNanos) / 1_000_000_000.0f;
            if (t >= IMPACT_SEC) continue;

            float walkRaw = Math.clamp(t / WALK_END_SEC, 0.0f, 1.0f);
            float walkU = easeInOutQuad(walkRaw);
            Vec3 pos = samplePath(inst.pathPoints, walkU);

            float rampIn = smooth(t / 0.16f);
            float rampOut = 1.0f - smooth((t - (WALK_END_SEC - 0.22f)) / 0.22f);
            float walkAmp = rampIn * rampOut;
            float walkPhase = walkU * 4.5f * Mth.PI;
            float turnU = smooth((t - TURN_START_SEC) / TURN_DUR_SEC);
            float lookU = smooth((t - LOOK_START_SEC) / LOOK_DUR_SEC);

            PoseSnapshot pose = computePose(walkAmp, walkPhase, turnU, lookU, t);
            float bodyYaw = inst.walkYaw + 172.0f * turnU;
            int light = net.minecraft.util.LightCoordsUtil.getLightCoords(mc.level, BlockPos.containing(pos.x, pos.y + 0.9, pos.z));

            if (inst.model instanceof AvatarRenderState playerState && playerState.skin != null && playerState.skin.body() != null) {
                Identifier skinTex = playerState.skin.body().texturePath();
                boolean slim = playerState.skin.model() == PlayerModelType.SLIM;
                Vec3 offset = pos.subtract(camera.pos);

                matrices.pushPose();
                matrices.translate(offset.x, offset.y, offset.z);
                matrices.rotate(Axis.YP.rotationDegrees(-bodyYaw));
                queue.submitCustomGeometry(matrices, RenderTypes.entityTranslucent(skinTex),
                        (entry, vc) -> renderArticulatedPlayer(entry, vc, playerState, pose, slim, light));
                matrices.popPose();
            } else {
                EntityRenderState state = inst.model;
                if (state instanceof LivingEntityRenderState living) {
                    living.bodyRot = bodyYaw;
                    living.yRot = 0.0f;
                    living.xRot = 0.0f;
                    living.walkAnimationSpeed = 0.0f;
                    living.walkAnimationPos = 0.0f;
                }
                state.lightCoords = light;
                pendingPoses.put(state, pose);

                Vec3 offset = pos.add(0.0, pose.hipY - 12.0f * PX, 0.0).subtract(camera.pos);
                matrices.pushPose();
                matrices.translate(offset.x, offset.y, offset.z);
                manager.getRenderer(state).submit(state, matrices, queue, camera);
                matrices.popPose();
            }
        }
    }

    private static PoseSnapshot computePose(float amp, float phase, float turnU, float lookU, float t) {
        float s = Mth.sin(phase);
        float c = Mth.cos(phase);
        float turnStep = Mth.sin(turnU * Mth.PI);

        float rThigh = (-0.50f * c * amp) - turnStep * 0.22f * (1.0f - lookU);
        float lThigh = (0.50f * c * amp) + turnStep * 0.16f * (1.0f - lookU);

        float rKneeSwing = Math.max(0.0f, -s) * 0.88f;
        float lKneeSwing = Math.max(0.0f, s) * 0.88f;
        float loadFlex = Math.max(0.0f, Mth.sin(phase * 2.0f)) * 0.16f;
        float rKnee = (0.05f + rKneeSwing + loadFlex) * amp + turnStep * 0.34f * (1.0f - lookU) + 0.10f * lookU;
        float lKnee = (0.05f + lKneeSwing + loadFlex) * amp + turnStep * 0.20f * (1.0f - lookU) + 0.06f * lookU;

        float hipY = 12.0f * PX - 0.048f * (c * c) * amp + Math.abs(s) * 0.022f * amp + turnStep * 0.022f * (1.0f - lookU);
        float hipX = s * 0.024f * amp;
        float hipRoll = s * 0.042f * amp;

        float chestYaw = -c * 0.10f * amp;
        float chestRoll = -s * 0.035f * amp;
        float chestPitch = 0.085f * amp - 0.14f * lookU;

        float idleSway = Mth.sin(t * 2.1f) * 0.025f;
        float rShoulderPitch = (0.36f * c - 0.03f) * amp - 0.30f * lookU + idleSway;
        float lShoulderPitch = (-0.36f * c - 0.03f) * amp - 0.25f * lookU - idleSway;
        float rShoulderYaw = chestYaw * 0.35f;
        float lShoulderYaw = chestYaw * 0.35f;
        float rShoulderRoll = -0.06f - 0.02f * s * amp - 0.22f * lookU;
        float lShoulderRoll = 0.06f + 0.02f * s * amp + 0.20f * lookU;

        float rElbow = -0.08f - (0.14f + 0.28f * Math.max(0.0f, -c)) * amp - 0.52f * lookU;
        float lElbow = -0.08f - (0.14f + 0.28f * Math.max(0.0f, c)) * amp - 0.46f * lookU;

        float headYaw = -chestYaw * 0.55f + Mth.sin(t * 2.3f) * 0.07f * amp + Mth.sin(t * 6.5f) * 0.03f * lookU;
        float headPitch = (0.04f - Math.abs(c) * 0.03f * amp) * (1.0f - lookU) - 0.96f * lookU;
        float headRoll = -chestRoll * 0.4f;

        return new PoseSnapshot(
                hipX, hipY, hipRoll,
                rThigh, rKnee, lThigh, lKnee,
                chestYaw, chestPitch, chestRoll,
                rShoulderPitch, rShoulderYaw, rShoulderRoll, rElbow,
                lShoulderPitch, lShoulderYaw, lShoulderRoll, lElbow,
                headYaw, headPitch, headRoll
        );
    }

    private static void renderArticulatedPlayer(PoseStack.Pose baseEntry, VertexConsumer vc, AvatarRenderState st,
                                                PoseSnapshot p, boolean slim, int light) {
        PoseStack m = new PoseStack();
        m.last().pose().set(baseEntry.pose());
        m.last().normal().set(baseEntry.normal());

        m.translate(p.hipX, p.hipY, 0.0f);
        m.rotate(Axis.ZP.rotation(p.hipRoll));

        m.pushPose();
        m.translate(-2.0f * PX, 0.0f, 0.0f);
        m.rotate(Axis.ZP.rotation(-0.022f));
        m.rotate(Axis.XP.rotation(p.rThigh));
        emitSkinPart(m.last(), vc, light, -2.0f, -6.0f, -2.0f, 4.0f, 6.0f, 4.0f, 0, 16, 4, 6, 4, false);
        if (st.showRightPants) {
            emitSkinPart(m.last(), vc, light, -2.0f, -6.0f, -2.0f, 4.0f, 6.0f, 4.0f, 0, 32, 4, 6, 4, true);
        }
        m.translate(0.0f, -6.0f * PX, 0.0f);
        m.rotate(Axis.XP.rotation(p.rKnee));
        emitSkinPart(m.last(), vc, light, -2.0f, -6.0f, -2.0f, 4.0f, 6.0f, 4.0f, 0, 22, 4, 6, 4, false);
        if (st.showRightPants) {
            emitSkinPart(m.last(), vc, light, -2.0f, -6.0f, -2.0f, 4.0f, 6.0f, 4.0f, 0, 38, 4, 6, 4, true);
        }
        m.popPose();

        m.pushPose();
        m.translate(2.0f * PX, 0.0f, 0.0f);
        m.rotate(Axis.ZP.rotation(0.022f));
        m.rotate(Axis.XP.rotation(p.lThigh));
        emitSkinPart(m.last(), vc, light, -2.0f, -6.0f, -2.0f, 4.0f, 6.0f, 4.0f, 16, 48, 4, 6, 4, false);
        if (st.showLeftPants) {
            emitSkinPart(m.last(), vc, light, -2.0f, -6.0f, -2.0f, 4.0f, 6.0f, 4.0f, 0, 48, 4, 6, 4, true);
        }
        m.translate(0.0f, -6.0f * PX, 0.0f);
        m.rotate(Axis.XP.rotation(p.lKnee));
        emitSkinPart(m.last(), vc, light, -2.0f, -6.0f, -2.0f, 4.0f, 6.0f, 4.0f, 16, 54, 4, 6, 4, false);
        if (st.showLeftPants) {
            emitSkinPart(m.last(), vc, light, -2.0f, -6.0f, -2.0f, 4.0f, 6.0f, 4.0f, 0, 54, 4, 6, 4, true);
        }
        m.popPose();

        m.pushPose();
        m.rotate(Axis.YP.rotation(p.chestYaw));
        m.rotate(Axis.XP.rotation(p.chestPitch));
        m.rotate(Axis.ZP.rotation(p.chestRoll));
        emitSkinPart(m.last(), vc, light, -4.0f, 0.0f, -2.0f, 8.0f, 12.0f, 4.0f, 16, 16, 8, 12, 4, false);
        if (st.showJacket) {
            emitSkinPart(m.last(), vc, light, -4.0f, 0.0f, -2.0f, 8.0f, 12.0f, 4.0f, 16, 32, 8, 12, 4, true);
        }

        m.pushPose();
        m.translate(0.0f, 12.0f * PX, 0.0f);
        m.rotate(Axis.YP.rotation(p.headYaw));
        m.rotate(Axis.XP.rotation(p.headPitch));
        m.rotate(Axis.ZP.rotation(p.headRoll));
        emitSkinPart(m.last(), vc, light, -4.0f, 0.0f, -4.0f, 8.0f, 8.0f, 8.0f, 0, 0, 8, 8, 8, false);
        if (st.showHat) {
            emitSkinPart(m.last(), vc, light, -4.0f, 0.0f, -4.0f, 8.0f, 8.0f, 8.0f, 32, 0, 8, 8, 8, true);
        }
        m.popPose();

        int armW = slim ? 3 : 4;
        float armPivotX = 4.0f + armW * 0.5f;

        m.pushPose();
        m.translate(-armPivotX * PX, 11.0f * PX, 0.0f);
        m.rotate(Axis.ZP.rotation(p.rShoulderRoll));
        m.rotate(Axis.YP.rotation(p.rShoulderYaw));
        m.rotate(Axis.XP.rotation(p.rShoulderPitch));
        emitSkinPart(m.last(), vc, light, -armW * 0.5f, -5.0f, -2.0f, armW, 6.0f, 4.0f, 40, 16, armW, 6, 4, false);
        if (st.showRightSleeve) {
            emitSkinPart(m.last(), vc, light, -armW * 0.5f, -5.0f, -2.0f, armW, 6.0f, 4.0f, 40, 32, armW, 6, 4, true);
        }
        m.translate(0.0f, -5.0f * PX, 0.0f);
        m.rotate(Axis.XP.rotation(p.rElbow));
        emitSkinPart(m.last(), vc, light, -armW * 0.5f, -6.0f, -2.0f, armW, 6.0f, 4.0f, 40, 22, armW, 6, 4, false);
        if (st.showRightSleeve) {
            emitSkinPart(m.last(), vc, light, -armW * 0.5f, -6.0f, -2.0f, armW, 6.0f, 4.0f, 40, 38, armW, 6, 4, true);
        }
        m.popPose();

        m.pushPose();
        m.translate(armPivotX * PX, 11.0f * PX, 0.0f);
        m.rotate(Axis.ZP.rotation(p.lShoulderRoll));
        m.rotate(Axis.YP.rotation(p.lShoulderYaw));
        m.rotate(Axis.XP.rotation(p.lShoulderPitch));
        emitSkinPart(m.last(), vc, light, -armW * 0.5f, -5.0f, -2.0f, armW, 6.0f, 4.0f, 32, 48, armW, 6, 4, false);
        if (st.showLeftSleeve) {
            emitSkinPart(m.last(), vc, light, -armW * 0.5f, -5.0f, -2.0f, armW, 6.0f, 4.0f, 48, 48, armW, 6, 4, true);
        }
        m.translate(0.0f, -5.0f * PX, 0.0f);
        m.rotate(Axis.XP.rotation(p.lElbow));
        emitSkinPart(m.last(), vc, light, -armW * 0.5f, -6.0f, -2.0f, armW, 6.0f, 4.0f, 32, 54, armW, 6, 4, false);
        if (st.showLeftSleeve) {
            emitSkinPart(m.last(), vc, light, -armW * 0.5f, -6.0f, -2.0f, armW, 6.0f, 4.0f, 48, 54, armW, 6, 4, true);
        }
        m.popPose();

        m.popPose();
    }

    private static void emitSkinPart(PoseStack.Pose entry, VertexConsumer vc, int light,
                                     float x0Px, float y0Px, float z0Px, float wPx, float hPx, float dPx,
                                     int texU, int texV, int tw, int th, int td, boolean overlay) {
        float inf = overlay ? 0.25f * PX : 0.0f;
        float x1 = x0Px * PX - inf;
        float y1 = y0Px * PX - inf;
        float z1 = z0Px * PX - inf;
        float x2 = (x0Px + wPx) * PX + inf;
        float y2 = (y0Px + hPx) * PX + inf;
        float z2 = (z0Px + dPx) * PX + inf;

        float inv = 1.0f / 64.0f;
        float uF0 = (texU + td) * inv;
        float uF1 = (texU + td + tw) * inv;
        float vF0 = (texV + td) * inv;
        float vF1 = (texV + td + th) * inv;

        float uB0 = (texU + td + tw + td) * inv;
        float uB1 = (texU + td + tw + td + tw) * inv;

        float uR0 = texU * inv;
        float uR1 = (texU + td) * inv;

        float uL0 = (texU + td + tw) * inv;
        float uL1 = (texU + td + tw + td) * inv;

        float uT0 = (texU + td) * inv;
        float uT1 = (texU + td + tw) * inv;
        float vT0 = texV * inv;
        float vT1 = (texV + td) * inv;

        float uBot0 = (texU + td + tw) * inv;
        float uBot1 = (texU + td + tw + tw) * inv;

        emitTexturedQuad(entry, vc, light, x1, y2, z2, uF0, vF0, x1, y1, z2, uF0, vF1, x2, y1, z2, uF1, vF1, x2, y2, z2, uF1, vF0, 0, 0, 1);
        emitTexturedQuad(entry, vc, light, x2, y2, z1, uB0, vF0, x2, y1, z1, uB0, vF1, x1, y1, z1, uB1, vF1, x1, y2, z1, uB1, vF0, 0, 0, -1);
        emitTexturedQuad(entry, vc, light, x1, y2, z1, uR0, vF0, x1, y1, z1, uR0, vF1, x1, y1, z2, uR1, vF1, x1, y2, z2, uR1, vF0, -1, 0, 0);
        emitTexturedQuad(entry, vc, light, x2, y2, z2, uL0, vF0, x2, y1, z2, uL0, vF1, x2, y1, z1, uL1, vF1, x2, y2, z1, uL1, vF0, 1, 0, 0);
        emitTexturedQuad(entry, vc, light, x1, y2, z1, uT0, vT0, x1, y2, z2, uT0, vT1, x2, y2, z2, uT1, vT1, x2, y2, z1, uT1, vT0, 0, 1, 0);
        emitTexturedQuad(entry, vc, light, x1, y1, z2, uBot0, vT0, x1, y1, z1, uBot0, vT1, x2, y1, z1, uBot1, vT1, x2, y1, z2, uBot1, vT0, 0, -1, 0);
    }

    private static void emitTexturedQuad(PoseStack.Pose entry, VertexConsumer vc, int light,
                                         float x0, float y0, float z0, float u0, float v0,
                                         float x1, float y1, float z1, float u1, float v1,
                                         float x2, float y2, float z2, float u2, float v2,
                                         float x3, float y3, float z3, float u3, float v3,
                                         float nx, float ny, float nz) {
        vc.addVertex(entry, x0, y0, z0).setColor(255, 255, 255, 255).setUv(u0, v0).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(entry, nx, ny, nz);
        vc.addVertex(entry, x1, y1, z1).setColor(255, 255, 255, 255).setUv(u1, v1).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(entry, nx, ny, nz);
        vc.addVertex(entry, x2, y2, z2).setColor(255, 255, 255, 255).setUv(u2, v2).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(entry, nx, ny, nz);
        vc.addVertex(entry, x3, y3, z3).setColor(255, 255, 255, 255).setUv(u3, v3).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(entry, nx, ny, nz);
    }

    public void renderWorld3D(Minecraft mc, PoseStack matrices, Camera camera, WorldMeshBuffer immediate, Vec3 camPos) {
        if (mc == null || mc.level == null || instances.isEmpty()) return;
        long now = System.nanoTime();
        instances.removeIf(inst -> inst.world != mc.level || now - inst.startedNanos >= TOTAL_NANOS);
        if (instances.isEmpty()) return;

        Vector3f lightDir = new Vector3f(0.32f, 0.90f, 0.28f).normalize();
        boolean drawAnyFire = false;

        for (ShahedInstance inst : instances) {
            float t = (now - inst.startedNanos) / 1_000_000_000.0f;
            float dt = inst.lastUpdateSec == 0.0f ? 0.016f : Mth.clamp(t - inst.lastUpdateSec, 0.001f, 0.05f);
            inst.lastUpdateSec = t;

            if (inst.sound && !inst.buzzPlayed && t >= 1.25f) {
                inst.buzzPlayed = true;
                mc.level.playLocalSound(inst.skyStart.x, inst.skyStart.y - 4.0, inst.skyStart.z,
                        SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.PLAYERS,
                        0.75f, 0.55f, false);
            }

            if (t >= DRONE_START_SEC && t < IMPACT_SEC) {
                float diveU = (t - DRONE_START_SEC) / (IMPACT_SEC - DRONE_START_SEC);
                float posU = 0.14f * diveU + 0.86f * (float) Math.pow(diveU, 2.35);
                Vec3 dronePos = evalDivePos(inst.skyStart, inst.impactPos, posU);
                Vec3 aheadPos = evalDivePos(inst.skyStart, inst.impactPos, Math.min(1.0f, posU + 0.025f));
                Vec3 dirVec = aheadPos.subtract(dronePos);
                if (dirVec.lengthSqr() < 1e-6) {
                    dirVec = inst.impactPos.subtract(inst.skyStart);
                }
                dirVec = dirVec.normalize();

                if (t - inst.lastTrailSec >= 0.035f) {
                    inst.lastTrailSec = t;
                    Vec3 tailPos = dronePos.subtract(dirVec.scale(0.95));
                    inst.smokePuffs.add(new SmokePuff(
                            tailPos.x + (random.nextDouble() - 0.5) * 0.12,
                            tailPos.y + (random.nextDouble() - 0.5) * 0.12,
                            tailPos.z + (random.nextDouble() - 0.5) * 0.12,
                            (random.nextDouble() - 0.5) * 0.35,
                            0.25 + random.nextDouble() * 0.25,
                            (random.nextDouble() - 0.5) * 0.35,
                            0.22f + random.nextFloat() * 0.12f,
                            0.55f,
                            random.nextFloat()
                    ));
                }

                VertexConsumer quadBuf = immediate.getBuffer(RenderTypes.debugQuads());
                renderShahedModel(quadBuf, dronePos, dirVec, camPos, t, lightDir);
            }

            if (t >= IMPACT_SEC && !inst.exploded) {
                triggerImpact(mc, inst);
            }

            if (inst.exploded) {
                VertexConsumer quadBuf = immediate.getBuffer(RenderTypes.debugQuads());
                updateAndRenderSoilClods(mc.level, inst, quadBuf, camPos, dt, lightDir);
                updateAndRenderEmbers(inst, quadBuf, camPos, dt);
            }

            updateParticles(inst, dt);
            if (inst.exploded || !inst.smokePuffs.isEmpty() || !inst.flameTongues.isEmpty()) {
                drawAnyFire = true;
            }
        }

        immediate.endBatch();

        if (drawAnyFire) {
            renderShaderEffects(camera, camPos, now);
        }
    }

    private void triggerImpact(Minecraft mc, ShahedInstance inst) {
        inst.exploded = true;
        Vec3 p = inst.impactPos;
        Vec3 ground = inst.walkEndPos;

        if (inst.sound && mc.level != null) {
            mc.level.playLocalSound(p.x, p.y, p.z, SoundEvents.GENERIC_EXPLODE.value(),
                    SoundSource.PLAYERS, 1.15f, 0.78f, false);
            mc.level.playLocalSound(ground.x, ground.y, ground.z, SoundEvents.ROOTED_DIRT_BREAK,
                    SoundSource.PLAYERS, 1.35f, 0.65f, false);
        }

        for (int i = 0; i < 55; i++) {
            double ang = random.nextDouble() * Math.PI * 2.0;
            double radSpeed = 0.22 + random.nextDouble() * 1.15;
            double vy = 8.4 + random.nextDouble() * 6.8;
            float sz = 0.022f + random.nextFloat() * 0.022f;
            float life = 1.45f + random.nextFloat() * 0.65f;
            int col = SOIL_PALETTE[random.nextInt(SOIL_PALETTE.length)];
            inst.soilClods.add(new SoilClod(
                    ground.x + (random.nextDouble() - 0.5) * 0.40,
                    ground.y + 0.08 + random.nextDouble() * 0.28,
                    ground.z + (random.nextDouble() - 0.5) * 0.40,
                    Math.cos(ang) * radSpeed, vy, Math.sin(ang) * radSpeed,
                    sz * (0.85f + random.nextFloat() * 0.45f),
                    sz * (0.70f + random.nextFloat() * 0.40f),
                    sz * (0.85f + random.nextFloat() * 0.45f),
                    life, col,
                    (random.nextFloat() - 0.5f) * 520.0f,
                    (random.nextFloat() - 0.5f) * 520.0f,
                    (random.nextFloat() - 0.5f) * 520.0f
            ));
        }

        for (int i = 0; i < 130; i++) {
            double ang = random.nextDouble() * Math.PI * 2.0;
            double radSpeed = 0.75 + random.nextDouble() * 3.45;
            double vy = 3.8 + random.nextDouble() * 7.2;
            float sz = 0.011f + random.nextFloat() * 0.016f;
            float life = 1.15f + random.nextFloat() * 0.80f;
            int col = SOIL_PALETTE[random.nextInt(SOIL_PALETTE.length)];
            inst.soilClods.add(new SoilClod(
                    ground.x + (random.nextDouble() - 0.5) * 0.55,
                    ground.y + 0.05 + random.nextDouble() * 0.25,
                    ground.z + (random.nextDouble() - 0.5) * 0.55,
                    Math.cos(ang) * radSpeed, vy, Math.sin(ang) * radSpeed,
                    sz * (0.8f + random.nextFloat() * 0.5f),
                    sz * (0.65f + random.nextFloat() * 0.45f),
                    sz * (0.8f + random.nextFloat() * 0.5f),
                    life, col,
                    (random.nextFloat() - 0.5f) * 650.0f,
                    (random.nextFloat() - 0.5f) * 650.0f,
                    (random.nextFloat() - 0.5f) * 650.0f
            ));
        }

        inst.flameTongues.add(new FlameWisp(
                ground.x, ground.y + 0.65, ground.z,
                0.0, 1.35, 0.0, 1.48f, 0.38f, 0, true
        ));
        inst.flameTongues.add(new FlameWisp(
                ground.x, ground.y + 1.05, ground.z,
                0.0, 1.95, 0.0, 1.05f, 0.44f, 1, true
        ));

        for (int i = 0; i < 12; i++) {
            double ang = (i / 12.0) * Math.PI * 2.0 + random.nextDouble() * 0.4;
            double rad = 0.14 + random.nextDouble() * 0.38;
            inst.flameTongues.add(new FlameWisp(
                    ground.x + Math.cos(ang) * rad,
                    ground.y + 0.28 + random.nextDouble() * 0.55,
                    ground.z + Math.sin(ang) * rad,
                    Math.cos(ang) * 0.55,
                    1.6 + random.nextDouble() * 2.1,
                    Math.sin(ang) * 0.55,
                    0.50f + random.nextFloat() * 0.28f,
                    0.46f + random.nextFloat() * 0.32f,
                    i + 2, false
            ));
        }

        for (int i = 0; i < 24; i++) {
            double ang = random.nextDouble() * Math.PI * 2.0;
            double rad = 0.15 + random.nextDouble() * 1.15;
            inst.smokePuffs.add(new SmokePuff(
                    ground.x + Math.cos(ang) * 0.42,
                    ground.y + 0.35 + random.nextDouble() * 0.85,
                    ground.z + Math.sin(ang) * 0.42,
                    Math.cos(ang) * rad * 0.72,
                    2.35 + random.nextDouble() * 3.1,
                    Math.sin(ang) * rad * 0.72,
                    0.68f + random.nextFloat() * 0.58f,
                    1.30f + random.nextFloat() * 0.70f,
                    random.nextFloat()
            ));
        }

        for (int i = 0; i < 34; i++) {
            double ang = random.nextDouble() * Math.PI * 2.0;
            double hSpeed = 0.75 + random.nextDouble() * 2.9;
            double vy = 4.2 + random.nextDouble() * 5.8;
            inst.embers.add(new EmberSpark(
                    ground.x + (random.nextDouble() - 0.5) * 0.35,
                    ground.y + 0.28 + random.nextDouble() * 0.55,
                    ground.z + (random.nextDouble() - 0.5) * 0.35,
                    Math.cos(ang) * hSpeed, vy, Math.sin(ang) * hSpeed,
                    0.022f + random.nextFloat() * 0.018f,
                    0.65f + random.nextFloat() * 0.50f,
                    inst.fireColor
            ));
        }
    }

    private void updateParticles(ShahedInstance inst, float dt) {
        Iterator<FlameWisp> fit = inst.flameTongues.iterator();
        while (fit.hasNext()) {
            FlameWisp f = fit.next();
            f.age += dt;
            if (f.age >= f.life) {
                fit.remove();
                continue;
            }
            f.x += f.vx * dt;
            f.y += f.vy * dt;
            f.z += f.vz * dt;
            f.vx *= (float) Math.exp(-2.2f * dt);
            f.vz *= (float) Math.exp(-2.2f * dt);
        }

        Iterator<SmokePuff> sit = inst.smokePuffs.iterator();
        while (sit.hasNext()) {
            SmokePuff s = sit.next();
            s.age += dt;
            if (s.age >= s.life) {
                sit.remove();
                continue;
            }
            s.x += s.vx * dt;
            s.y += s.vy * dt;
            s.z += s.vz * dt;
            float drag = (float) Math.exp(-1.55f * dt);
            s.vx *= drag;
            s.vy *= drag;
            s.vz *= drag;
        }
    }

    private void renderShaderEffects(Camera camera, Vec3 camPos, long now) {
        Vector3f right = new Vector3f(1, 0, 0).rotate(camera.rotation());
        Vector3f up = new Vector3f(0, 1, 0).rotate(camera.rotation());

        try {
            BufferBuilder buf = new BufferBuilder(this.fireAlloc, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);

            for (ShahedInstance inst : instances) {
                float t = (now - inst.startedNanos) / 1_000_000_000.0f;
                int fr = (inst.fireColor >> 16) & 0xFF;
                int fg = (inst.fireColor >> 8) & 0xFF;
                int fb = inst.fireColor & 0xFF;

                if (inst.exploded) {
                    float expT = t - IMPACT_SEC;
                    float scorchFade = smooth(expT / 0.12f) * (1.0f - smooth((expT - 1.25f) / 0.60f));
                    if (scorchFade > 0.01f) {
                        float sr = Mth.lerp(Math.min(1.0f, expT / 0.16f), 0.7f, 1.55f);
                        float gx = (float) (inst.walkEndPos.x - camPos.x);
                        float gy = (float) (inst.walkEndPos.y + 0.025 - camPos.y);
                        float gz = (float) (inst.walkEndPos.z - camPos.z);
                        int a = Math.round(205.0f * scorchFade);
                        buf.addVertex(gx - sr, gy, gz - sr).setUv(7.0f, -1.0f).setColor(255, 255, 255, a);
                        buf.addVertex(gx + sr, gy, gz - sr).setUv(9.0f, -1.0f).setColor(255, 255, 255, a);
                        buf.addVertex(gx + sr, gy, gz + sr).setUv(9.0f, 1.0f).setColor(255, 255, 255, a);
                        buf.addVertex(gx - sr, gy, gz + sr).setUv(7.0f, 1.0f).setColor(255, 255, 255, a);
                    }
                }

                for (SmokePuff s : inst.smokePuffs) {
                    float prog = s.age / s.life;
                    float fade = smooth(prog / 0.15f) * (1.0f - smooth((prog - 0.35f) / 0.65f));
                    int a = Math.round(160.0f * fade);
                    if (a <= 2) continue;
                    float sz = s.baseSize * (0.7f + prog * 1.15f);
                    float glowScale = Math.max(0.0f, 1.0f - prog * 2.6f);
                    int sr = Math.round(fr * glowScale);
                    int sg = Math.round(fg * glowScale);
                    int sb = Math.round(fb * glowScale);
                    emitBillboard(buf, s.x - camPos.x, s.y - camPos.y, s.z - camPos.z,
                            right, up, sz, sz, 4.0f, sr, sg, sb, a, s.seed);
                }

                for (FlameWisp f : inst.flameTongues) {
                    float prog = f.age / f.life;
                    float fade = f.isCoreBlast
                            ? (1.0f - prog) * (1.0f - prog)
                            : smooth(prog / 0.16f) * (1.0f - smooth((prog - 0.45f) / 0.55f));
                    int a = Math.round((f.isCoreBlast ? 230.0f : 195.0f) * fade);
                    if (a <= 2) continue;
                    float hw = f.isCoreBlast ? f.size * (0.55f + prog * 0.75f) : f.size * (0.65f + 0.35f * (1.0f - prog));
                    float hh = f.isCoreBlast ? hw : hw * 1.38f;
                    int cell = 12 + f.seedIndex * 3 + Math.round(f.age * 16.0f);
                    emitBillboard(buf, f.x - camPos.x, f.y - camPos.y, f.z - camPos.z,
                            right, up, hw, hh, cell * 4.0f, fr, fg, fb, a, 0.0f);
                }
            }

            MeshData built = buf.build();
            if (built != null) {
                MeshDrawUtil.drawLabeled(Pipelines.SHAHED_FIRE, built, "egg shahed fire");
            }
        } finally {
            this.fireAlloc.discard();
        }
    }

    private static void emitBillboard(BufferBuilder buf, double cx, double cy, double cz,
                                      Vector3f right, Vector3f up, float hw, float hh,
                                      float uOffset, int r, int g, int b, int a, float vSeed) {
        float x = (float) cx;
        float y = (float) cy;
        float z = (float) cz;

        float rx = right.x * hw;
        float ry = right.y * hw;
        float rz = right.z * hw;
        float ux = up.x * hh;
        float uy = up.y * hh;
        float uz = up.z * hh;

        float vBase = vSeed > 0.0f ? vSeed * 0.1f : 0.0f;
        buf.addVertex(x - rx - ux, y - ry - uy, z - rz - uz).setUv(uOffset - 1.0f, -1.0f + vBase).setColor(r, g, b, a);
        buf.addVertex(x + rx - ux, y + ry - uy, z + rz - uz).setUv(uOffset + 1.0f, -1.0f + vBase).setColor(r, g, b, a);
        buf.addVertex(x + rx + ux, y + ry + uy, z + rz + uz).setUv(uOffset + 1.0f, 1.0f + vBase).setColor(r, g, b, a);
        buf.addVertex(x - rx + ux, y - ry + uy, z - rz + uz).setUv(uOffset - 1.0f, 1.0f + vBase).setColor(r, g, b, a);
    }

    private void renderShahedModel(VertexConsumer buf, Vec3 pos, Vec3 forward, Vec3 camPos, float t, Vector3f lightDir) {
        Vector3f fwd = new Vector3f((float) forward.x, (float) forward.y, (float) forward.z).normalize();
        Vector3f worldUp = Math.abs(fwd.y) > 0.96f ? new Vector3f(0, 0, 1) : new Vector3f(0, 1, 0);
        Vector3f right = new Vector3f(fwd).cross(worldUp).normalize();
        Vector3f up = new Vector3f(right).cross(fwd).normalize();

        float cx = (float) (pos.x - camPos.x);
        float cy = (float) (pos.y - camPos.y);
        float cz = (float) (pos.z - camPos.z);

        int noseCol = 0x2C302B;
        int bodyCol = 0x3F443C;
        int wingTopCol = 0x4E544A;
        int wingEdgeCol = 0x262925;
        int wingBotCol = 0x343831;
        int propCol = 0x181A18;

        emitLocalBox(buf, cx, cy, cz, right, up, fwd, 0.0f, 0.0f, 0.04f, 0.11f, 0.10f, 0.62f, bodyCol, 255, lightDir);
        emitLocalBox(buf, cx, cy, cz, right, up, fwd, 0.0f, -0.005f, 0.72f, 0.075f, 0.070f, 0.16f, noseCol, 255, lightDir);
        emitLocalBox(buf, cx, cy, cz, right, up, fwd, 0.0f, -0.01f, 0.90f, 0.042f, 0.040f, 0.09f, noseCol, 255, lightDir);
        emitLocalBox(buf, cx, cy, cz, right, up, fwd, 0.0f, 0.02f, -0.62f, 0.095f, 0.085f, 0.12f, wingEdgeCol, 255, lightDir);

        Vector3f nTip = toWorld(cx, cy, cz, right, up, fwd, 0.0f, 0.025f, 0.60f);
        Vector3f nTipBot = toWorld(cx, cy, cz, right, up, fwd, 0.0f, -0.025f, 0.60f);
        Vector3f rBack = toWorld(cx, cy, cz, right, up, fwd, 0.78f, 0.015f, -0.58f);
        Vector3f rBackBot = toWorld(cx, cy, cz, right, up, fwd, 0.78f, -0.020f, -0.58f);
        Vector3f lBack = toWorld(cx, cy, cz, right, up, fwd, -0.78f, 0.015f, -0.58f);
        Vector3f lBackBot = toWorld(cx, cy, cz, right, up, fwd, -0.78f, -0.020f, -0.58f);
        Vector3f cBack = toWorld(cx, cy, cz, right, up, fwd, 0.0f, 0.025f, -0.52f);
        Vector3f cBackBot = toWorld(cx, cy, cz, right, up, fwd, 0.0f, -0.025f, -0.52f);

        emitShadedQuad(buf, nTip, lBack, cBack, nTip, wingTopCol, 255, lightDir);
        emitShadedQuad(buf, nTip, cBack, rBack, nTip, wingTopCol, 255, lightDir);
        emitShadedQuad(buf, nTipBot, cBackBot, lBackBot, nTipBot, wingBotCol, 255, lightDir);
        emitShadedQuad(buf, nTipBot, rBackBot, cBackBot, nTipBot, wingBotCol, 255, lightDir);
        emitShadedQuad(buf, cBack, lBack, lBackBot, cBackBot, wingEdgeCol, 255, lightDir);
        emitShadedQuad(buf, rBack, cBack, cBackBot, rBackBot, wingEdgeCol, 255, lightDir);
        emitShadedQuad(buf, nTip, nTipBot, lBackBot, lBack, wingEdgeCol, 255, lightDir);
        emitShadedQuad(buf, rBack, rBackBot, nTipBot, nTip, wingEdgeCol, 255, lightDir);

        emitLocalBox(buf, cx, cy, cz, right, up, fwd, 0.76f, 0.055f, -0.46f, 0.018f, 0.11f, 0.14f, wingEdgeCol, 255, lightDir);
        emitLocalBox(buf, cx, cy, cz, right, up, fwd, -0.76f, 0.055f, -0.46f, 0.018f, 0.11f, 0.14f, wingEdgeCol, 255, lightDir);

        float propAng = t * 44.0f;
        float pc = Mth.cos(propAng);
        float ps = Mth.sin(propAng);
        Vector3f pRight = new Vector3f(right).mul(pc).fma(ps, up);
        Vector3f pUp = new Vector3f(up).mul(pc).fma(-ps, right);
        emitLocalBox(buf, cx, cy, cz, pRight, pUp, fwd, 0.0f, 0.0f, -0.76f, 0.22f, 0.022f, 0.012f, propCol, 235, lightDir);
        emitLocalBox(buf, cx, cy, cz, pUp, pRight, fwd, 0.0f, 0.0f, -0.76f, 0.22f, 0.022f, 0.012f, propCol, 235, lightDir);

        emitLocalBox(buf, cx, cy, cz, right, up, fwd, 0.0f, 0.0f, -0.72f, 0.045f, 0.045f, 0.03f, 0xFF7824, 240, lightDir);
    }

    private void updateAndRenderSoilClods(ClientLevel world, ShahedInstance inst, VertexConsumer buf, Vec3 camPos,
                                          float dt, Vector3f lightDir) {
        Iterator<SoilClod> it = inst.soilClods.iterator();
        while (it.hasNext()) {
            SoilClod c = it.next();
            c.age += dt;
            if (c.age >= c.life) {
                it.remove();
                continue;
            }

            if (!c.settled) {
                c.vy -= 16.5f * dt;
                float drag = (float) Math.exp(-0.95f * dt);
                c.vx *= drag;
                c.vy *= drag;
                c.vz *= drag;

                c.pitch += c.rotPitch * dt;
                c.yaw += c.rotYaw * dt;
                c.roll += c.rotRoll * dt;

                double nx = c.x + c.vx * dt;
                double ny = c.y + c.vy * dt;
                double nz = c.z + c.vz * dt;

                BlockPos bp = BlockPos.containing(nx, ny - c.hy * 0.5, nz);
                BlockState state = world.getBlockState(bp);
                if (!state.isAir() && state.isRedstoneConductor(world, bp) && c.vy < 0.0) {
                    ny = bp.getY() + 1.0 + c.hy * 0.45;
                    if (Math.abs(c.vy) < 1.25) {
                        c.vx = 0;
                        c.vy = 0;
                        c.vz = 0;
                        c.settled = true;
                    } else {
                        c.vy = -c.vy * 0.16f;
                        c.vx *= 0.42f;
                        c.vz *= 0.42f;
                        c.rotPitch *= 0.45f;
                        c.rotYaw *= 0.45f;
                        c.rotRoll *= 0.45f;
                    }
                }
                c.x = nx;
                c.y = ny;
                c.z = nz;
            }

            float prog = c.age / c.life;
            float fade = 1.0f - smooth((prog - 0.72f) / 0.28f);
            int a = Math.round(255.0f * fade);
            if (a <= 3) continue;

            Matrix4f mat = new Matrix4f()
                    .rotateY((float) Math.toRadians(c.yaw))
                    .rotateX((float) Math.toRadians(c.pitch))
                    .rotateZ((float) Math.toRadians(c.roll));
            Vector3f ax = mat.transformDirection(new Vector3f(1, 0, 0));
            Vector3f ay = mat.transformDirection(new Vector3f(0, 1, 0));
            Vector3f az = mat.transformDirection(new Vector3f(0, 0, 1));

            emitLocalBox(buf, (float) (c.x - camPos.x), (float) (c.y - camPos.y), (float) (c.z - camPos.z),
                    ax, ay, az, 0.0f, 0.0f, 0.0f, c.hx, c.hy, c.hz, c.color, a, lightDir);
        }
    }

    private void updateAndRenderEmbers(ShahedInstance inst, VertexConsumer buf, Vec3 camPos, float dt) {
        Iterator<EmberSpark> it = inst.embers.iterator();
        while (it.hasNext()) {
            EmberSpark e = it.next();
            e.age += dt;
            if (e.age >= e.life) {
                it.remove();
                continue;
            }
            e.vy -= 6.5f * dt;
            float drag = (float) Math.exp(-2.0f * dt);
            e.vx *= drag;
            e.vy *= drag;
            e.vz *= drag;
            e.x += e.vx * dt;
            e.y += e.vy * dt;
            e.z += e.vz * dt;

            float prog = e.age / e.life;
            float fade = 1.0f - prog * prog;
            int a = Math.round(240.0f * fade);
            if (a <= 4) continue;
            float s = e.size * (1.0f - prog * 0.5f);
            float ex = (float) (e.x - camPos.x);
            float ey = (float) (e.y - camPos.y);
            float ez = (float) (e.z - camPos.z);

            int baseR = (e.color >> 16) & 0xFF;
            int baseG = (e.color >> 8) & 0xFF;
            int baseB = e.color & 0xFF;
            float heat = 1.0f - prog;
            int r = Math.clamp(Math.round(Mth.lerp(heat * 0.55f, baseR, 255.0f)), 0, 255);
            int g = Math.clamp(Math.round(Mth.lerp(heat * 0.55f, baseG * 0.75f, 240.0f)), 0, 255);
            int b = Math.clamp(Math.round(Mth.lerp(heat * 0.55f, baseB * 0.75f, 180.0f)), 0, 255);
            emitSolidCube(buf, ex, ey, ez, s, r, g, b, a);
        }
    }

    private static void emitSolidCube(VertexConsumer buf, float cx, float cy, float cz, float s, int r, int g, int b, int a) {
        buf.addVertex(cx - s, cy + s, cz - s).setColor(r, g, b, a);
        buf.addVertex(cx - s, cy + s, cz + s).setColor(r, g, b, a);
        buf.addVertex(cx + s, cy + s, cz + s).setColor(r, g, b, a);
        buf.addVertex(cx + s, cy + s, cz - s).setColor(r, g, b, a);

        buf.addVertex(cx - s, cy - s, cz - s).setColor(r, g, b, a);
        buf.addVertex(cx + s, cy - s, cz - s).setColor(r, g, b, a);
        buf.addVertex(cx + s, cy - s, cz + s).setColor(r, g, b, a);
        buf.addVertex(cx - s, cy - s, cz + s).setColor(r, g, b, a);

        buf.addVertex(cx - s, cy - s, cz + s).setColor(r, g, b, a);
        buf.addVertex(cx + s, cy - s, cz + s).setColor(r, g, b, a);
        buf.addVertex(cx + s, cy + s, cz + s).setColor(r, g, b, a);
        buf.addVertex(cx - s, cy + s, cz + s).setColor(r, g, b, a);

        buf.addVertex(cx + s, cy - s, cz - s).setColor(r, g, b, a);
        buf.addVertex(cx - s, cy - s, cz - s).setColor(r, g, b, a);
        buf.addVertex(cx - s, cy + s, cz - s).setColor(r, g, b, a);
        buf.addVertex(cx + s, cy + s, cz - s).setColor(r, g, b, a);

        buf.addVertex(cx + s, cy - s, cz + s).setColor(r, g, b, a);
        buf.addVertex(cx + s, cy - s, cz - s).setColor(r, g, b, a);
        buf.addVertex(cx + s, cy + s, cz - s).setColor(r, g, b, a);
        buf.addVertex(cx + s, cy + s, cz + s).setColor(r, g, b, a);

        buf.addVertex(cx - s, cy - s, cz - s).setColor(r, g, b, a);
        buf.addVertex(cx - s, cy - s, cz + s).setColor(r, g, b, a);
        buf.addVertex(cx - s, cy + s, cz + s).setColor(r, g, b, a);
        buf.addVertex(cx - s, cy + s, cz - s).setColor(r, g, b, a);
    }

    private static void emitLocalBox(VertexConsumer buf, float cx, float cy, float cz,
                                     Vector3f ax, Vector3f ay, Vector3f az,
                                     float ox, float oy, float oz,
                                     float hx, float hy, float hz,
                                     int rgb, int a, Vector3f lightDir) {
        Vector3f c = toWorld(cx, cy, cz, ax, ay, az, ox, oy, oz);
        Vector3f vx = new Vector3f(ax).mul(hx);
        Vector3f vy = new Vector3f(ay).mul(hy);
        Vector3f vz = new Vector3f(az).mul(hz);

        Vector3f p000 = new Vector3f(c).sub(vx).sub(vy).sub(vz);
        Vector3f p100 = new Vector3f(c).add(vx).sub(vy).sub(vz);
        Vector3f p110 = new Vector3f(c).add(vx).add(vy).sub(vz);
        Vector3f p010 = new Vector3f(c).sub(vx).add(vy).sub(vz);
        Vector3f p001 = new Vector3f(c).sub(vx).sub(vy).add(vz);
        Vector3f p101 = new Vector3f(c).add(vx).sub(vy).add(vz);
        Vector3f p111 = new Vector3f(c).add(vx).add(vy).add(vz);
        Vector3f p011 = new Vector3f(c).sub(vx).add(vy).add(vz);

        emitShadedQuad(buf, p010, p011, p111, p110, rgb, a, lightDir);
        emitShadedQuad(buf, p000, p100, p101, p001, rgb, a, lightDir);
        emitShadedQuad(buf, p001, p101, p111, p011, rgb, a, lightDir);
        emitShadedQuad(buf, p100, p000, p010, p110, rgb, a, lightDir);
        emitShadedQuad(buf, p101, p100, p110, p111, rgb, a, lightDir);
        emitShadedQuad(buf, p000, p001, p011, p010, rgb, a, lightDir);
    }

    private static Vector3f toWorld(float cx, float cy, float cz, Vector3f ax, Vector3f ay, Vector3f az, float x, float y, float z) {
        return new Vector3f(cx, cy, cz).fma(x, ax).fma(y, ay).fma(z, az);
    }

    private static void emitShadedQuad(VertexConsumer buf, Vector3f v0, Vector3f v1, Vector3f v2, Vector3f v3,
                                       int rgb, int a, Vector3f lightDir) {
        Vector3f e1 = new Vector3f(v1).sub(v0);
        Vector3f e2 = new Vector3f(v3).sub(v0);
        Vector3f n = e1.cross(e2, new Vector3f());
        float shade = 0.78f;
        if (n.lengthSquared() > 1e-8f) {
            n.normalize();
            shade = 0.62f + 0.38f * Math.max(0.0f, n.dot(lightDir) * 0.5f + 0.5f);
        }
        int r = Math.clamp(Math.round(((rgb >> 16) & 0xFF) * shade), 0, 255);
        int g = Math.clamp(Math.round(((rgb >> 8) & 0xFF) * shade), 0, 255);
        int b = Math.clamp(Math.round((rgb & 0xFF) * shade), 0, 255);
        buf.addVertex(v0.x, v0.y, v0.z).setColor(r, g, b, a);
        buf.addVertex(v1.x, v1.y, v1.z).setColor(r, g, b, a);
        buf.addVertex(v2.x, v2.y, v2.z).setColor(r, g, b, a);
        buf.addVertex(v3.x, v3.y, v3.z).setColor(r, g, b, a);
    }

    private static Vec3 evalDivePos(Vec3 start, Vec3 end, float u) {
        double x = Mth.lerp(u, start.x, end.x);
        double z = Mth.lerp(u, start.z, end.z);
        double linearY = Mth.lerp(u, start.y, end.y);
        double arcY = linearY + Math.sin(u * Math.PI) * 1.45;
        return new Vec3(x, arcY, z);
    }

    private static PathResult buildWalkPath(Minecraft mc, ClientLevel world, Vec3 origin, float initialYaw) {
        float[] candidateYaws = {
                initialYaw,
                initialYaw + 90.0f,
                initialYaw - 90.0f,
                initialYaw + 180.0f
        };
        PathResult best = null;
        for (float yaw : candidateYaws) {
            PathResult res = tracePath(mc, world, origin, yaw);
            if (best == null || res.distance > best.distance) {
                best = res;
            }
            if (res.distance >= 2.75f) {
                return res;
            }
        }
        return best;
    }

    private static PathResult tracePath(Minecraft mc, ClientLevel world, Vec3 origin, float yaw) {
        int steps = 9;
        double rad = Math.toRadians(yaw);
        double fwdX = -Math.sin(rad);
        double fwdZ = Math.cos(rad);
        Vec3[] pts = new Vec3[steps];
        double groundY = findGroundY(mc, world, origin.x, origin.y, origin.z);
        pts[0] = new Vec3(origin.x, groundY, origin.z);

        double maxClearDist = 0.0;
        double stepLen = 3.0 / (steps - 1);
        double prevY = groundY;
        boolean blocked = false;

        for (int i = 1; i < steps; i++) {
            if (!blocked) {
                double dist = i * stepLen;
                double tx = origin.x + fwdX * dist;
                double tz = origin.z + fwdZ * dist;
                double candY = findGroundY(mc, world, tx, prevY, tz);
                if (candY - prevY > 1.25 || isWallBlocked(mc, world, pts[i - 1], tx, prevY, tz)) {
                    blocked = true;
                } else {
                    prevY = candY;
                    maxClearDist = dist;
                    pts[i] = new Vec3(tx, prevY, tz);
                    continue;
                }
            }
            pts[i] = pts[i - 1];
        }
        return new PathResult(yaw, (float) maxClearDist, pts);
    }

    private static boolean isWallBlocked(Minecraft mc, ClientLevel world, Vec3 from, double tx, double py, double tz) {
        Vec3 a = new Vec3(from.x, py + 0.95, from.z);
        Vec3 b = new Vec3(tx, py + 0.95, tz);
        var hit = world.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() == HitResult.Type.BLOCK;
    }

    private static double findGroundY(Minecraft mc, ClientLevel world, double x, double refY, double z) {
        Vec3 top = new Vec3(x, refY + 1.15, z);
        Vec3 bot = new Vec3(x, refY - 2.4, z);
        var hit = world.clip(new ClipContext(top, bot, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() == HitResult.Type.BLOCK) {
            return hit.getLocation().y;
        }
        return refY;
    }

    private static Vec3 samplePath(Vec3[] pts, float u) {
        if (pts.length <= 1) return pts[0];
        float f = Math.clamp(u, 0.0f, 1.0f) * (pts.length - 1);
        int i0 = (int) f;
        int i1 = Math.min(pts.length - 1, i0 + 1);
        float frac = f - i0;
        return pts[i0].lerp(pts[i1], frac);
    }

    private static float easeInOutQuad(float t) {
        t = Math.clamp(t, 0.0f, 1.0f);
        return t < 0.5f ? 2.0f * t * t : 1.0f - (float) Math.pow(-2.0 * t + 2.0, 2) * 0.5f;
    }

    private static float smooth(float v) {
        float t = Math.clamp(v, 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }

    public void clear() {
        instances.clear();
        pendingPoses.clear();
    }

    private record PathResult(float walkYaw, float distance, Vec3[] points) {}

    private record PoseSnapshot(
            float hipX, float hipY, float hipRoll,
            float rThigh, float rKnee, float lThigh, float lKnee,
            float chestYaw, float chestPitch, float chestRoll,
            float rShoulderPitch, float rShoulderYaw, float rShoulderRoll, float rElbow,
            float lShoulderPitch, float lShoulderYaw, float lShoulderRoll, float lElbow,
            float headYaw, float headPitch, float headRoll
    ) {}

    private static final class ShahedInstance {
        final ClientLevel world;
        final long startedNanos;
        final EntityRenderState model;
        final float walkYaw;
        final Vec3[] pathPoints;
        final Vec3 walkEndPos;
        final Vec3 impactPos;
        final Vec3 skyStart;
        final boolean sound;
        final int fireColor;

        boolean buzzPlayed;
        boolean exploded;
        float lastUpdateSec;
        float lastTrailSec;

        final List<SoilClod> soilClods = new ArrayList<>();
        final List<FlameWisp> flameTongues = new ArrayList<>();
        final List<SmokePuff> smokePuffs = new ArrayList<>();
        final List<EmberSpark> embers = new ArrayList<>();

        ShahedInstance(ClientLevel world, long startedNanos, EntityRenderState model, float walkYaw,
                       Vec3[] pathPoints, Vec3 walkEndPos, Vec3 impactPos, Vec3 skyStart, boolean sound, int fireColor) {
            this.world = world;
            this.startedNanos = startedNanos;
            this.model = model;
            this.walkYaw = walkYaw;
            this.pathPoints = pathPoints;
            this.walkEndPos = walkEndPos;
            this.impactPos = impactPos;
            this.skyStart = skyStart;
            this.sound = sound;
            this.fireColor = fireColor;
        }
    }

    private static final class SoilClod {
        double x, y, z;
        double vx, vy, vz;
        final float hx, hy, hz;
        final float life;
        final int color;
        float pitch, yaw, roll;
        float rotPitch, rotYaw, rotRoll;
        float age;
        boolean settled;

        SoilClod(double x, double y, double z, double vx, double vy, double vz,
                 float hx, float hy, float hz, float life, int color,
                 float rotPitch, float rotYaw, float rotRoll) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.hx = hx;
            this.hy = hy;
            this.hz = hz;
            this.life = life;
            this.color = color;
            this.rotPitch = rotPitch;
            this.rotYaw = rotYaw;
            this.rotRoll = rotRoll;
        }
    }

    private static final class FlameWisp {
        double x, y, z;
        double vx, vy, vz;
        final float size;
        final float life;
        final int seedIndex;
        final boolean isCoreBlast;
        float age;

        FlameWisp(double x, double y, double z, double vx, double vy, double vz,
                  float size, float life, int seedIndex, boolean isCoreBlast) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.size = size;
            this.life = life;
            this.seedIndex = seedIndex;
            this.isCoreBlast = isCoreBlast;
        }
    }

    private static final class SmokePuff {
        double x, y, z;
        double vx, vy, vz;
        final float baseSize;
        final float life;
        final float seed;
        float age;

        SmokePuff(double x, double y, double z, double vx, double vy, double vz,
                  float baseSize, float life, float seed) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.baseSize = baseSize;
            this.life = life;
            this.seed = seed;
        }
    }

    private static final class EmberSpark {
        double x, y, z;
        double vx, vy, vz;
        final float size;
        final float life;
        final int color;
        float age;

        EmberSpark(double x, double y, double z, double vx, double vy, double vz, float size, float life, int color) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.size = size;
            this.life = life;
            this.color = color;
        }
    }
}
