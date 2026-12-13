package egg.client.render.world;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.math.Axis;
import egg.client.render.WalkAnimationHelper;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.Pipelines;
import org.joml.Quaternionf;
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
import egg.client.render.WorldMeshBuffer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class CrystalImpaleKillRenderer {
    private static final float GRAVITY = 17.5f;
    private static final float FLOOR_CLEARANCE = 0.24f;
    private static final float GROUND_PAUSE_SEC = 0.22f;
    private static final float MAX_FALL_SEC = 2.20f;
    private static final float IMPALE_RISE_SEC = 0.23f;
    private static final float IMPALE_HIT_SEC = 0.16f;
    private static final float IMPALE_TOTAL_SEC = 1.46f;
    private static final int MAX_EFFECTS = 6;
    private static final int MAX_SHARDS = 260;

    private final List<ImpaleEffect> effects = new ArrayList<>();
    private final List<ImpaleShard> shards = new ArrayList<>();
    private final Map<EntityRenderState, PoseSnapshot> pendingPoses = new IdentityHashMap<>();
    private final Random random = new Random();
    private final Vector3f lightDir = new Vector3f(0.32f, 0.92f, 0.24f).normalize();

    private ByteBufferBuilder meshAllocator;
    private ClientLevel lastWorld;
    private long lastFrameNanos;
    private long lastPhysicsNanos;

    public boolean isRendering(EntityRenderState state) {
        return state != null && pendingPoses.containsKey(state);
    }

    public boolean spawn(Minecraft client, Entity entity, Vec3 position, double height, double width,
                         EntityRenderState model, boolean playSound, int crystalColor) {
        if (client == null || client.level == null || client.player == null || position == null) return false;
        ClientLevel world = client.level;
        if (lastWorld != world) {
            clear();
            lastWorld = world;
        }

        double floorY = snapFloorY(client, world, position.x, position.y, position.z);
        float h = (float) Mth.clamp(height, 0.9, 2.6);
        float w = (float) Mth.clamp(width, 0.45, 1.4);
        float yawDeg = 0.0f;
        if (model instanceof LivingEntityRenderState living) {
            yawDeg = living.bodyRot;
            // Neutralize LivingEntityRenderer's internal (180 - bodyYaw) so X-pitch lays body flat cleanly without side roll
            living.bodyRot = 180.0f;
            living.yRot = Mth.clamp(living.yRot, -20.0f, 20.0f);
        } else if (entity != null) {
            yawDeg = entity.getYRot();
        }
        if (model instanceof HumanoidRenderState biped) {
            biped.swingAnimation = 0.0f;
        }

        Vec3 away = position.subtract(client.player.position());
        Vec3 horizAway = new Vec3(away.x, 0.0, away.z);
        if (horizAway.lengthSqr() < 1.0e-4) {
            float rad = yawDeg * Mth.DEG_TO_RAD;
            horizAway = new Vec3(-Mth.sin(rad), 0.0, Mth.cos(rad));
        } else {
            horizAway = horizAway.normalize();
        }

        float vx;
        float vy;
        float vz;
        Vec3 entityVel = entity != null ? entity.getDeltaMovement().scale(20.0) : Vec3.ZERO;
        double horizSpeed = Math.hypot(entityVel.x, entityVel.z);
        if (horizSpeed > 0.75) {
            double clamped = Math.min(horizSpeed, 5.6);
            double scale = clamped / horizSpeed;
            vx = (float) (entityVel.x * scale);
            vz = (float) (entityVel.z * scale);
        } else {
            float push = 2.25f + random.nextFloat() * 0.75f;
            vx = (float) (horizAway.x * push);
            vz = (float) (horizAway.z * push);
        }
        vy = entity != null && entityVel.y > 0.65
                ? Mth.clamp((float) entityVel.y, 0.85f, 4.8f)
                : (1.25f + random.nextFloat() * 0.45f);

        float[] mainJitter = {1.0f, 0.96f, 1.04f, 0.98f, 1.02f, 0.97f};
        CrystalSpire mainSpire = new CrystalSpire(
                0.0f, 0.0f, 0.0f, 0.0f,
                2.85f + h * 0.15f,
                0.23f * Mth.clamp(w / 0.6f, 0.9f, 1.3f),
                0.0f,
                random.nextFloat() * Mth.TWO_PI,
                mainJitter
        );

        List<CrystalSpire> subSpires = new ArrayList<>(8);
        float baseAng = random.nextFloat() * Mth.TWO_PI;
        for (int i = 0; i < 8; i++) {
            float ang = baseAng + i * (Mth.TWO_PI / 8.0f);
            boolean tall=(i&1)==0;
            float dist = tall?.29f:.49f;
            float[] jitter = new float[6];
            for (int j = 0; j < 6; j++) jitter[j] = 0.90f + random.nextFloat() * 0.18f;
            subSpires.add(new CrystalSpire(
                    Mth.cos(ang) * dist,
                    Mth.sin(ang) * dist,
                    ang,
                    tall?.34f:.76f,
                    (tall?1.34f:.70f)+random.nextFloat()*.22f,
                    tall?.143f:.10f,
                    .075f+i*.042f,
                    random.nextFloat() * Mth.TWO_PI,
                    jitter
            ));
        }

        if (effects.size() >= MAX_EFFECTS) {
            effects.removeFirst();
        }
        double startY = Math.max(position.y + 0.05, floorY + FLOOR_CLEARANCE);
        float targetRoll = (random.nextBoolean() ? 1.0f : -1.0f) * (7.0f + random.nextFloat() * 13.0f);
        float yawVel = (random.nextFloat() - 0.5f) * 65.0f;
        float mirrorPose = random.nextBoolean() ? 1.0f : -1.0f;

        effects.add(new ImpaleEffect(
                world,
                new Vec3(position.x, floorY, position.z),
                position.x, startY, position.z,
                vx, vy, vz,
                h, yawDeg, yawVel, targetRoll, mirrorPose,
                model, playSound, crystalColor,
                mainSpire, subSpires
        ));

        if (playSound) {
            world.playLocalSound(position.x, position.y + 0.4, position.z,
                    SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.72f, 0.95f, false);
        }
        return true;
    }

    private void stepEffects(Minecraft client, boolean playSoundOverride) {
        if (client == null || client.level == null) return;
        long now = System.nanoTime();
        float dt = lastPhysicsNanos == 0L ? 0.016f : Math.min((now - lastPhysicsNanos) / 1_000_000_000.0f, 0.05f);
        lastPhysicsNanos = now;

        Iterator<ImpaleEffect> it = effects.iterator();
        while (it.hasNext()) {
            ImpaleEffect effect = it.next();
            if (effect.world != client.level) {
                it.remove();
                continue;
            }
            boolean soundOn = effect.playSound && playSoundOverride;
            effect.phaseAge += dt;
            effect.impactJolt = Math.max(0.0f, effect.impactJolt - dt * 4.5f);

            if (effect.phase == Phase.FALLING) {
                effect.vx *= (float) Math.pow(0.92, dt * 20.0);
                effect.vz *= (float) Math.pow(0.92, dt * 20.0);
                effect.vy -= GRAVITY * dt;

                effect.rx += effect.vx * dt;
                effect.ry += effect.vy * dt;
                effect.rz += effect.vz * dt;

                effect.yawDeg += effect.yawVel * dt;
                effect.yawVel *= (float) Math.pow(0.92, dt * 20.0);

                float pitchTarget = 88.0f;
                effect.lieDeg = Mth.lerp(Math.min(1.0f, dt * 11.5f), effect.lieDeg, pitchTarget);
                effect.rollDeg = Mth.lerp(Math.min(1.0f, dt * 8.5f), effect.rollDeg, effect.targetRoll);

                double floorY = snapFloorY(client, effect.world, effect.rx, effect.ry, effect.rz);
                effect.origin = new Vec3(effect.rx, floorY, effect.rz);
                double restY = floorY + FLOOR_CLEARANCE;

                if (effect.ry <= restY && effect.vy <= 0.0f) {
                    effect.ry = restY;
                    if (effect.bounces == 0 && Math.abs(effect.vy) > 1.35f) {
                        effect.bounces = 1;
                        effect.vy = Mth.clamp(-effect.vy * 0.25f, 0.70f, 1.75f);
                        effect.vx *= 0.42f;
                        effect.vz *= 0.42f;
                        effect.lieDeg = Math.max(effect.lieDeg, 78.0f);
                        effect.impactJolt = 1.0f;
                        if (soundOn) {
                            effect.world.playLocalSound(effect.rx, floorY + 0.15, effect.rz,
                                    SoundEvents.PLAYER_SMALL_FALL, SoundSource.PLAYERS, 0.75f, 0.90f, false);
                        }
                    } else {
                        effect.vy = 0.0f;
                        effect.impactJolt = Math.max(effect.impactJolt, 0.65f);
                        effect.phase = Phase.GROUNDED;
                        effect.phaseAge = 0.0f;
                        effect.lieDeg = Mth.lerp(0.6f, effect.lieDeg, 87.0f);
                        if (soundOn && effect.bounces == 0) {
                            effect.world.playLocalSound(effect.rx, floorY + 0.15, effect.rz,
                                    SoundEvents.PLAYER_SMALL_FALL, SoundSource.PLAYERS, 0.65f, 0.92f, false);
                        }
                    }
                } else if (effect.phaseAge >= MAX_FALL_SEC) {
                    effect.vy = 0.0f;
                    effect.vx = 0.0f;
                    effect.vz = 0.0f;
                    effect.lieDeg = 87.0f;
                    effect.phase = Phase.GROUNDED;
                    effect.phaseAge = 0.0f;
                }
            } else if (effect.phase == Phase.GROUNDED) {
                effect.vx *= (float) Math.pow(0.70, dt * 20.0);
                effect.vz *= (float) Math.pow(0.70, dt * 20.0);
                effect.rx += effect.vx * dt;
                effect.rz += effect.vz * dt;
                double floorY = snapFloorY(client, effect.world, effect.rx, effect.ry, effect.rz);
                effect.ry = floorY + FLOOR_CLEARANCE;
                effect.origin = new Vec3(effect.rx, floorY, effect.rz);
                effect.lieDeg = Mth.lerp(Math.min(1.0f, dt * 14.0f), effect.lieDeg, 87.0f);

                if (effect.phaseAge >= GROUND_PAUSE_SEC) {
                    effect.phase = Phase.IMPALING;
                    effect.phaseAge = 0.0f;
                }
            } else if (effect.phase == Phase.IMPALING) {
                if (!effect.impactFired && effect.phaseAge >= IMPALE_HIT_SEC) {
                    effect.impactFired = true;
                    triggerImpaleBurst(client, effect, soundOn);
                }
                if (effect.phaseAge >= IMPALE_TOTAL_SEC) {
                    if (!effect.shattered) {
                        effect.shattered = true;
                        triggerFinalShatter(client, effect, soundOn);
                    }
                    it.remove();
                }
            }
        }
    }

    public void queueModels(Minecraft client, PoseStack matrices, SubmitNodeCollector queue, CameraRenderState camera) {
        pendingPoses.clear();
        if (effects.isEmpty() || client == null || client.level == null) return;
        stepEffects(client, true);
        if (effects.isEmpty()) return;

        EntityRenderDispatcher manager = client.getEntityRenderDispatcher();
        for (ImpaleEffect effect : effects) {
            if (effect.model == null) continue;

            double renderX = effect.rx;
            double renderY = effect.ry;
            double renderZ = effect.rz;
            float pitchDeg = effect.lieDeg;
            float rollDeg = effect.rollDeg;

            if (effect.phase == Phase.IMPALING) {
                float impaleAge = effect.phaseAge;
                float riseP = Mth.clamp(impaleAge / IMPALE_RISE_SEC, 0.0f, 1.0f);
                float riseEase = 1.0f - (float) Math.pow(1.0f - riseP, 3.0);

                float impaleDelta = impaleAge - IMPALE_HIT_SEC;
                float recoilY = 0.0f;
                float recoilPitch = 0.0f;
                if (impaleDelta > 0.0f) {
                    float env = (float) Math.exp(-impaleDelta * 8.5f) * Mth.sin(Math.min(impaleDelta * 20.0f, Mth.PI));
                    recoilY = 0.30f * env;
                    recoilPitch = -15.0f * env;
                }

                float jitterX = 0.0f;
                float jitterZ = 0.0f;
                if (impaleAge > IMPALE_TOTAL_SEC - 0.18f) {
                    float shake = ((impaleAge - (IMPALE_TOTAL_SEC - 0.18f)) / 0.18f) * 0.035f;
                    jitterX = Mth.sin(impaleAge * 110.0f) * shake;
                    jitterZ = Mth.cos(impaleAge * 97.0f) * shake;
                }

                renderX = effect.origin.x + jitterX;
                renderY = Mth.lerp(riseEase, effect.ry, effect.origin.y + 1.62) + recoilY;
                renderZ = effect.origin.z + jitterZ;
                pitchDeg = Mth.lerp(riseEase, effect.lieDeg, 84.0f) + recoilPitch;
                rollDeg = Mth.lerp(riseEase, effect.rollDeg, effect.rollDeg * 0.45f);
            } else {
                // Slight pitch whip on ground bounce
                pitchDeg += effect.impactJolt * 5.0f;
            }

            pendingPoses.put(effect.model, computePose(effect));

            Vec3 rel = new Vec3(renderX, renderY, renderZ).subtract(camera.pos);
            float pivotY = effect.height * 0.56f;

            matrices.pushPose();
            try {
                matrices.translate(rel.x, rel.y, rel.z);
                matrices.rotate(Axis.YP.rotationDegrees(180.0f - effect.yawDeg));
                matrices.rotate(Axis.ZP.rotationDegrees(rollDeg));
                matrices.rotate(Axis.XP.rotationDegrees(pitchDeg));
                matrices.translate(0.0, -pivotY, 0.0);
                manager.submit(effect.model, camera, 0.0, 0.0, 0.0, matrices, queue);
            } finally {
                matrices.popPose();
            }
        }
    }

    private static PoseSnapshot computePose(ImpaleEffect effect) {
        float m = effect.mirrorPose;
        if (effect.phase != Phase.IMPALING) {
            float fallP = effect.phase == Phase.FALLING
                    ? Mth.clamp(effect.phaseAge / 0.24f, 0.0f, 1.0f)
                    : 1.0f;
            float settle = effect.phase == Phase.GROUNDED
                    ? Mth.clamp(effect.phaseAge / GROUND_PAUSE_SEC, 0.0f, 1.0f)
                    : 0.0f;
            float jolt = effect.impactJolt;

            // Floppy falling ragdoll -> splayed flat on the floor before crystal shoots up
            float armSplay = Mth.lerp(settle, 0.42f * fallP, 0.68f);
            float armTrail = Mth.lerp(settle, -0.68f * fallP, -0.22f) - jolt * 0.38f;
            float elbowBend = Mth.lerp(settle, 0.52f * fallP, 0.30f) + jolt * 0.25f;
            float kneeBend = Mth.lerp(settle, 0.46f * fallP, 0.24f) + jolt * 0.30f;
            float headPitch = Mth.lerp(settle, -0.18f * fallP, 0.16f) - jolt * 0.28f;

            return new PoseSnapshot(
                    Mth.lerp(settle, -0.12f * fallP, -0.04f),
                    Mth.lerp(settle, 0.22f * fallP, 0.08f),
                    headPitch,
                    0.26f * m * fallP,
                    armTrail - 0.10f * m,
                    0.18f * fallP,
                    armSplay + 0.16f,
                    elbowBend + 0.10f,
                    armTrail + 0.12f * m,
                    -0.16f * fallP,
                    -(armSplay + 0.12f),
                    elbowBend,
                    Mth.lerp(settle, 0.26f * fallP, 0.10f) - jolt * 0.20f,
                    0.16f * fallP,
                    kneeBend,
                    Mth.lerp(settle, 0.14f * fallP, 0.06f) - jolt * 0.14f,
                    -0.14f * fallP,
                    kneeBend * 0.82f
            );
        }

        // Impaling & hanging on the crystal: limbs whip sharply downward under upward launch + gravity
        float impaleAge = effect.phaseAge;
        float droop = Mth.clamp(impaleAge / 0.16f, 0.0f, 1.0f);
        droop = 1.0f - (1.0f - droop) * (1.0f - droop);

        float postHit = Math.max(0.0f, impaleAge - IMPALE_HIT_SEC);
        float swing = impaleAge >= IMPALE_HIT_SEC
                ? (float) Math.exp(-postHit * 4.5f) * Mth.sin(postHit * 13.5f) * 0.34f
                : 0.0f;

        return new PoseSnapshot(
                Mth.lerp(droop, -0.04f, -0.10f),
                Mth.lerp(droop, 0.08f, 0.18f),
                Mth.lerp(droop, 0.16f, -0.58f) - swing * 0.70f,
                Mth.lerp(droop, 0.26f * m, 0.14f * m),
                Mth.lerp(droop, -0.22f, 1.32f) + swing,
                -0.12f * droop,
                Mth.lerp(droop, 0.68f, 0.36f),
                Mth.lerp(droop, 0.35f, -0.30f),
                Mth.lerp(droop, -0.20f, 1.16f) + swing * 0.85f,
                0.14f * droop,
                Mth.lerp(droop, -0.68f, -0.40f),
                Mth.lerp(droop, 0.30f, -0.36f),
                Mth.lerp(droop, 0.10f, 0.56f) + swing * 0.6f,
                0.16f * droop,
                Mth.lerp(droop, 0.24f, 0.92f),
                Mth.lerp(droop, 0.06f, 0.72f) + swing * 0.75f,
                -0.14f * droop,
                Mth.lerp(droop, 0.20f, 1.08f)
        );
    }

    public void applyPose(HumanoidRenderState state, HumanoidModel<?> model) {
        PoseSnapshot pose = pendingPoses.get(state);
        if (pose == null) return;

        model.body.xRot = pose.bodyPitch;
        WalkAnimationHelper.setPartBend(model.body, pose.waistBend, 6.0f);

        model.head.xRot = pose.headPitch;
        model.head.zRot = pose.headRoll;
        model.hat.xRot = pose.headPitch;
        model.hat.zRot = pose.headRoll;

        model.rightArm.xRot = pose.rArmPitch;
        model.rightArm.yRot = pose.rArmYaw;
        model.rightArm.zRot = pose.rArmRoll;
        WalkAnimationHelper.setPartBend(model.rightArm, pose.rElbow, 4.0f);

        model.leftArm.xRot = pose.lArmPitch;
        model.leftArm.yRot = pose.lArmYaw;
        model.leftArm.zRot = pose.lArmRoll;
        WalkAnimationHelper.setPartBend(model.leftArm, pose.lElbow, 4.0f);

        model.rightLeg.xRot = pose.rLegPitch;
        model.rightLeg.zRot = pose.rLegRoll;
        WalkAnimationHelper.setPartBend(model.rightLeg, pose.rKnee, 6.0f);

        model.leftLeg.xRot = pose.lLegPitch;
        model.leftLeg.zRot = pose.lLegRoll;
        WalkAnimationHelper.setPartBend(model.leftLeg, pose.lKnee, 6.0f);
    }

    public void renderWorld3D(Minecraft client, PoseStack matrices, Camera camera,
                              WorldMeshBuffer immediate, Vec3 camPos, boolean playSound) {
        if (client == null || client.level == null) {
            clear();
            return;
        }
        if (lastWorld != client.level) {
            clear();
            lastWorld = client.level;
        }

        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f : Math.min((now - lastFrameNanos) / 1_000_000_000.0f, 0.05f);
        lastFrameNanos = now;

        for (ImpaleEffect effect : effects) {
            effect.playSound = playSound;
        }

        updateShards(client, dt);

        if (effects.isEmpty() && shards.isEmpty()) return;

        if (meshAllocator == null) meshAllocator = new ByteBufferBuilder(65536);
        try {
            BufferBuilder mesh = new BufferBuilder(meshAllocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            boolean hasMesh = false;

            for (ImpaleEffect effect : effects) {
                if (effect.phase != Phase.IMPALING) continue;
                float age = effect.phaseAge;
                float mainT = Mth.clamp((age - effect.mainSpire.delay) / IMPALE_HIT_SEC, 0.0f, 1.0f);
                if (mainT > 0.005f) {
                    float grow = 1.0f - (float) Math.pow(1.0f - mainT, 3.0);
                    float flash=Mth.clamp((age-IMPALE_TOTAL_SEC+.29f)/.29f,0f,1f);
                    emitCrystalSpire(mesh,effect.origin,effect.mainSpire,grow,1,lit(effect.colorRgb,flash*flash*.85f),camPos);
                    orbitSplinters(mesh,effect,age,camPos);
                    hasMesh = true;
                }

                for (CrystalSpire sub : effect.subSpires) {
                    float subT = Mth.clamp((age - sub.delay) / 0.21f, 0.0f, 1.0f);
                    if (subT <= 0.005f) continue;
                    float grow = 1.0f - (1.0f - subT) * (1.0f - subT);
                    float pulse=Mth.clamp(1-Math.abs(age-.63f-sub.delay)*7,0,1);
                    float surge=Mth.clamp((age-IMPALE_TOTAL_SEC+.24f)/.24f,0,1);
                    emitCrystalSpire(mesh,effect.origin,sub,grow*(1-.12f*surge),.92f,
                            lit(effect.colorRgb,.61f*pulse+.65f*surge),camPos);
                    hasMesh = true;
                }
            }

            for (ImpaleShard s : shards) {
                float left = 1.0f - (s.age / s.life);
                float alpha = Mth.clamp(left * 1.6f, 0.0f, 1.0f);
                float scale = Mth.clamp(left * 2.1f, 0.0f, 1.0f);
                if (alpha <= 0.01f || scale <= 0.01f) continue;
                emitShardQuad(mesh, s, scale, alpha, camPos);
                hasMesh = true;
            }

            if (hasMesh) {
                MeshData built = mesh.build();
                if (built != null) {
                    MeshDrawUtil.drawLabeled(Pipelines.ICE_CRYSTAL, built, "egg kill crystal impale");
                }
            }
        } finally {
            meshAllocator.discard();
        }

        VertexConsumer glowBuf = immediate.getBuffer(RenderTypes.lightning());
        for (ImpaleEffect effect : effects) {
            if (effect.phase != Phase.IMPALING) continue;
            float ringAge = effect.phaseAge;
            if (ringAge > 0.0f && ringAge < 0.42f) {
                float p = ringAge / 0.42f;
                float rIn = .12f+1.23f*(1-(1-p)*(1-p));
                float rOut = rIn+.12f*(1-p)+.015f;
                int a = Mth.clamp(Math.round((1.0f - p) * 210.0f), 0, 255);
                int cr = (effect.colorRgb >> 16) & 0xFF;
                int cg = (effect.colorRgb >> 8) & 0xFF;
                int cb = effect.colorRgb & 0xFF;
                float rx = (float) (effect.origin.x - camPos.x);
                float ry = (float) (effect.origin.y + 0.025 - camPos.y);
                float rz = (float) (effect.origin.z - camPos.z);

                int segs = 48;
                for (int i = 0; i < segs; i++) {
                    float a0 = (float) (i * Mth.TWO_PI / segs);
                    float a1 = (float) ((i + 1) * Mth.TWO_PI / segs);
                    float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
                    float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
                    glowBuf.addVertex(rx + c0 * rIn, ry, rz + s0 * rIn).setColor(cr, cg, cb, a);
                    glowBuf.addVertex(rx + c1 * rIn, ry, rz + s1 * rIn).setColor(cr, cg, cb, a);
                    glowBuf.addVertex(rx + c1 * rOut, ry, rz + s1 * rOut).setColor(cr, cg, cb, 0);
                    glowBuf.addVertex(rx + c0 * rOut, ry, rz + s0 * rOut).setColor(cr, cg, cb, 0);
                }
            }
        }
    }

    private void triggerImpaleBurst(Minecraft client, ImpaleEffect effect, boolean playSound) {
        if (playSound && client.level != null) {
            double x = effect.origin.x;
            double y = effect.origin.y + 1.62;
            double z = effect.origin.z;
            client.level.playLocalSound(x, y, z, SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 1.0f, 0.90f, false);
            client.level.playLocalSound(x, y, z, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.95f, 1.35f, false);
        }

        spawnShardBurst(effect.origin.x, effect.origin.y + 1.62, effect.origin.z, 26, 2.2f, 4.4f, effect.colorRgb);
    }

    private void triggerFinalShatter(Minecraft client, ImpaleEffect effect, boolean playSound) {
        for (int i = 0; i < 6; i++) {
            double y = effect.origin.y + 0.35 + (i / 5.0) * 2.15;
            spawnShardBurst(effect.origin.x, y, effect.origin.z, 10, 1.6f, 3.8f, effect.colorRgb);
        }
        spawnShardBurst(effect.origin.x, effect.origin.y + 1.62, effect.origin.z, 24, 2.4f, 4.8f, effect.colorRgb);
        if (playSound && client.level != null) {
            client.level.playLocalSound(effect.origin.x, effect.origin.y + 1.5, effect.origin.z,
                    SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1.0f, 1.25f, false);
            client.level.playLocalSound(effect.origin.x, effect.origin.y + 1.5, effect.origin.z,
                    SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.85f, 1.40f, false);
        }
    }

    private void spawnShardBurst(double x, double y, double z, int count, float minSpeed, float maxSpeed, int colorRgb) {
        for (int i = 0; i < count; i++) {
            if (shards.size() >= MAX_SHARDS) {
                shards.removeFirst();
            }
            float ang = random.nextFloat() * Mth.TWO_PI;
            float spd = minSpeed + random.nextFloat() * (maxSpeed - minSpeed);
            float vy = 0.8f + random.nextFloat() * 3.4f;
            shards.add(new ImpaleShard(
                    x + (random.nextFloat() - 0.5f) * 0.28f,
                    y + (random.nextFloat() - 0.5f) * 0.28f,
                    z + (random.nextFloat() - 0.5f) * 0.28f,
                    Mth.cos(ang) * spd,
                    vy,
                    Mth.sin(ang) * spd,
                    0.075f + random.nextFloat() * 0.085f,
                    0.85f + random.nextFloat() * 0.85f,
                    colorRgb,
                    random.nextFloat() * 360.0f,
                    random.nextFloat() * 360.0f,
                    random.nextFloat() * 360.0f,
                    (random.nextFloat() - 0.5f) * 620.0f,
                    (random.nextFloat() - 0.5f) * 620.0f,
                    (random.nextFloat() - 0.5f) * 620.0f
            ));
        }
    }

    private void updateShards(Minecraft client, float dt) {
        Iterator<ImpaleShard> it = shards.iterator();
        while (it.hasNext()) {
            ImpaleShard s = it.next();
            s.age += dt;
            if (s.age >= s.life) {
                it.remove();
                continue;
            }
            if (!s.settled) {
                s.vy -= 12.5f * dt;
                float drag = (float) Math.pow(0.95, dt * 20.0);
                s.vx *= drag;
                s.vz *= drag;
                double nx = s.x + s.vx * dt;
                double ny = s.y + s.vy * dt;
                double nz = s.z + s.vz * dt;

                BlockPos bpos = BlockPos.containing(nx, ny - s.size * 0.5, nz);
                if (client.level.hasChunk(bpos.getX() >> 4, bpos.getZ() >> 4)) {
                    BlockState bs = client.level.getBlockState(bpos);
                    if (bs.isSolid() || !bs.getFluidState().isEmpty()) {
                        if (Math.abs(s.vy) > 1.3f && s.bounces < 1) {
                            s.vy = -s.vy * 0.34f;
                            s.vx *= 0.6f;
                            s.vz *= 0.6f;
                            s.bounces++;
                            s.y = bpos.getY() + 1.0 + s.size * 0.5;
                        } else {
                            s.settled = true;
                            s.vx = s.vy = s.vz = 0;
                            s.y = bpos.getY() + 1.0 + s.size * 0.45;
                        }
                    } else {
                        s.x = nx;
                        s.y = ny;
                        s.z = nz;
                    }
                } else {
                    s.x = nx;
                    s.y = ny;
                    s.z = nz;
                }
                s.pitch += s.rp * dt;
                s.yaw += s.ry * dt;
                s.roll += s.rr * dt;
            }
        }
    }

    private static int lit(int color,float amount) {
        return egg.client.util.ColorUtil.interpolate(color|0xFF000000,0xFFFFFFFF,amount);
    }

    private static void orbitSplinters(BufferBuilder mesh, ImpaleEffect e, float age, Vec3 cam) {
        float t=Mth.clamp((age-.19f)/(IMPALE_TOTAL_SEC-.19f),0,1);
        if(t<=0) return;
        float close=Mth.clamp((t-.72f)/.28f,0,1);
        float radius=.48f+.46f*Mth.sin(t*Mth.PI)-.34f*close;
        float cx=(float)(e.origin.x-cam.x), cy=(float)(e.origin.y-cam.y), cz=(float)(e.origin.z-cam.z);
        int color=lit(e.colorRgb,.26f+close*.66f);
        int[] light={color>>16&255,color>>8&255,color&255,230};
        int[] dark={light[0]/2,light[1]*2/3,light[2]*3/4,214};
        for(int i=0;i<12;i++){
            float phase=i*Mth.TWO_PI/12;
            float a=phase+t*(3.1f+2.6f*t)+e.mainSpire.spin;
            float size=(.032f+.018f*(i%3))*Math.min(1,t*6);
            float x=cx+radius*Mth.cos(a), z=cz+radius*Mth.sin(a);
            float y=cy+.24f+t*1.94f+.32f*Mth.sin(phase*2+t*5)*(1-close);
            Vector3f top=new Vector3f(x+size*Mth.sin(a),y+size*2.7f,z-size*Mth.cos(a));
            Vector3f bottom=new Vector3f(x-size*Mth.sin(a),y-size*1.75f,z+size*Mth.cos(a));
            Vector3f prev=new Vector3f(x+size*Mth.cos(a),y,z+size*Mth.sin(a));
            for(int j=1;j<=4;j++){
                float b=a+j*Mth.PI*.5f;
                Vector3f next=new Vector3f(x+size*Mth.cos(b),y,z+size*Mth.sin(b));
                emitQuad(mesh,prev,next,top,top,(j&1)==0?dark:light);
                emitQuad(mesh,next,prev,bottom,bottom,(j&1)==0?light:dark);
                prev=next;
            }
        }
    }

    private void emitCrystalSpire(BufferBuilder mesh, Vec3 origin, CrystalSpire spire,
                                  float grow, float alphaScale, int colorRgb, Vec3 camPos) {
        float cosA = Mth.cos(spire.angle);
        float sinA = Mth.sin(spire.angle);
        Vector3f axisDir = new Vector3f(
                cosA * Mth.sin(spire.tilt),
                Mth.cos(spire.tilt),
                sinA * Mth.sin(spire.tilt)
        ).normalize();
        Vector3f tangent = new Vector3f(-sinA, 0.0f, cosA);
        Vector3f bitangent = new Vector3f(axisDir).cross(tangent).normalize();
        tangent.set(bitangent).cross(axisDir).normalize();

        Quaternionf spinRot = new Quaternionf().fromAxisAngleRad(axisDir, spire.spin);
        tangent.rotate(spinRot);
        bitangent.rotate(spinRot);

        float totalH = spire.height * grow;
        float shaftH = totalH * (spire.delay==0?.62f:.46f);
        float rBot = spire.radius*(.42f+.58f*grow);
        float rTop = rBot * .83f;

        Vector3f baseCenter = new Vector3f(
                (float) (origin.x + spire.offsetX - camPos.x),
                (float) (origin.y - 0.14 - camPos.y),
                (float) (origin.z + spire.offsetZ - camPos.z)
        );
        Vector3f shaftCenter = new Vector3f(baseCenter).fma(shaftH, axisDir);
        Vector3f tip = new Vector3f(baseCenter).fma(totalH, axisDir);

        Vector3f[] botRing = new Vector3f[6];
        Vector3f[] topRing = new Vector3f[6];
        for (int i = 0; i < 6; i++) {
            float a = (float) (i * Math.PI / 3.0);
            float cx = Mth.cos(a) * spire.jitter[i];
            float cz = Mth.sin(a) * spire.jitter[i];
            botRing[i] = new Vector3f(baseCenter).fma(cx * rBot, tangent).fma(cz * rBot, bitangent);
            topRing[i] = new Vector3f(shaftCenter).fma(cx * rTop, tangent).fma(cz * rTop, bitangent);
        }

        int baseR = (colorRgb >> 16) & 0xFF;
        int baseG = (colorRgb >> 8) & 0xFF;
        int baseB = colorRgb & 0xFF;

        for (int i = 0; i < 6; i++) {
            int next = (i + 1) % 6;
            Vector3f b0 = botRing[i];
            Vector3f b1 = botRing[next];
            Vector3f t0 = topRing[i];
            Vector3f t1 = topRing[next];

            Vector3f faceNorm = new Vector3f(b1).sub(b0).cross(new Vector3f(t0).sub(b0)).normalize();
            float nl = Mth.clamp(0.55f + 0.45f * Math.max(0.0f, faceNorm.dot(lightDir)), 0.45f, 1.05f);
            int[] colShaft = {
                    Mth.clamp(Math.round(baseR * nl), 0, 255),
                    Mth.clamp(Math.round(baseG * nl), 0, 255),
                    Mth.clamp(Math.round(baseB * nl), 0, 255),
                    Mth.clamp(Math.round(alphaScale * 230.0f), 0, 255)
            };
            emitQuad(mesh, b0, b1, t1, t0, colShaft);

            Vector3f tipNorm = new Vector3f(t1).sub(t0).cross(new Vector3f(tip).sub(t0)).normalize();
            float tnl = Mth.clamp(0.65f + 0.45f * Math.max(0.0f, tipNorm.dot(lightDir)), 0.55f, 1.15f);
            int[] colTip = {
                    Mth.clamp(Math.round(Mth.lerpInt(0.32f, baseR, 255) * tnl), 0, 255),
                    Mth.clamp(Math.round(Mth.lerpInt(0.32f, baseG, 255) * tnl), 0, 255),
                    Mth.clamp(Math.round(Mth.lerpInt(0.32f, baseB, 255) * tnl), 0, 255),
                    Mth.clamp(Math.round(alphaScale * 245.0f), 0, 255)
            };
            emitQuad(mesh, t0, t1, tip, tip, colTip);
        }
    }

    private void emitShardQuad(BufferBuilder mesh, ImpaleShard s, float scale, float alpha, Vec3 camPos) {
        Quaternionf rot = new Quaternionf().rotationYXZ(
                (float) Math.toRadians(s.yaw),
                (float) Math.toRadians(s.pitch),
                (float) Math.toRadians(s.roll)
        );
        float sz = s.size * scale;
        float cx = (float) (s.x - camPos.x);
        float cy = (float) (s.y - camPos.y);
        float cz = (float) (s.z - camPos.z);

        Vector3f top = new Vector3f(0.0f, sz * 1.4f, 0.0f).rotate(rot).add(cx, cy, cz);
        Vector3f bot = new Vector3f(0.0f, -sz * 0.9f, 0.0f).rotate(rot).add(cx, cy, cz);
        Vector3f r0 = new Vector3f(sz * 0.42f, 0.0f, 0.0f).rotate(rot).add(cx, cy, cz);
        Vector3f r1 = new Vector3f(0.0f, 0.0f, sz * 0.42f).rotate(rot).add(cx, cy, cz);
        Vector3f r2 = new Vector3f(-sz * 0.42f, 0.0f, 0.0f).rotate(rot).add(cx, cy, cz);
        Vector3f r3 = new Vector3f(0.0f, 0.0f, -sz * 0.42f).rotate(rot).add(cx, cy, cz);

        int[] col = {
                (s.colorRgb >> 16) & 0xFF,
                (s.colorRgb >> 8) & 0xFF,
                s.colorRgb & 0xFF,
                Mth.clamp(Math.round(alpha * 235.0f), 0, 255)
        };
        emitQuad(mesh, r0, r1, top, top, col);
        emitQuad(mesh, r1, r2, top, top, col);
        emitQuad(mesh, r2, r3, top, top, col);
        emitQuad(mesh, r3, r0, top, top, col);
        emitQuad(mesh, r1, r0, bot, bot, col);
        emitQuad(mesh, r2, r1, bot, bot, col);
        emitQuad(mesh, r3, r2, bot, bot, col);
        emitQuad(mesh, r0, r3, bot, bot, col);
    }

    private static void emitQuad(BufferBuilder mesh, Vector3f a, Vector3f b, Vector3f c, Vector3f d, int[] rgba) {
        mesh.addVertex(a.x, a.y, a.z).setUv(0.0f, 0.0f).setColor(rgba[0], rgba[1], rgba[2], rgba[3]);
        mesh.addVertex(b.x, b.y, b.z).setUv(1.0f, 0.0f).setColor(rgba[0], rgba[1], rgba[2], rgba[3]);
        mesh.addVertex(c.x, c.y, c.z).setUv(1.0f, 1.0f).setColor(rgba[0], rgba[1], rgba[2], rgba[3]);
        mesh.addVertex(d.x, d.y, d.z).setUv(0.0f, 1.0f).setColor(rgba[0], rgba[1], rgba[2], rgba[3]);
    }

    private double snapFloorY(Minecraft client, ClientLevel world, double x, double y, double z) {
        Vec3 start = new Vec3(x, y + 0.65, z);
        Vec3 end = new Vec3(x, y - 32.0, z);
        var hit = world.clip(new ClipContext(start, end,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, client.player));
        if (hit.getType() == HitResult.Type.BLOCK) {
            return hit.getLocation().y;
        }
        return y - 64.0;
    }

    public void clear() {
        effects.clear();
        shards.clear();
        pendingPoses.clear();
        lastFrameNanos = 0L;
        lastPhysicsNanos = 0L;
        if (meshAllocator != null) {
            meshAllocator.close();
            meshAllocator = null;
        }
    }

    private enum Phase {
        FALLING,
        GROUNDED,
        IMPALING
    }

    private record PoseSnapshot(
            float bodyPitch, float waistBend,
            float headPitch, float headRoll,
            float rArmPitch, float rArmYaw, float rArmRoll, float rElbow,
            float lArmPitch, float lArmYaw, float lArmRoll, float lElbow,
            float rLegPitch, float rLegRoll, float rKnee,
            float lLegPitch, float lLegRoll, float lKnee
    ) {
    }

    private record CrystalSpire(float offsetX, float offsetZ, float angle, float tilt,
                                float height, float radius, float delay, float spin, float[] jitter) {
    }

    private static final class ImpaleEffect {
        final ClientLevel world;
        Vec3 origin;
        double rx, ry, rz;
        float vx, vy, vz;
        final float height;
        float yawDeg;
        float yawVel;
        float lieDeg;
        float rollDeg;
        final float targetRoll;
        final float mirrorPose;
        final EntityRenderState model;
        boolean playSound;
        final int colorRgb;
        final CrystalSpire mainSpire;
        final List<CrystalSpire> subSpires;
        Phase phase = Phase.FALLING;
        float phaseAge;
        int bounces;
        float impactJolt;
        boolean impactFired;
        boolean shattered;

        ImpaleEffect(ClientLevel world, Vec3 origin,
                     double rx, double ry, double rz,
                     float vx, float vy, float vz,
                     float height, float yawDeg, float yawVel, float targetRoll, float mirrorPose,
                     EntityRenderState model, boolean playSound, int colorRgb,
                     CrystalSpire mainSpire, List<CrystalSpire> subSpires) {
            this.world = world;
            this.origin = origin;
            this.rx = rx;
            this.ry = ry;
            this.rz = rz;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.height = height;
            this.yawDeg = yawDeg;
            this.yawVel = yawVel;
            this.targetRoll = targetRoll;
            this.mirrorPose = mirrorPose;
            this.model = model;
            this.playSound = playSound;
            this.colorRgb = colorRgb;
            this.mainSpire = mainSpire;
            this.subSpires = subSpires;
        }
    }

    private static final class ImpaleShard {
        double x, y, z;
        float vx, vy, vz;
        final float size;
        final float life;
        final int colorRgb;
        float pitch, yaw, roll;
        final float rp, ry, rr;
        float age;
        int bounces;
        boolean settled;

        ImpaleShard(double x, double y, double z, float vx, float vy, float vz,
                    float size, float life, int colorRgb,
                    float pitch, float yaw, float roll, float rp, float ry, float rr) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.size = size;
            this.life = life;
            this.colorRgb = colorRgb;
            this.pitch = pitch;
            this.yaw = yaw;
            this.roll = roll;
            this.rp = rp;
            this.ry = ry;
            this.rr = rr;
        }
    }
}
