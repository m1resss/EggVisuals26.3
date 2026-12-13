package egg.client.render.world;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.render.WalkAnimationHelper;
import egg.client.render.WorldMeshBuffer;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.Pipelines;
import egg.client.util.ColorUtil;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/** A suspended hologram dissolves into a pair of converging particle streams. */
public final class FortniteDroneKillRenderer {
    private static final float SWOOP_END_SEC = 0.30f;
    private static final float BEAM_FULL_SEC = 0.48f;
    private static final float CUBE_START_SEC = 0.64f;
    private static final float MODEL_END_SEC = 1.36f;
    private static final float ABSORB_END_SEC = 1.86f;
    private static final float BEAM_OFF_SEC = 2.04f;
    private static final float TOTAL_SEC = 2.62f;
    private static final int MAX_EFFECTS = 6;
    private static final int CUBE_COUNT = 128;
    private static final int BEAM_SEGS = 40;

    private static final int HULL_WHITE = 0xFFE6ECF5;
    private static final int HULL_DARK = 0xFF282D36;
    private static final int COPPER = 0xFFFF8C24;
    private static final int DOME_GLASS = 0xFF1A2433;

    private final KillModelPass modelPass;
    private final List<DroneInstance> instances = new ArrayList<>();
    private final IdentityHashMap<EntityRenderState, PoseSnapshot> pendingPoses = new IdentityHashMap<>();
    private final Random random = new Random();
    private ByteBufferBuilder allocator;
    private EntityRenderState activeModel;
    private long lastFrameNanos = 0L;

    private final Matrix3f droneBasis = new Matrix3f();
    private final Vector3f tmpP000 = new Vector3f();
    private final Vector3f tmpP100 = new Vector3f();
    private final Vector3f tmpP101 = new Vector3f();
    private final Vector3f tmpP001 = new Vector3f();
    private final Vector3f tmpP010 = new Vector3f();
    private final Vector3f tmpP110 = new Vector3f();
    private final Vector3f tmpP111 = new Vector3f();
    private final Vector3f tmpP011 = new Vector3f();

    public FortniteDroneKillRenderer(KillModelPass modelPass) {
        this.modelPass = modelPass;
    }

    public boolean isRendering(EntityRenderState state) {
        return state != null && (state == activeModel || pendingPoses.containsKey(state));
    }

    public void applyPose(HumanoidRenderState state, HumanoidModel<?> model) {
        PoseSnapshot pose = pendingPoses.get(state);
        if (pose == null) return;

        model.body.xRot = pose.bodyPitch;
        WalkAnimationHelper.setPartBend(model.body, pose.waistBend, 6.0f);

        model.head.xRot = pose.headPitch;
        model.head.zRot = pose.headRoll;

        model.rightArm.xRot = pose.rArmPitch;
        model.rightArm.zRot = pose.rArmRoll;
        WalkAnimationHelper.setPartBend(model.rightArm, pose.rElbow, 4.0f);

        model.leftArm.xRot = pose.lArmPitch;
        model.leftArm.zRot = pose.lArmRoll;
        WalkAnimationHelper.setPartBend(model.leftArm, pose.lElbow, 4.0f);

        model.rightLeg.xRot = pose.rLegPitch;
        model.rightLeg.zRot = pose.rLegRoll;
        WalkAnimationHelper.setPartBend(model.rightLeg, pose.rKnee, 6.0f);

        model.leftLeg.xRot = pose.lLegPitch;
        model.leftLeg.zRot = pose.lLegRoll;
        WalkAnimationHelper.setPartBend(model.leftLeg, pose.lKnee, 6.0f);
    }

    public boolean spawn(Minecraft mc, Vec3 origin, double height, double width,
                         EntityRenderState model, boolean sound, int beamColor) {
        if (mc == null || mc.level == null || origin == null) return false;

        float bodyYawDeg = 0.0f;
        if (model instanceof LivingEntityRenderState living) {
            bodyYawDeg = living.bodyRot;
            living.bodyRot = 180.0f;
            living.yRot = Mth.clamp(living.yRot, -20.0f, 20.0f);
        } else if (mc.player != null) {
            bodyYawDeg = mc.player.getYRot();
        }
        if (model instanceof HumanoidRenderState biped) {
            biped.swingAnimation = 0.0f;
        }

        synchronized (instances) {
            while (instances.size() >= MAX_EFFECTS) {
                instances.remove(0);
            }
            float h = (float) Math.max(1.2, height);
            float w = (float) Math.max(0.45, width);
            float hoverY = h + 1.16f;
            float approachAngle = random.nextFloat() * Mth.TWO_PI;
            float departAngle = approachAngle + (random.nextBoolean() ? 0.85f : -0.85f);

            List<HoloCube> cubes = generateSilhouetteCubes(h, w, bodyYawDeg);
            instances.add(new DroneInstance(
                    origin, h, w, hoverY, approachAngle, departAngle, bodyYawDeg,
                    model, sound, beamColor | 0xFF000000, cubes
            ));
        }
        return true;
    }

    public void clear() {
        synchronized (instances) {
            instances.clear();
        }
        pendingPoses.clear();
        activeModel = null;
        lastFrameNanos = 0L;
        if (allocator != null) {
            allocator.close();
            allocator = null;
        }
    }

    private List<HoloCube> generateSilhouetteCubes(float height, float width, float bodyYawDeg) {
        List<HoloCube> list = new ArrayList<>(CUBE_COUNT);
        float yawRad = bodyYawDeg * Mth.DEG_TO_RAD;
        float fwdX = -Mth.sin(yawRad);
        float fwdZ = Mth.cos(yawRad);
        float rightX = fwdZ;
        float rightZ = -fwdX;

        for (int i = 0; i < CUBE_COUNT; i++) {
            float bodyFrac = i / (float) (CUBE_COUNT - 1);
            float side = (i & 1) == 0 ? 1f : -1f;
            float lateral;
            if (bodyFrac < 0.40f) {
                lateral = side * width * (0.10f + random.nextFloat() * 0.27f);
            } else if (bodyFrac < 0.76f) {
                lateral = side * width * random.nextFloat() * 0.77f;
            } else {
                lateral = side * width * random.nextFloat() * 0.39f;
            }
            float depth = (random.nextFloat() - 0.5f) * width * 0.55f;
            float wx = fwdX * depth + rightX * lateral;
            float wz = fwdZ * depth + rightZ * lateral;
            float band = bodyFrac * 0.86f + random.nextFloat() * 0.14f;
            float igniteDelay = Mth.lerp(band, CUBE_START_SEC, MODEL_END_SEC);
            float wy = bodyFrac * height + modelLift(igniteDelay, height);
            float absorbDur = Math.min(ABSORB_END_SEC - igniteDelay,
                    0.65f + random.nextFloat() * 0.22f - 0.23f * bodyFrac);
            float cSize = 0.032f + random.nextFloat() * 0.076f;
            float orbitSpeed = (random.nextBoolean() ? 1.0f : -1.0f) * (3.2f + random.nextFloat() * 3.8f);
            float spinSpeed = (random.nextFloat() - 0.5f) * 9.0f;

            list.add(new HoloCube(
                    wx, wy, wz,
                    cSize,
                    igniteDelay,
                    absorbDur,
                    orbitSpeed,
                    spinSpeed,
                    random.nextFloat() * Mth.TWO_PI,
                    random.nextBoolean()
            ));
        }
        return list;
    }

    public void render(Minecraft mc, PoseStack matrices, Camera camera, WorldMeshBuffer immediate, Vec3 camPos) {
        if (mc == null || mc.level == null) {
            clear();
            return;
        }

        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f : Math.clamp((now - lastFrameNanos) / 1_000_000_000.0f, 0f, 0.25f);
        lastFrameNanos = now;

        List<DroneInstance> active;
        synchronized (instances) {
            if (instances.isEmpty()) return;
            Iterator<DroneInstance> it = instances.iterator();
            while (it.hasNext()) {
                DroneInstance inst = it.next();
                inst.age += dt;
                if (inst.age >= TOTAL_SEC) {
                    it.remove();
                    continue;
                }
                triggerSounds(mc, inst);
            }
            if (instances.isEmpty()) return;
            active = new ArrayList<>(instances);
        }

        for (DroneInstance inst : active) {
            float age = inst.age;
            if (inst.model != null && age < MODEL_END_SEC) {
                Vec3 position = inst.origin.add(0, modelLift(age, inst.height), 0);
                float progress = dissolve(age);
                float opacity = 1f - 0.28f * smooth(progress);
                pendingPoses.put(inst.model, suspensionPose(age));
                activeModel = inst.model;
                try {
                    modelPass.renderPitched(mc, inst.model, position, inst.height,
                            matrices, camera, camPos, Pipelines.FORTNITE_SCAN,
                            scanFront(age), progress, age, opacity, inst.beamColor,
                            inst.bodyYawDeg, 0f, 0f);
                } finally {
                    pendingPoses.remove(inst.model);
                    activeModel = null;
                }
            }
        }

        VertexConsumer lightBuf = immediate.getBuffer(RenderTypes.lightning());
        if (allocator == null) {
            allocator = new ByteBufferBuilder(65536);
        }

        try {
            BufferBuilder solidMesh = new BufferBuilder(allocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_COLOR);
            boolean drewSolids = false;

            for (DroneInstance inst : active) {
                float t = inst.age;
                int coreTint = ColorUtil.interpolate(inst.beamColor, 0xFFFFFFFF, 0.52f);

                // Compute drone world position, bank tilt, and scale
                float targetX = (float) (inst.origin.x - camPos.x);
                float targetY = (float) (inst.origin.y - camPos.y) + inst.hoverY;
                float targetZ = (float) (inst.origin.z - camPos.z);

                float droneX = targetX;
                float droneY = targetY;
                float droneZ = targetZ;
                float yaw = inst.approachAngle + t * 0.45f;
                float pitch = 0.0f;
                float roll = 0.0f;
                float scale = 1.0f;
                float thrusterPower = 1.0f;

                if (t < SWOOP_END_SEC) {
                    float k = t / SWOOP_END_SEC;
                    float e = easeOutQuart(k);
                    float offR = (1.0f - e) * 1.45f;
                    droneX = targetX + Mth.cos(inst.approachAngle) * offR;
                    droneY = targetY + (1.0f - e) * 2.75f;
                    droneZ = targetZ + Mth.sin(inst.approachAngle) * offR;
                    pitch = (1.0f - e) * 0.34f;
                    roll = (1.0f - e) * 0.22f;
                    scale = Mth.clamp(k * 3.8f, 0.15f, 1.0f);
                    thrusterPower = 1.35f;
                } else if (t < BEAM_OFF_SEC) {
                    float hoverBob = Mth.sin((t - SWOOP_END_SEC) * 5.2f) * 0.045f * smooth((BEAM_OFF_SEC - t) / 0.2f);
                    droneY = targetY + hoverBob;
                    pitch = Mth.sin(t * 2.4f) * 0.04f;
                    roll = Mth.cos(t * 2.0f) * 0.04f;
                    thrusterPower = 1.0f + 0.15f * Mth.sin(t * 16.0f);
                } else {
                    float k = (t - BEAM_OFF_SEC) / (TOTAL_SEC - BEAM_OFF_SEC);
                    float e = k * k * k;
                    float flyDist = e * 5.2f;
                    droneX = targetX + Mth.cos(inst.departAngle) * flyDist;
                    droneY = targetY + e * 7.8f;
                    droneZ = targetZ + Mth.sin(inst.departAngle) * flyDist;
                    yaw = Mth.lerp(smooth(k), yaw, inst.departAngle + 0.35f * k);
                    pitch = -0.58f * Mth.clamp(k * 2.2f, 0.0f, 1.0f);
                    scale = Math.max(0.02f, 1.0f - Math.max(0.0f, (k - 0.55f) / 0.45f));
                    thrusterPower = 2.0f;
                }

                float relX = droneX;
                float relY = droneY;
                float relZ = droneZ;

                droneBasis.identity().rotateY(yaw).rotateX(pitch).rotateZ(roll).scale(scale);
                float deploy = smooth((t - .10f) / .32f) * (1f - smooth((t - ABSORB_END_SEC) / .36f));
                float lensDepth = .174f + .062f * deploy;
                transformCorner(tmpP000, relX, relY, relZ, 0, -lensDepth, 0);
                float lensX = tmpP000.x, lensY = tmpP000.y, lensZ = tmpP000.z;

                if (scale > 0.04f) {
                    emitDroneBody(solidMesh, lightBuf, relX, relY, relZ, scale, thrusterPower, inst.beamColor, coreTint, t, deploy, lensDepth);
                    drewSolids = true;
                }

                // Entry warp ring flash
                if (t < 0.36f) {
                    float wk = t / 0.36f;
                    float wa = (1.0f - wk) * 0.72f;
                    float wr = 0.25f + wk * 0.95f;
                    emitHorizontalRing(lightBuf, relX, relY + 0.1f, relZ, wr, 0.055f,
                            ColorUtil.withAlphaFloat(inst.beamColor, wa));
                }

                // Beam + scan rings + synchronized downward white-scan ring
                if (t >= SWOOP_END_SEC && t <= BEAM_OFF_SEC) {
                    float beamStrength;
                    float radiusScale = 1.0f;
                    if (t < BEAM_FULL_SEC) {
                        beamStrength = easeOutCubic((t - SWOOP_END_SEC) / (BEAM_FULL_SEC - SWOOP_END_SEC));
                    } else if (t > ABSORB_END_SEC) {
                        float closeK = (t - ABSORB_END_SEC) / (BEAM_OFF_SEC - ABSORB_END_SEC);
                        beamStrength = 1.0f - smooth(closeK);
                        radiusScale = Math.max(0.08f, 1.0f - closeK * 0.92f);
                    } else {
                        beamStrength = 1.0f;
                    }

                    if (beamStrength > 0.02f) {
                        float baseY = (float) (inst.origin.y - camPos.y);
                        float groundY = Mth.lerp(beamStrength, lensY, baseY + 0.025f);
                        float botR = Math.max(0.52f, inst.width * 1.32f) * radiusScale * beamStrength;
                        float topR = 0.085f * scale * Math.max(0.35f, radiusScale);

                        emitHologramBeam(lightBuf, lensX, lensY, lensZ, groundY, topR, botR,
                                inst.beamColor, coreTint, beamStrength, t);

                        float sweep = scanFront(t);
                        if (sweep > 0f && sweep < 1f) {
                            float ringY = baseY + modelLift(t, inst.height) + inst.height * sweep;
                            emitHorizontalRing(lightBuf, relX, ringY, relZ, botR * 0.82f, 0.024f,
                                    ColorUtil.withAlphaFloat(coreTint, Mth.sin(sweep * Mth.PI) * 0.82f));
                        }
                        float breakUp = dissolve(t);
                        if (breakUp > 0f && breakUp < 1f) {
                            float ringY = baseY + modelLift(t, inst.height) + inst.height * breakUp;
                            float pulse = Mth.sin(breakUp * Mth.PI);
                            emitHorizontalRing(lightBuf, relX, ringY, relZ, botR * 0.76f, 0.035f,
                                    ColorUtil.withAlphaFloat(coreTint, pulse * 0.75f));
                            emitHorizontalRing(lightBuf, relX, ringY - 0.055f, relZ, botR * 0.86f, 0.012f,
                                    ColorUtil.withAlphaFloat(inst.beamColor, pulse * 0.64f));
                        }
                    }
                }

                // Swirling dematerialized hologram cubes pulled up into the lens
                if (t >= CUBE_START_SEC && t <= BEAM_OFF_SEC) {

                    for (HoloCube cube : inst.cubes) {
                        if (t < cube.igniteTime) continue;
                        float p = (t - cube.igniteTime) / cube.absorbDur;
                        if (p >= 1.0f) continue;

                        float e = p * p * (1.25f - 0.25f * p); // accelerates toward drone
                        float cStartX = targetX + cube.x;
                        float cStartY = (float) (inst.origin.y - camPos.y) + cube.y;
                        float cStartZ = targetZ + cube.z;

                        // Helical swirl inward toward the beam axis
                        float swirlAng = cube.phase + p * cube.orbitSpeed;
                        float swirlRad = Mth.sin(p * Mth.PI) * (cube.brightCore ? 0.12f : 0.21f);
                        float cx = Mth.lerp(e, cStartX, lensX) + Mth.cos(swirlAng) * swirlRad;
                        float cy = Mth.lerp(0.28f * p + 0.72f * e, cStartY, lensY);
                        float cz = Mth.lerp(e, cStartZ, lensZ) + Mth.sin(swirlAng) * swirlRad;

                        float cScale = (1.0f - p * 0.72f) * Math.min(1.0f, (t - cube.igniteTime) * 14.0f);
                        float hs = cube.size * 0.5f * cScale;
                        if (hs <= 0.004f) continue;

                        float alpha = Mth.clamp((1.0f - Math.max(0.0f, p - 0.72f) / 0.28f) * 0.92f, 0.0f, 1.0f);
                        int col = cube.brightCore
                                ? ColorUtil.withAlphaFloat(coreTint, alpha)
                                : ColorUtil.withAlphaFloat(inst.beamColor, alpha);

                        emitCubeRotated(solidMesh, cx, cy, cz, hs, p * cube.spinSpeed + cube.phase, col);
                        drewSolids = true;
                    }
                }
            }

            if (drewSolids) {
                MeshData built = solidMesh.build();
                if (built != null) {
                    MeshDrawUtil.draw(Pipelines.TOTEM_VOXEL, built);
                }
            }
        } finally {
            allocator.discard();
        }
    }

    private static float smooth(float value) {
        float t = Math.clamp(value, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    private static float dissolve(float age) {
        return Math.clamp((age - CUBE_START_SEC) / (MODEL_END_SEC - CUBE_START_SEC), 0f, 1f);
    }

    private static float scanFront(float age) {
        return 1.14f - 1.28f * smooth((age - SWOOP_END_SEC) / (CUBE_START_SEC - SWOOP_END_SEC));
    }

    private static float modelLift(float age, float height) {
        return height * (0.06f * smooth((age - 0.22f) / 0.46f) + 0.13f * smooth(dissolve(age)));
    }

    private static PoseSnapshot suspensionPose(float age) {
        float lift = smooth((age - 0.16f) / 0.56f);
        float recoil = Mth.sin(Mth.PI * smooth(age / 0.42f));
        float spread = 0.10f + 0.34f * lift;
        return new PoseSnapshot(
                -0.12f * recoil, 0.05f * lift, 0.18f * recoil - 0.28f * lift, 0.05f * lift,
                0.13f * lift, spread, -0.23f * lift,
                0.19f * lift, -spread, -0.18f * lift,
                -0.14f * lift, 0.07f, 0.24f * lift,
                0.09f * lift, -0.07f, 0.12f * lift);
    }

    private void triggerSounds(Minecraft mc, DroneInstance inst) {
        if (!inst.sound || mc.level == null) return;
        if (!inst.playedArrival && inst.age >= SWOOP_END_SEC * 0.65f) {
            inst.playedArrival = true;
            mc.level.playLocalSound(inst.origin.x, inst.origin.y + inst.hoverY, inst.origin.z,
                    SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.72f, 1.65f, false);
        }
        if (!inst.playedDematerialize && inst.age >= CUBE_START_SEC + 0.05f) {
            inst.playedDematerialize = true;
            mc.level.playLocalSound(inst.origin.x, inst.origin.y + inst.height * 0.5, inst.origin.z,
                    SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.65f, 1.48f, false);
        }
    }

    private void emitDroneBody(BufferBuilder solid, VertexConsumer glow,
                               float cx, float cy, float cz, float s, float thrusterPower,
                               int beamColor, int coreTint, float time, float deploy, float lensDepth) {
        float charge = smooth((time - SWOOP_END_SEC) / 0.18f) * (1f - smooth((time - ABSORB_END_SEC) / 0.18f));
        float pulse = 0.5f + 0.5f * Mth.sin(time * 17f);
        int alloy = 0xFF77899D;
        // The basis includes the animated scale. All dimensions below are local.
        shell(solid,cx,cy,cz, 0,0, -.098f,.045f, .20f,.265f,.239f,.299f, 8,HULL_DARK);
        shell(solid,cx,cy,cz, 0,0, .041f,.131f, .246f,.306f,.178f,.235f, 8,HULL_WHITE);
        shell(solid,cx,cy,cz, 0,0, .130f,.164f, .140f,.211f,.104f,.169f, 8,DOME_GLASS);
        for (int i = -2; i <= 2; i++) {
            emitDroneBox(solid,cx,cy,cz, 0,.165f,i*.052f, .066f,.004f,.010f,alloy);
        }

        // Retractable projector with a bright aperture and a recessed collar.
        shell(solid,cx,cy,cz, 0,0, -.127f,-.096f, .169f,.169f,.198f,.198f, 16,alloy);
        shell(solid,cx,cy,cz, 0,0, .032f-lensDepth,-.124f, .142f,.142f,.131f,.131f, 16,DOME_GLASS);
        shell(solid,cx,cy,cz, 0,0, .012f-lensDepth,.033f-lensDepth, .117f,.117f,.144f,.144f, 16,beamColor);
        shell(solid,cx,cy,cz, 0,0, -lensDepth,.014f-lensDepth, .082f,.082f,.107f,.107f, 16,coreTint);
        if (charge > .01f) {
            transformCorner(tmpP000,cx,cy,cz,0,-lensDepth-.019f,0);
            emitHorizontalRing(glow,tmpP000.x,tmpP000.y,tmpP000.z,(.122f+pulse*.014f)*s,
                    .019f*s,ColorUtil.withAlphaFloat(coreTint,charge*.86f));
        }

        for (int side = -1; side <= 1; side += 2) {
            float x = side * (.312f + .115f*deploy);
            emitDroneBox(solid,cx,cy,cz, side*.264f,.014f,0, .113f,.038f,.094f,alloy);
            emitDroneBox(solid,cx,cy,cz, x,.018f,0, .070f,.046f,.178f,HULL_DARK);
            emitDroneBox(solid,cx,cy,cz, x,.067f,0, .057f,.013f,.129f,HULL_WHITE);
            emitDroneBox(solid,cx,cy,cz, x+side*.070f,.024f,0, .004f,.011f,.082f,COPPER);
            for (int end = -1; end <= 1; end += 2) {
                float z = end*(.163f+.048f*deploy);
                shell(solid,cx,cy,cz, x,z, -.078f,.036f, .099f,.099f,.136f,.136f, 12,HULL_DARK);
                shell(solid,cx,cy,cz, x,z, .035f,.095f, .143f,.143f,.122f,.122f, 12,HULL_WHITE);
                shell(solid,cx,cy,cz, x,z, .094f,.101f, .092f,.092f,.090f,.090f, 12,DOME_GLASS);
                shell(solid,cx,cy,cz, x,z, -.095f,-.076f, .064f,.064f,.082f,.082f, 12,beamColor);
                emitDroneBox(solid,cx,cy,cz, x,.103f,z, .031f,.005f,.031f,alloy);
                emitDroneBox(solid,cx,cy,cz, side*.064f,-.010f,end*.269f, .044f,.016f,.011f,coreTint);
                float jet = .046f + .062f*thrusterPower + .010f*Mth.sin(time*33f+side+end*2f);
                transformCorner(tmpP000,cx,cy,cz,x,-.095f,z);
                transformCorner(tmpP100,cx,cy,cz,x,-.095f-jet,z);
                emitGlowLine(glow,tmpP000.x,tmpP000.y,tmpP000.z,tmpP100.x,tmpP100.y,tmpP100.z,
                        .032f*s,ColorUtil.withAlphaFloat(coreTint,.68f));
            }
        }
    }

    // Tapered polygon with outward winding. Caps use triangles in the quad buffer.
    private void shell(BufferBuilder buf, float cx, float cy, float cz, float x, float z,
                       float bottom, float top, float bx, float bz, float tx, float tz, int sides, int color) {
        int r = (color >> 16) & 255, g = (color >> 8) & 255, b = color & 255;
        int underside = shade(0xFF000000,r,g,b,.78f);
        transformCorner(tmpP000,cx,cy,cz,x,bottom,z);
        transformCorner(tmpP010,cx,cy,cz,x,top,z);
        float step = 2f*Mth.PI/sides;
        for (int i = 0; i <= sides; i++) {
            float angle = (i-.5f)*step;
            float u = Mth.cos(angle), v = Mth.sin(angle);
            transformCorner(tmpP101,cx,cy,cz,x+bx*u,bottom,z+bz*v);
            transformCorner(tmpP111,cx,cy,cz,x+tx*u,top,z+tz*v);
            if (i > 0) {
                int face = shade(0xFF000000,r,g,b,.85f+.14f*Mth.cos(angle-.5f*step+.7f));
                emitQuad(buf,tmpP100,tmpP110,tmpP111,tmpP101,face);
                emitQuad(buf,tmpP000,tmpP100,tmpP101,tmpP000,underside);
                emitQuad(buf,tmpP010,tmpP111,tmpP110,tmpP010,color);
            }
            tmpP100.set(tmpP101);
            tmpP110.set(tmpP111);
        }
    }

    private void emitHologramBeam(VertexConsumer glow,
                                  float topX, float topY, float topZ, float groundY,
                                  float topR, float botR, int beamColor, int coreTint,
                                  float strength, float time) {
        if (topY <= groundY + 0.1f) return;

        int outerTopCol = ColorUtil.withAlphaFloat(beamColor, 0.22f * strength);
        int outerBotCol = ColorUtil.withAlphaFloat(beamColor, 0.065f * strength);
        int coreTopCol = ColorUtil.withAlphaFloat(coreTint, 0.32f * strength);
        int coreBotCol = ColorUtil.withAlphaFloat(coreTint, 0.085f * strength);

        // Outer translucent holographic cone
        for (int i = 0; i < BEAM_SEGS; i++) {
            float a0 = (i * Mth.TWO_PI) / BEAM_SEGS;
            float a1 = ((i + 1) * Mth.TWO_PI) / BEAM_SEGS;
            float ca0 = Mth.cos(a0), sa0 = Mth.sin(a0);
            float ca1 = Mth.cos(a1), sa1 = Mth.sin(a1);

            glow.addVertex(topX + ca0 * topR, topY, topZ + sa0 * topR).setColor(outerTopCol);
            glow.addVertex(topX + ca1 * topR, topY, topZ + sa1 * topR).setColor(outerTopCol);
            glow.addVertex(topX + ca1 * botR, groundY, topZ + sa1 * botR).setColor(outerBotCol);
            glow.addVertex(topX + ca0 * botR, groundY, topZ + sa0 * botR).setColor(outerBotCol);

            // Bright inner core column
            float icTop = topR * 0.42f;
            float icBot = botR * 0.30f;
            glow.addVertex(topX + ca0 * icTop, topY, topZ + sa0 * icTop).setColor(coreTopCol);
            glow.addVertex(topX + ca1 * icTop, topY, topZ + sa1 * icTop).setColor(coreTopCol);
            glow.addVertex(topX + ca1 * icBot, groundY, topZ + sa1 * icBot).setColor(coreBotCol);
            glow.addVertex(topX + ca0 * icBot, groundY, topZ + sa0 * icBot).setColor(coreBotCol);
        }

        // 8 crisp vertical rising digital scan streaks inside the cone
        int streakCol = ColorUtil.withAlphaFloat(coreTint, 0.48f * strength);
        for (int i = 0; i < 8; i++) {
            float ang = (i * Mth.TWO_PI) / 8.0f + time * 1.15f;
            float phase = (time * 1.8f + i * 0.23f) % 1.0f;
            float y0 = Mth.lerp(phase, groundY, topY - 0.12f);
            float y1 = Math.min(topY, y0 + 0.34f);
            float f0 = Mth.clamp((topY - y0) / Math.max(0.2f, topY - groundY), 0.0f, 1.0f);
            float f1 = Mth.clamp((topY - y1) / Math.max(0.2f, topY - groundY), 0.0f, 1.0f);
            float r0 = Mth.lerp(f0, topR, botR) * 0.85f;
            float r1 = Mth.lerp(f1, topR, botR) * 0.85f;
            float c = Mth.cos(ang), s = Mth.sin(ang);
            emitGlowLine(glow, topX + c * r0, y0, topZ + s * r0, topX + c * r1, y1, topZ + s * r1,
                    0.008f, streakCol);
        }

        // 3 rising horizontal holographic scan rings
        for (int r = 0; r < 3; r++) {
            float ringPhase = (time * 1.45f + r * 0.333f) % 1.0f;
            float ry = Mth.lerp(ringPhase, groundY, topY);
            float frac = 1.0f - ringPhase;
            float rr = Mth.lerp(frac, topR, botR) * 0.96f;
            float ra = strength * Mth.sin(ringPhase * Mth.PI) * 0.65f;
            if (ra > 0.02f) {
                emitHorizontalRing(glow, topX, ry, topZ, rr, 0.014f,
                        ColorUtil.withAlphaFloat(coreTint, ra));
            }
        }

        // Segmented outer dial, counter-rotating under the rising scan bands.
        for (int i = 0; i < 24; i++) {
            float angle = i * Mth.TWO_PI / 24f - time * 0.74f;
            float inner = botR * 1.10f;
            float outer = botR * (i % 6 == 0 ? 1.27f : 1.16f);
            float dx = Mth.cos(angle), dz = Mth.sin(angle);
            float w = botR * 0.018f;
            int tint = ColorUtil.withAlphaFloat(coreTint, 0.69f * strength);
            float y = groundY + 0.019f;
            glow.addVertex(topX + dx*inner - dz*w, y, topZ + dz*inner + dx*w).setColor(tint);
            glow.addVertex(topX + dx*outer - dz*w, y, topZ + dz*outer + dx*w).setColor(tint);
            glow.addVertex(topX + dx*outer + dz*w, y, topZ + dz*outer - dx*w).setColor(tint);
            glow.addVertex(topX + dx*inner + dz*w, y, topZ + dz*inner - dx*w).setColor(tint);
        }
        // Ground hologram landing disc ring
        emitHorizontalRing(glow, topX, groundY + 0.015f, topZ, botR * 1.04f, 0.045f,
                ColorUtil.withAlphaFloat(beamColor, 0.55f * strength));
    }

    private static void emitHorizontalRing(VertexConsumer buf, float cx, float cy, float cz,
                                           float r, float width, int color) {
        float inner = Math.max(0.02f, r - width * 0.5f);
        float outer = r + width * 0.5f;
        for (int i = 0; i < BEAM_SEGS; i++) {
            float a0 = (i * Mth.TWO_PI) / BEAM_SEGS;
            float a1 = ((i + 1) * Mth.TWO_PI) / BEAM_SEGS;
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1), s1 = Mth.sin(a1);
            buf.addVertex(cx + c0 * inner, cy, cz + s0 * inner).setColor(color);
            buf.addVertex(cx + c1 * inner, cy, cz + s1 * inner).setColor(color);
            buf.addVertex(cx + c1 * outer, cy, cz + s1 * outer).setColor(color);
            buf.addVertex(cx + c0 * outer, cy, cz + s0 * outer).setColor(color);
        }
    }

    private static void emitGlowLine(VertexConsumer buf, float x0, float y0, float z0,
                                     float x1, float y1, float z1, float halfThick, int color) {
        buf.addVertex(x0 - halfThick, y0, z0 - halfThick).setColor(color);
        buf.addVertex(x0 + halfThick, y0, z0 + halfThick).setColor(color);
        buf.addVertex(x1 + halfThick, y1, z1 + halfThick).setColor(color);
        buf.addVertex(x1 - halfThick, y1, z1 - halfThick).setColor(color);

        buf.addVertex(x0 - halfThick, y0, z0 + halfThick).setColor(color);
        buf.addVertex(x0 + halfThick, y0, z0 - halfThick).setColor(color);
        buf.addVertex(x1 + halfThick, y1, z1 - halfThick).setColor(color);
        buf.addVertex(x1 - halfThick, y1, z1 + halfThick).setColor(color);
    }

    private void emitDroneBox(BufferBuilder buf, float cx, float cy, float cz,
                              float ox, float oy, float oz, float hx, float hy, float hz, int color) {
        transformCorner(tmpP000, cx, cy, cz, ox - hx, oy - hy, oz - hz);
        transformCorner(tmpP100, cx, cy, cz, ox + hx, oy - hy, oz - hz);
        transformCorner(tmpP101, cx, cy, cz, ox + hx, oy - hy, oz + hz);
        transformCorner(tmpP001, cx, cy, cz, ox - hx, oy - hy, oz + hz);
        transformCorner(tmpP010, cx, cy, cz, ox - hx, oy + hy, oz - hz);
        transformCorner(tmpP110, cx, cy, cz, ox + hx, oy + hy, oz - hz);
        transformCorner(tmpP111, cx, cy, cz, ox + hx, oy + hy, oz + hz);
        transformCorner(tmpP011, cx, cy, cz, ox - hx, oy + hy, oz + hz);

        emitShadedCubeFaces(buf, color);
    }

    private void emitCubeRotated(BufferBuilder buf, float cx, float cy, float cz, float hs, float angle, int color) {
        float c = Mth.cos(angle);
        float s = Mth.sin(angle);
        setYRot(tmpP000, cx, cy - hs, cz, -hs, -hs, c, s);
        setYRot(tmpP100, cx, cy - hs, cz,  hs, -hs, c, s);
        setYRot(tmpP101, cx, cy - hs, cz,  hs,  hs, c, s);
        setYRot(tmpP001, cx, cy - hs, cz, -hs,  hs, c, s);
        setYRot(tmpP010, cx, cy + hs, cz, -hs, -hs, c, s);
        setYRot(tmpP110, cx, cy + hs, cz,  hs, -hs, c, s);
        setYRot(tmpP111, cx, cy + hs, cz,  hs,  hs, c, s);
        setYRot(tmpP011, cx, cy + hs, cz, -hs,  hs, c, s);

        emitShadedCubeFaces(buf, color);
    }

    private static void setYRot(Vector3f out, float cx, float y, float cz, float lx, float lz, float c, float s) {
        out.set(cx + lx * c - lz * s, y, cz + lx * s + lz * c);
    }

    private void transformCorner(Vector3f out, float cx, float cy, float cz, float lx, float ly, float lz) {
        out.set(lx, ly, lz).mul(droneBasis).add(cx, cy, cz);
    }

    private void emitShadedCubeFaces(BufferBuilder buf, int color) {
        int a = color & 0xFF000000;
        int r = (color >>> 16) & 0xFF;
        int g = (color >>> 8) & 0xFF;
        int b = color & 0xFF;

        int topCol = shade(a, r, g, b, 1.04f);
        int botCol = shade(a, r, g, b, 0.72f);
        int sideZ = shade(a, r, g, b, 0.92f);
        int sideX = shade(a, r, g, b, 0.82f);

        // CCW outward faces
        emitQuad(buf, tmpP011, tmpP111, tmpP110, tmpP010, topCol); // +Y
        emitQuad(buf, tmpP000, tmpP100, tmpP101, tmpP001, botCol); // -Y
        emitQuad(buf, tmpP001, tmpP101, tmpP111, tmpP011, sideZ);  // +Z
        emitQuad(buf, tmpP100, tmpP000, tmpP010, tmpP110, sideZ);  // -Z
        emitQuad(buf, tmpP101, tmpP100, tmpP110, tmpP111, sideX);  // +X
        emitQuad(buf, tmpP000, tmpP001, tmpP011, tmpP010, sideX);  // -X
    }

    private static int shade(int alphaMask, int r, int g, int b, float mul) {
        int nr = Math.min(255, Math.round(r * mul));
        int ng = Math.min(255, Math.round(g * mul));
        int nb = Math.min(255, Math.round(b * mul));
        return alphaMask | (nr << 16) | (ng << 8) | nb;
    }

    private static void emitQuad(BufferBuilder buf, Vector3f a, Vector3f b, Vector3f c, Vector3f d, int color) {
        buf.addVertex(a.x, a.y, a.z).setColor(color);
        buf.addVertex(b.x, b.y, b.z).setColor(color);
        buf.addVertex(c.x, c.y, c.z).setColor(color);
        buf.addVertex(d.x, d.y, d.z).setColor(color);
    }

    private static float easeOutCubic(float k) {
        float inv = 1.0f - Mth.clamp(k, 0.0f, 1.0f);
        return 1.0f - inv * inv * inv;
    }

    private static float easeOutQuart(float k) {
        float inv = 1.0f - Mth.clamp(k, 0.0f, 1.0f);
        float inv2 = inv * inv;
        return 1.0f - inv2 * inv2;
    }

    private record PoseSnapshot(
            float bodyPitch, float waistBend,
            float headPitch, float headRoll,
            float rArmPitch, float rArmRoll, float rElbow,
            float lArmPitch, float lArmRoll, float lElbow,
            float rLegPitch, float rLegRoll, float rKnee,
            float lLegPitch, float lLegRoll, float lKnee
    ) {}

    private static final class DroneInstance {
        final Vec3 origin;
        final float height;
        final float width;
        final float hoverY;
        final float approachAngle;
        final float departAngle;
        final float bodyYawDeg;
        final EntityRenderState model;
        final boolean sound;
        final int beamColor;
        final List<HoloCube> cubes;
        float age = 0.0f;
        boolean playedArrival = false;
        boolean playedDematerialize = false;

        DroneInstance(Vec3 origin, float height, float width, float hoverY,
                      float approachAngle, float departAngle, float bodyYawDeg,
                      EntityRenderState model, boolean sound, int beamColor, List<HoloCube> cubes) {
            this.origin = origin;
            this.height = height;
            this.width = width;
            this.hoverY = hoverY;
            this.approachAngle = approachAngle;
            this.departAngle = departAngle;
            this.bodyYawDeg = bodyYawDeg;
            this.model = model;
            this.sound = sound;
            this.beamColor = beamColor;
            this.cubes = cubes;
        }
    }

    private static final class HoloCube {
        final float x, y, z;
        final float size;
        final float igniteTime;
        final float absorbDur;
        final float orbitSpeed;
        final float spinSpeed;
        final float phase;
        final boolean brightCore;

        HoloCube(float x, float y, float z, float size, float igniteTime, float absorbDur,
                 float orbitSpeed, float spinSpeed, float phase, boolean brightCore) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.size = size;
            this.igniteTime = igniteTime;
            this.absorbDur = absorbDur;
            this.orbitSpeed = orbitSpeed;
            this.spinSpeed = spinSpeed;
            this.phase = phase;
            this.brightCore = brightCore;
        }
    }
}
