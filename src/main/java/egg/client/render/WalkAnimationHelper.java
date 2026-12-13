package egg.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import egg.client.module.ModuleManager;
import egg.client.module.misc.Fun;
import egg.client.module.render.KillEffect;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.Pose;

public final class WalkAnimationHelper {
    private static final float LEG_JOINT_Y = 6.0f;
    private static final float ARM_JOINT_Y = 4.0f;
    private static final float BODY_JOINT_Y = 6.0f;

    private static final Map<Integer, MotionTrack> TRACKS = new ConcurrentHashMap<>();
    private static int trackCleanupCounter = 0;

    private WalkAnimationHelper() {
    }

    private static final class MotionTrack {
        long lastNanos;
        float prevBodyYaw;
        float prevHeadYaw;
        float bodyYawRate;
        float headYawRate;
        float turnActivity;
        float turnPhase;
        float bodyYawDelta;
        float sprintBlend;
        float airBlend;
        float velY;
        float minAirVelY;
        float landImpact;
        boolean wasAirborne;
        float prevSwing;
        int attackCombo;
    }

    public static void updateRenderState(Avatar entity, AvatarRenderState state, float tickDelta, boolean running) {
        if (entity == null || !(state instanceof BendsRenderState bs)) {
            return;
        }
        Fun fun = Fun.getInstance();
        if (fun == null || !fun.isBendsEnabled()) {
            return;
        }

        long now = System.nanoTime();
        MotionTrack t = TRACKS.get(entity.getId());
        float bodyYaw = Mth.rotLerp(tickDelta, entity.yBodyRotO, entity.yBodyRot);
        float headYaw = Mth.rotLerp(tickDelta, entity.yHeadRotO, entity.yHeadRot);

        if (t == null) {
            t = new MotionTrack();
            t.lastNanos = now;
            t.prevBodyYaw = bodyYaw;
            t.prevHeadYaw = headYaw;
            t.wasAirborne = !entity.onGround();
            TRACKS.put(entity.getId(), t);
        }

        float dt = (now - t.lastNanos) / 1_000_000_000.0f;
        if (dt <= 0.0001f || dt > 0.25f) {
            dt = 0.016f;
        }
        t.lastNanos = now;

        float dBody = Mth.wrapDegrees(bodyYaw - t.prevBodyYaw);
        float dHead = Mth.wrapDegrees(headYaw - t.prevHeadYaw);
        t.prevBodyYaw = bodyYaw;
        t.prevHeadYaw = headYaw;

        float instantBodyRate = dBody / dt;
        float instantHeadRate = dHead / dt;
        t.bodyYawRate = expLerp(t.bodyYawRate, instantBodyRate, dt * 14.0f);
        t.headYawRate = expLerp(t.headYawRate, instantHeadRate, dt * 16.0f);
        t.bodyYawDelta = expLerp(t.bodyYawDelta, Mth.clamp(t.bodyYawRate / 220.0f, -1.0f, 1.0f), dt * 12.0f);

        boolean grounded = entity.onGround() && !state.isVisuallySwimming && !state.isFallFlying && !state.isPassenger && !state.isAutoSpinAttack;
        float standingFactor = Mth.clamp(1.0f - (state.walkAnimationSpeed - 0.06f) / 0.26f, 0.0f, 1.0f);
        float headBodyOffset = Math.abs(Mth.wrapDegrees(headYaw - bodyYaw));
        float headAssist = Math.abs(t.headYawRate) / 260.0f * Mth.clamp((headBodyOffset - 10.0f) / 20.0f, 0.20f, 1.0f);
        float turnIntensity = Mth.clamp(Math.abs(t.bodyYawRate) / 120.0f + headAssist, 0.0f, 1.35f);
        float targetTurn = grounded ? Mth.clamp(turnIntensity * standingFactor, 0.0f, 1.0f) : 0.0f;

        float turnSmoothing = targetTurn > t.turnActivity ? dt * 14.0f : dt * 7.0f;
        t.turnActivity = expLerp(t.turnActivity, targetTurn, turnSmoothing);
        if (t.turnActivity > 0.015f) {
            float dir = Math.abs(t.bodyYawRate) > 8.0f ? Math.signum(t.bodyYawRate) : Math.signum(t.headYawRate);
            if (dir == 0.0f) dir = 1.0f;
            t.turnPhase += dt * (4.8f + 9.2f * Math.min(turnIntensity, 1.2f)) * dir;
        }

        boolean sprinting = (running || entity.isSprinting()) && state.walkAnimationSpeed > 0.22f && !state.isCrouching;
        t.sprintBlend = expLerp(t.sprintBlend, sprinting ? 1.0f : 0.0f, dt * 10.0f);

        boolean airborne = !entity.onGround() && !state.isVisuallySwimming && !state.isFallFlying && !state.isPassenger && !state.isAutoSpinAttack;
        float vy = (float) entity.getDeltaMovement().y;
        if (Math.abs(vy) < 0.001f && airborne) {
            vy = (float) (entity.getY() - entity.yo);
        }
        t.velY = expLerp(t.velY, vy, dt * 16.0f);
        t.airBlend = expLerp(t.airBlend, airborne ? 1.0f : 0.0f, dt * (airborne ? 13.0f : 18.0f));

        if (airborne) {
            t.minAirVelY = Math.min(t.minAirVelY, vy);
        } else {
            if (t.wasAirborne && t.minAirVelY < -0.14f) {
                t.landImpact = Math.max(t.landImpact, Mth.clamp((-t.minAirVelY - 0.12f) * 1.85f, 0.22f, 1.0f));
            }
            t.minAirVelY = 0.0f;
        }
        t.wasAirborne = airborne;
        t.landImpact = Math.max(0.0f, t.landImpact - dt * 4.2f);

        if (state.swingAnimation > 0.0f && t.prevSwing <= 0.001f) {
            t.attackCombo = (t.attackCombo + 1) % 3;
        }
        t.prevSwing = state.swingAnimation;

        bs.egg$setSprintBlend(t.sprintBlend);
        bs.egg$setAirBlend(t.airBlend);
        bs.egg$setVerticalVel(t.velY);
        bs.egg$setLandImpact(t.landImpact);
        bs.egg$setTurnStepPhase(t.turnPhase);
        bs.egg$setTurnStepActivity(t.turnActivity);
        bs.egg$setBodyYawDelta(t.bodyYawDelta);
        bs.egg$setAttackCombo(t.attackCombo);

        if ((++trackCleanupCounter & 127) == 0 && TRACKS.size() > 32) {
            Iterator<Map.Entry<Integer, MotionTrack>> it = TRACKS.entrySet().iterator();
            while (it.hasNext()) {
                if (now - it.next().getValue().lastNanos > 10_000_000_000L) {
                    it.remove();
                }
            }
        }
    }

    private static float expLerp(float current, float target, float factor) {
        return Mth.lerp(Mth.clamp(factor, 0.0f, 1.0f), current, target);
    }

    public static void clearBends(HumanoidModel<?> model) {
        setBend(model.head, 0.0f, 0.0f, 0.0f);
        setBend(model.hat, 0.0f, 0.0f, 0.0f);
        setBend(model.body, 0.0f, BODY_JOINT_Y, 0.0f);
        setBend(model.rightArm, 0.0f, ARM_JOINT_Y, 0.0f);
        setBend(model.leftArm, 0.0f, ARM_JOINT_Y, 0.0f);
        setBend(model.rightLeg, 0.0f, LEG_JOINT_Y, 0.0f);
        setBend(model.leftLeg, 0.0f, LEG_JOINT_Y, 0.0f);
        if (model instanceof PlayerModel pm) {
            setBend(pm.jacket, 0.0f, BODY_JOINT_Y, 0.0f);
            setBend(pm.rightSleeve, 0.0f, ARM_JOINT_Y, 0.0f);
            setBend(pm.leftSleeve, 0.0f, ARM_JOINT_Y, 0.0f);
            setBend(pm.rightPants, 0.0f, LEG_JOINT_Y, 0.0f);
            setBend(pm.leftPants, 0.0f, LEG_JOINT_Y, 0.0f);
        }
    }

    public static void applyBiped(HumanoidRenderState state, HumanoidModel<?> model) {
        if (!(state instanceof AvatarRenderState)) return;
        Fun fun = ModuleManager.getInstance().getModule(Fun.class);
        if (fun == null || !fun.isBendsEnabled()) return;
        if (KillEffect.isRenderingShahed(state) || KillEffect.isRenderingCrystalImpale(state)
                || KillEffect.isRenderingKillModel(state) || KillEffect.isRenderingAscension(state)
                || egg.client.render.world.TotemSoulRenderer.isRenderingSoul(state)) return;
        if (state instanceof BedrockRunState running && running.egg$isBedrockRunning()) return;
        if (state.isFallFlying || state.isPassenger || state.isAutoSpinAttack || state.bedOrientation != null) {
            return;
        }
        if (state.pose != Pose.STANDING && state.pose != Pose.CROUCHING && state.pose != Pose.SWIMMING) {
            return;
        }

        boolean moBends = fun.isMoBends();
        boolean turnStepEnabled = fun.isTurnStep();
        boolean airAndLandEnabled = fun.isAirAndLand();

        float sprintBlend = 0.0f;
        float airBlend = 0.0f;
        float velY = 0.0f;
        float landImpact = 0.0f;
        float turnPhase = 0.0f;
        float turnActivity = 0.0f;
        float bodyYawDelta = 0.0f;
        int attackCombo = 0;

        if (state instanceof BendsRenderState bs) {
            sprintBlend = bs.egg$getSprintBlend();
            airBlend = airAndLandEnabled ? bs.egg$getAirBlend() : 0.0f;
            velY = bs.egg$getVerticalVel();
            landImpact = airAndLandEnabled ? bs.egg$getLandImpact() : 0.0f;
            turnPhase = bs.egg$getTurnStepPhase();
            turnActivity = turnStepEnabled ? bs.egg$getTurnStepActivity() : 0.0f;
            bodyYawDelta = bs.egg$getBodyYawDelta();
            attackCombo = bs.egg$getAttackCombo();
        }

        if (state.isVisuallySwimming || state.pose == Pose.SWIMMING) {
            applySwimmingPose(state, model, moBends);
            return;
        }

        if (state.isCrouching || state.pose == Pose.CROUCHING) {
            applySneakingPose(state, model, fun, moBends, turnPhase, turnActivity);
            return;
        }

        applyStandingAndLocomotion(
                state, model, fun, moBends,
                sprintBlend, airBlend, velY, landImpact,
                turnPhase, turnActivity, bodyYawDelta, attackCombo
        );
    }

    private static void applyStandingAndLocomotion(
            HumanoidRenderState state, HumanoidModel<?> model, Fun fun, boolean moBends,
            float sprintBlend, float airBlend, float velY, float landImpact,
            float turnPhase, float turnActivity, float bodyYawDelta, int attackCombo) {

        float rawAmp = Mth.clamp(state.walkAnimationSpeed, 0.0f, 1.4f);
        float move = Mth.clamp(rawAmp * 1.15f, 0.0f, 1.0f);
        float phase = state.walkAnimationPos * 0.6662f;

        float cosR = Mth.cos(phase);
        float sinR = Mth.sin(phase);
        float cosL = -cosR;
        float sinL = -sinR;

        float groundWeight = 1.0f - airBlend;
        float idleWeight = Mth.clamp(1.0f - move * 1.35f, 0.0f, 1.0f) * groundWeight;

        // Torso lean & waist flex: Mo' Bends has punchier sprint lean; Lively Bends adds turn banking
        float walkLean = moBends ? 0.16f : 0.14f;
        float sprintLean = moBends ? 0.40f : 0.33f;
        float baseLean = Mth.lerp(sprintBlend, walkLean, sprintLean) * move;
        float landSquat = landImpact * (moBends ? 0.34f : 0.40f) * groundWeight;
        float airPitchOffset = airBlend * (velY > 0.0f ? -0.05f : 0.14f);
        float lean = baseLean + landSquat + airPitchOffset;

        float waistBend = Mth.lerp(sprintBlend, 0.04f, moBends ? 0.15f : 0.11f) * move + landImpact * 0.16f * groundWeight;

        // Breathing & weight shift when idle
        float breath = Mth.sin(state.ageInTicks * (moBends ? 0.075f : 0.065f));
        float weightShift = Mth.sin(state.ageInTicks * 0.042f) * (moBends ? 0.18f : 0.32f) * idleWeight * (1.0f - turnActivity * 0.85f);

        float walkBob = Math.abs(sinR) * Mth.lerp(sprintBlend, 0.65f, moBends ? 1.15f : 0.95f) * move * groundWeight;
        float idleBob = (breath * 0.16f) * idleWeight;
        float turnSin = Mth.sin(turnPhase);
        float turnBob = Math.abs(turnSin) * 0.38f * turnActivity * idleWeight;
        float bob = walkBob + idleBob + turnBob;

        // Torso twist & banking
        float lookAssist = (!moBends ? Mth.clamp(state.yRot * 0.017453292f * 0.16f, -0.18f, 0.18f) : 0.0f) * idleWeight;
        float torsoTwist = -cosR * Mth.lerp(sprintBlend, 0.12f, moBends ? 0.24f : 0.19f) * move + lookAssist;
        float bankRoll = (!moBends ? bodyYawDelta * 0.18f * (0.25f + 0.75f * move) : bodyYawDelta * 0.08f * sprintBlend);
        float torsoRoll = -sinR * 0.04f * move + bankRoll + weightShift * 0.07f;

        // Leg kinematics: walk/sprint + turn-in-place step + idle stance + jump/fall + land squash
        float liftR = Math.max(0.0f, -sinR);
        float stanceR = Math.max(0.0f, sinR);
        float liftL = Math.max(0.0f, -sinL);
        float stanceL = Math.max(0.0f, sinL);

        float thighScale = Mth.lerp(sprintBlend, moBends ? 1.02f : 0.96f, moBends ? 1.24f : 1.16f);
        float kneeDrive = Mth.lerp(sprintBlend, moBends ? 1.06f : 0.95f, moBends ? 1.38f : 1.26f);

        float walkThighR = (cosR * thighScale - liftR * 0.42f) * move;
        float walkKneeR = (0.10f + kneeDrive * liftR + 0.18f * stanceR) * move;

        float walkThighL = (cosL * thighScale - liftL * 0.42f) * move;
        float walkKneeL = (0.10f + kneeDrive * liftL + 0.18f * stanceL) * move;

        // Idle heroic / relaxed stance
        float idleThighR = (moBends ? -0.09f : -0.11f + breath * 0.015f) * idleWeight;
        float idleThighL = (moBends ? 0.08f : 0.09f - breath * 0.015f) * idleWeight;
        float idleKneeR = (moBends ? 0.18f : 0.16f) * idleWeight;
        float idleKneeL = (moBends ? 0.14f : 0.12f) * idleWeight;

        // Turn-in-place alternating small steps when rotating camera while standing
        float stepLiftR = Math.max(0.0f, turnSin);
        float stepLiftL = Math.max(0.0f, -turnSin);
        float turnAmp = turnActivity * idleWeight;
        float turnThighR = (-0.40f * stepLiftR + 0.12f * stepLiftL) * turnAmp;
        float turnThighL = (-0.40f * stepLiftL + 0.12f * stepLiftR) * turnAmp;
        float turnKneeR = (0.76f * stepLiftR + 0.16f * stepLiftL) * turnAmp;
        float turnKneeL = (0.76f * stepLiftL + 0.16f * stepLiftR) * turnAmp;
        float turnYawBias = bodyYawDelta * 0.24f * turnAmp;

        // Air / Jump / Fall pose
        float riseFactor = Mth.clamp((velY + 0.05f) * 2.8f, 0.0f, 1.0f);
        float airThighR = Mth.lerp(0.18f, -0.78f, riseFactor) * airBlend;
        float airThighL = Mth.lerp(-0.26f, 0.24f, riseFactor) * airBlend;
        float airKneeR = Mth.lerp(0.62f, 1.24f, riseFactor) * airBlend;
        float airKneeL = Mth.lerp(0.74f, 0.56f, riseFactor) * airBlend;

        // Landing absorption bend
        float landThigh = -0.58f * landImpact * groundWeight;
        float landKnee = 1.12f * landImpact * groundWeight;

        float thighPitchR = walkThighR * groundWeight + idleThighR + turnThighR + airThighR + landThigh;
        float thighPitchL = walkThighL * groundWeight + idleThighL + turnThighL + airThighL + landThigh;
        float kneeR = Mth.clamp(walkKneeR * groundWeight + idleKneeR + turnKneeR + airKneeR + landKnee, 0.0f, 1.72f);
        float kneeL = Mth.clamp(walkKneeL * groundWeight + idleKneeL + turnKneeL + airKneeL + landKnee, 0.0f, 1.72f);

        // Keep feet planted cleanly on ground when knees/hips compress (squat/land/idle bend)
        float dropR = 6.0f * Mth.cos(thighPitchR) + 6.0f * Mth.cos(thighPitchR + kneeR);
        float dropL = 6.0f * Mth.cos(thighPitchL) + 6.0f * Mth.cos(thighPitchL + kneeL);
        float lowestReach = Math.max(dropR, dropL);
        float groundShift = Math.max(0.0f, 12.0f - lowestReach) * groundWeight;

        float torsoY = bob + groundShift;
        model.body.xRot = lean;
        model.body.yRot = torsoTwist;
        model.body.zRot = torsoRoll;
        model.body.x = weightShift;
        model.body.y = torsoY;
        model.body.z = 0.0f;
        setBend(model.body, waistBend, BODY_JOINT_Y, 0.0f);

        model.head.x = weightShift;
        model.head.y = torsoY;
        model.head.z = 0.0f;
        model.head.xRot += lean * 0.22f + breath * 0.015f * idleWeight;

        // Align hip sockets to bottom of leaned + waist-bent torso
        float hipZ = 6.0f * Mth.sin(lean) + 5.6f * Mth.sin(lean + waistBend);
        float hipY = 6.0f * Mth.cos(lean) + 6.0f * Mth.cos(lean + waistBend) + torsoY;
        float yawOffsetX = Mth.sin(torsoTwist) * 1.6f;

        float legSpread = (moBends ? 0.055f : 0.045f) + 0.08f * airBlend + 0.04f * landImpact;
        model.rightLeg.xRot = thighPitchR;
        model.rightLeg.yRot = -torsoTwist * 0.45f + (moBends ? 0.05f : 0.07f) * idleWeight + turnYawBias;
        model.rightLeg.zRot = legSpread;
        model.rightLeg.x = -1.9f + weightShift * 0.45f;
        model.rightLeg.y = hipY - liftR * 0.65f * move * groundWeight - stepLiftR * 0.85f * turnAmp;
        model.rightLeg.z = hipZ - yawOffsetX + (moBends ? -0.25f : -0.35f) * idleWeight;

        model.leftLeg.xRot = thighPitchL;
        model.leftLeg.yRot = -torsoTwist * 0.45f - (moBends ? 0.05f : 0.07f) * idleWeight + turnYawBias;
        model.leftLeg.zRot = -legSpread;
        model.leftLeg.x = 1.9f + weightShift * 0.45f;
        model.leftLeg.y = hipY - liftL * 0.65f * move * groundWeight - stepLiftL * 0.85f * turnAmp;
        model.leftLeg.z = hipZ + yawOffsetX + (moBends ? 0.25f : 0.35f) * idleWeight;

        setBend(model.rightLeg, kneeR, LEG_JOINT_Y, 0.0f);
        setBend(model.leftLeg, kneeL, LEG_JOINT_Y, 0.0f);

        // Arms
        if (!shouldYieldArmsToRaisedArms(state, fun)) {
            applyStandingArms(
                    state, model, moBends,
                    move, sprintBlend, airBlend, velY, landImpact,
                    groundWeight, idleWeight, turnAmp, stepLiftR, stepLiftL,
                    torsoY, torsoTwist, weightShift, yawOffsetX, breath, attackCombo
            );
        } else {
            model.rightArm.y = 2.0f + torsoY;
            model.leftArm.y = 2.0f + torsoY;
        }
    }

    private static void applyStandingArms(
            HumanoidRenderState state, HumanoidModel<?> model, boolean moBends,
            float move, float sprintBlend, float airBlend, float velY, float landImpact,
            float groundWeight, float idleWeight, float turnAmp, float stepLiftR, float stepLiftL,
            float torsoY, float torsoTwist, float weightShift, float yawOffsetX, float breath, int attackCombo) {

        float phase = state.walkAnimationPos * 0.6662f;
        float cosR = Mth.cos(phase);
        float cosL = -cosR;

        float armSwingAmp = Mth.lerp(sprintBlend, moBends ? 0.90f : 0.82f, moBends ? 1.15f : 1.05f);
        float elbowIdle = moBends ? 0.34f : 0.24f;
        float elbowSprint = moBends ? 1.15f : 1.05f;

        boolean busyRight = isArmPoseOverridden(state, true);
        boolean busyLeft = isArmPoseOverridden(state, false);
        boolean swingingRight = state.swingAnimation > 0.0f && state.mainArm == HumanoidArm.RIGHT && !busyRight;
        boolean swingingLeft = state.swingAnimation > 0.0f && state.mainArm == HumanoidArm.LEFT && !busyLeft;

        // Right arm
        model.rightArm.x = -5.0f + weightShift;
        model.rightArm.y = 2.0f + torsoY;
        model.rightArm.z = yawOffsetX;
        if (!busyRight) {
            if (swingingRight) {
                applyAttackSwingArm(state, model.rightArm, model.body, true, attackCombo, torsoTwist, moBends);
            } else {
                float fwdR = Math.max(0.0f, -cosL);
                float walkArmR = (cosL * armSwingAmp - fwdR * 0.22f) * move * groundWeight;
                float idleArmR = (breath * 0.03f + 0.04f) * idleWeight + stepLiftL * 0.14f * turnAmp;
                float airArmR = Mth.lerp(-0.45f, -0.95f, Mth.clamp((velY + 0.1f) * 2.5f, 0.0f, 1.0f)) * airBlend;
                float landArmR = 0.22f * landImpact * groundWeight;

                model.rightArm.xRot = walkArmR + idleArmR + airArmR + landArmR;
                model.rightArm.yRot = torsoTwist * 0.65f - 0.16f * sprintBlend * move;
                model.rightArm.zRot = 0.09f + 0.07f * move + 0.32f * airBlend + breath * 0.02f * idleWeight;

                float elbowR = elbowIdle * (1.0f - move * 0.4f)
                        + (0.28f + elbowSprint * fwdR) * move * groundWeight
                        + 0.48f * sprintBlend * move * groundWeight
                        + 0.42f * airBlend + 0.30f * landImpact * groundWeight;
                setBend(model.rightArm, -Mth.clamp(elbowR, 0.08f, 1.65f), ARM_JOINT_Y, 0.0f);
            }
        } else {
            setBend(model.rightArm, 0.0f, ARM_JOINT_Y, 0.0f);
        }

        // Left arm
        model.leftArm.x = 5.0f + weightShift;
        model.leftArm.y = 2.0f + torsoY;
        model.leftArm.z = -yawOffsetX;
        if (!busyLeft) {
            if (swingingLeft) {
                applyAttackSwingArm(state, model.leftArm, model.body, false, attackCombo, torsoTwist, moBends);
            } else {
                float fwdL = Math.max(0.0f, -cosR);
                float walkArmL = (cosR * armSwingAmp - fwdL * 0.22f) * move * groundWeight;
                float idleArmL = (-breath * 0.03f - 0.03f) * idleWeight + stepLiftR * 0.14f * turnAmp;
                float airArmL = Mth.lerp(-0.35f, -0.75f, Mth.clamp((velY + 0.1f) * 2.5f, 0.0f, 1.0f)) * airBlend;
                float landArmL = 0.22f * landImpact * groundWeight;

                model.leftArm.xRot = walkArmL + idleArmL + airArmL + landArmL;
                model.leftArm.yRot = torsoTwist * 0.65f + 0.16f * sprintBlend * move;
                model.leftArm.zRot = -0.09f - 0.07f * move - 0.32f * airBlend - breath * 0.02f * idleWeight;

                float elbowL = elbowIdle * (1.0f - move * 0.4f)
                        + (0.28f + elbowSprint * fwdL) * move * groundWeight
                        + 0.48f * sprintBlend * move * groundWeight
                        + 0.42f * airBlend + 0.30f * landImpact * groundWeight;
                setBend(model.leftArm, -Mth.clamp(elbowL, 0.08f, 1.65f), ARM_JOINT_Y, 0.0f);
            }
        } else {
            setBend(model.leftArm, 0.0f, ARM_JOINT_Y, 0.0f);
        }
    }

    private static void applyAttackSwingArm(
            HumanoidRenderState state, ModelPart arm, ModelPart body, boolean right,
            int combo, float baseTorsoTwist, boolean moBends) {
        float s = state.swingAnimation;
        float arc = Mth.sin(s * Mth.PI);
        float side = right ? 1.0f : -1.0f;

        float windup = s < 0.28f ? -Mth.sin((s / 0.28f) * Mth.PI * 0.5f) : 0.0f;
        float slash = Mth.sin(Mth.clamp((s - 0.15f) / 0.85f, 0.0f, 1.0f) * Mth.PI);

        if (combo == 1) {
            // Horizontal cross slash
            arm.xRot = -1.25f * arc + windup * 0.4f;
            arm.yRot = side * (0.55f - 1.35f * slash);
            arm.zRot = side * (0.55f * arc);
        } else if (combo == 2) {
            // Overhead cleave
            arm.xRot = -1.95f * Math.max(0.0f, 1.0f - s * 1.4f) + 0.45f * slash;
            arm.yRot = side * (0.15f - 0.35f * slash);
            arm.zRot = side * 0.18f;
        } else {
            // Classic diagonal slash
            arm.xRot = -1.55f * arc + windup * 0.35f;
            arm.yRot = side * (0.35f - 0.95f * slash);
            arm.zRot = side * (0.32f * arc);
        }

        body.yRot = baseTorsoTwist + side * (-0.28f * slash + 0.18f * arc);
        float elbow = (moBends ? 0.55f : 0.48f) - 0.25f * slash;
        setBend(arm, -Mth.clamp(elbow, 0.15f, 1.15f), ARM_JOINT_Y, 0.0f);
    }

    private static void applySneakingPose(
            HumanoidRenderState state, HumanoidModel<?> model, Fun fun, boolean moBends,
            float turnPhase, float turnActivity) {
        float move = Mth.clamp(state.walkAnimationSpeed * 1.25f, 0.0f, 1.0f);
        float phase = state.walkAnimationPos * 0.6662f;
        float cosR = Mth.cos(phase);
        float sinR = Mth.sin(phase);
        float cosL = -cosR;
        float sinL = -sinR;

        float lean = moBends ? 0.52f : 0.46f;
        float waistBend = 0.20f;
        float bob = Math.abs(sinR) * 0.55f * move;

        float thighR = -0.52f + cosR * 0.68f * move;
        float thighL = -0.52f + cosL * 0.68f * move;
        float kneeR = Mth.clamp(0.98f + Math.max(0.0f, -sinR) * 0.48f * move, 0.6f, 1.65f);
        float kneeL = Mth.clamp(0.98f + Math.max(0.0f, -sinL) * 0.48f * move, 0.6f, 1.65f);

        if (fun.isTurnStep() && turnActivity > 0.01f && move < 0.2f) {
            float ts = Mth.sin(turnPhase);
            thighR -= 0.22f * Math.max(0.0f, ts) * turnActivity;
            thighL -= 0.22f * Math.max(0.0f, -ts) * turnActivity;
            kneeR += 0.30f * Math.max(0.0f, ts) * turnActivity;
            kneeL += 0.30f * Math.max(0.0f, -ts) * turnActivity;
        }

        float dropR = 6.0f * Mth.cos(thighR) + 6.0f * Mth.cos(thighR + kneeR);
        float dropL = 6.0f * Mth.cos(thighL) + 6.0f * Mth.cos(thighL + kneeL);
        float groundShift = Math.max(0.0f, 12.0f - Math.max(dropR, dropL));
        float torsoY = 1.6f + bob + groundShift * 0.72f;

        model.body.xRot = lean;
        model.body.yRot = -cosR * 0.09f * move;
        model.body.zRot = 0.0f;
        model.body.y = torsoY;
        model.body.z = 0.0f;
        setBend(model.body, waistBend, BODY_JOINT_Y, 0.0f);

        model.head.y = torsoY + 0.6f;
        model.head.z = 0.0f;

        float hipZ = 6.0f * Mth.sin(lean) + 5.6f * Mth.sin(lean + waistBend);
        float hipY = 6.0f * Mth.cos(lean) + 6.0f * Mth.cos(lean + waistBend) + torsoY;

        model.rightLeg.xRot = thighR;
        model.rightLeg.yRot = 0.06f;
        model.rightLeg.zRot = 0.08f;
        model.rightLeg.x = -2.0f;
        model.rightLeg.y = hipY;
        model.rightLeg.z = hipZ;

        model.leftLeg.xRot = thighL;
        model.leftLeg.yRot = -0.06f;
        model.leftLeg.zRot = -0.08f;
        model.leftLeg.x = 2.0f;
        model.leftLeg.y = hipY;
        model.leftLeg.z = hipZ;

        setBend(model.rightLeg, kneeR, LEG_JOINT_Y, 0.0f);
        setBend(model.leftLeg, kneeL, LEG_JOINT_Y, 0.0f);

        if (!shouldYieldArmsToRaisedArms(state, fun)) {
            if (!isArmPoseOverridden(state, true)) {
                model.rightArm.xRot = -0.25f + cosL * 0.55f * move;
                model.rightArm.zRot = 0.14f;
                model.rightArm.y = 2.0f + torsoY;
                setBend(model.rightArm, -0.72f, ARM_JOINT_Y, 0.0f);
            }
            if (!isArmPoseOverridden(state, false)) {
                model.leftArm.xRot = -0.25f + cosR * 0.55f * move;
                model.leftArm.zRot = -0.14f;
                model.leftArm.y = 2.0f + torsoY;
                setBend(model.leftArm, -0.72f, ARM_JOINT_Y, 0.0f);
            }
        }
    }

    private static void applySwimmingPose(HumanoidRenderState state, HumanoidModel<?> model, boolean moBends) {
        float t = state.ageInTicks * 0.28f;
        float kickR = Mth.sin(t);
        float kickL = -kickR;
        float lean = Mth.clamp(state.swimAmount, 0.0f, 1.0f);

        float kneeR = Mth.clamp(0.32f + Math.max(0.0f, kickR) * (moBends ? 0.65f : 0.55f), 0.05f, 1.25f) * lean;
        float kneeL = Mth.clamp(0.32f + Math.max(0.0f, kickL) * (moBends ? 0.65f : 0.55f), 0.05f, 1.25f) * lean;
        setBend(model.rightLeg, kneeR, LEG_JOINT_Y, 0.0f);
        setBend(model.leftLeg, kneeL, LEG_JOINT_Y, 0.0f);

        float elbowR = Mth.clamp((0.35f + 0.50f * Math.max(0.0f, -kickL)) * lean, 0.0f, 1.15f);
        float elbowL = Mth.clamp((0.35f + 0.50f * Math.max(0.0f, -kickR)) * lean, 0.0f, 1.15f);
        if (!isArmPoseOverridden(state, true)) {
            setBend(model.rightArm, -elbowR, ARM_JOINT_Y, 0.0f);
        }
        if (!isArmPoseOverridden(state, false)) {
            setBend(model.leftArm, -elbowL, ARM_JOINT_Y, 0.0f);
        }
    }

    private static boolean shouldYieldArmsToRaisedArms(HumanoidRenderState state, Fun fun) {
        if (!fun.isRaisedArms()) return false;
        Minecraft mc = Minecraft.getInstance();
        boolean isSelf = (mc != null && mc.player != null && (state instanceof AvatarRenderState ps && (ps.id == mc.player.getId() || ps.id <= 0)));
        boolean isAlone = (mc != null && mc.level != null && mc.level.players().size() <= 1);
        return !isSelf || isAlone;
    }

    private static boolean isArmPoseOverridden(HumanoidRenderState state, boolean right) {
        HumanoidModel.ArmPose pose = right ? state.rightArmPose : state.leftArmPose;
        return pose != HumanoidModel.ArmPose.EMPTY && pose != HumanoidModel.ArmPose.ITEM;
    }

    public static void syncPlayerOverlays(PlayerModel model) {
        copyBend(model.rightLeg, model.rightPants);
        copyBend(model.leftLeg, model.leftPants);
        copyBend(model.rightArm, model.rightSleeve);
        copyBend(model.leftArm, model.leftSleeve);
        copyBend(model.body, model.jacket);
    }

    public static void applyBentArmToItem(ModelPart arm, PoseStack matrices) {
        if ((Object) arm instanceof BendablePart bendable) {
            float bend = bendable.egg$getBendAngle();
            if (Math.abs(bend) > 0.002f) {
                float jy = bendable.egg$getJointY() / 16.0f;
                matrices.translate(0.0f, jy, 0.0f);
                matrices.rotate(Axis.XP.rotation(bend));
                matrices.translate(0.0f, -jy, 0.0f);
            }
        }
    }

    public static void setPartBend(ModelPart part, float angle, float jointY) {
        setBend(part, angle, jointY, 0.0f);
    }

    private static void setBend(ModelPart part, float angle, float jointY, float centerZ) {
        if ((Object) part instanceof BendablePart bendable) {
            bendable.egg$setBend(angle, jointY, centerZ);
        }
    }

    private static void copyBend(ModelPart src, ModelPart dst) {
        if ((Object) src instanceof BendablePart s && (Object) dst instanceof BendablePart d) {
            d.egg$setBend(s.egg$getBendAngle(), s.egg$getJointY(), s.egg$getJointCenterZ());
        }
    }

    public static void renderBentCuboid(ModelPart.Cube cuboid, PoseStack.Pose entry, VertexConsumer consumer,
                                        int light, int overlay, int color, float bendAngle, float jointY, float centerZ) {
        Matrix4f posMat = entry.pose();
        Vector3f tmpPos = new Vector3f();
        Vector3f tmpNormal = new Vector3f();

        float[] px = new float[6];
        float[] py = new float[6];
        float[] pz = new float[6];
        float[] pu = new float[6];
        float[] pv = new float[6];
        float[] pa = new float[6];

        float[] qx = new float[4];
        float[] qy = new float[4];
        float[] qz = new float[4];

        for (ModelPart.Polygon quad : cuboid.polygons) {
            if (quad == null) continue;
            ModelPart.Vertex[] verts = quad.vertices();
            if (verts == null || verts.length != 4) continue;

            float minY = Float.POSITIVE_INFINITY;
            float maxY = Float.NEGATIVE_INFINITY;
            for (int i = 0; i < 4; i++) {
                float vy = verts[i].y();
                if (vy < minY) minY = vy;
                if (vy > maxY) maxY = vy;
            }

            float origSign = computeWindingSign(verts, quad.normal());

            if (maxY <= jointY + 0.01f) {
                for (int i = 0; i < 4; i++) {
                    px[i] = verts[i].x();
                    py[i] = verts[i].y();
                    pz[i] = verts[i].z();
                    pu[i] = verts[i].u();
                    pv[i] = verts[i].v();
                    pa[i] = py[i] >= jointY - 0.01f ? bendAngle * 0.5f : 0.0f;
                }
                emitBentQuad(posMat, entry, consumer, light, overlay, color, jointY, centerZ,
                        px, py, pz, pu, pv, pa, origSign, quad.normal(), qx, qy, qz, tmpPos, tmpNormal);
            } else if (minY >= jointY - 0.01f) {
                for (int i = 0; i < 4; i++) {
                    px[i] = verts[i].x();
                    py[i] = verts[i].y();
                    pz[i] = verts[i].z();
                    pu[i] = verts[i].u();
                    pv[i] = verts[i].v();
                    pa[i] = py[i] <= jointY + 0.01f ? bendAngle * 0.5f : bendAngle;
                }
                emitBentQuad(posMat, entry, consumer, light, overlay, color, jointY, centerZ,
                        px, py, pz, pu, pv, pa, origSign, quad.normal(), qx, qy, qz, tmpPos, tmpNormal);
            } else {
                int topCount = clipQuadAgainstY(verts, jointY, true, bendAngle, px, py, pz, pu, pv, pa);
                if (topCount == 4) {
                    emitBentQuad(posMat, entry, consumer, light, overlay, color, jointY, centerZ,
                            px, py, pz, pu, pv, pa, origSign, quad.normal(), qx, qy, qz, tmpPos, tmpNormal);
                }
                int botCount = clipQuadAgainstY(verts, jointY, false, bendAngle, px, py, pz, pu, pv, pa);
                if (botCount == 4) {
                    emitBentQuad(posMat, entry, consumer, light, overlay, color, jointY, centerZ,
                            px, py, pz, pu, pv, pa, origSign, quad.normal(), qx, qy, qz, tmpPos, tmpNormal);
                }
            }
        }
    }

    private static int clipQuadAgainstY(ModelPart.Vertex[] verts, float jointY, boolean keepUpper, float bendAngle,
                                        float[] ox, float[] oy, float[] oz, float[] ou, float[] ov, float[] oa) {
        int count = 0;
        for (int i = 0; i < 4; i++) {
            ModelPart.Vertex cur = verts[i];
            ModelPart.Vertex next = verts[(i + 1) & 3];
            boolean curIn = keepUpper ? (cur.y() <= jointY) : (cur.y() >= jointY);
            boolean nextIn = keepUpper ? (next.y() <= jointY) : (next.y() >= jointY);

            if (curIn) {
                ox[count] = cur.x();
                oy[count] = cur.y();
                oz[count] = cur.z();
                ou[count] = cur.u();
                ov[count] = cur.v();
                oa[count] = Math.abs(cur.y() - jointY) <= 0.01f
                        ? bendAngle * 0.5f
                        : (keepUpper ? 0.0f : bendAngle);
                count++;
            }
            if (curIn != nextIn) {
                float dy = next.y() - cur.y();
                float t = Math.abs(dy) < 1.0e-5f ? 0.5f : (jointY - cur.y()) / dy;
                ox[count] = Mth.lerp(t, cur.x(), next.x());
                oy[count] = jointY;
                oz[count] = Mth.lerp(t, cur.z(), next.z());
                ou[count] = Mth.lerp(t, cur.u(), next.u());
                ov[count] = Mth.lerp(t, cur.v(), next.v());
                oa[count] = bendAngle * 0.5f;
                count++;
            }
            if (count >= 5) break;
        }
        return count;
    }

    private static float computeWindingSign(ModelPart.Vertex[] verts, Vector3fc dir) {
        float e1x = verts[1].x() - verts[0].x();
        float e1y = verts[1].y() - verts[0].y();
        float e1z = verts[1].z() - verts[0].z();
        float e2x = verts[2].x() - verts[0].x();
        float e2y = verts[2].y() - verts[0].y();
        float e2z = verts[2].z() - verts[0].z();
        float cx = e1y * e2z - e1z * e2y;
        float cy = e1z * e2x - e1x * e2z;
        float cz = e1x * e2y - e1y * e2x;
        float dot = cx * dir.x() + cy * dir.y() + cz * dir.z();
        return dot >= 0.0f ? 1.0f : -1.0f;
    }

    private static void emitBentQuad(Matrix4f posMat, PoseStack.Pose entry, VertexConsumer consumer,
                                     int light, int overlay, int color, float jointY, float centerZ,
                                     float[] px, float[] py, float[] pz, float[] pu, float[] pv, float[] pa,
                                     float origSign, Vector3fc fallbackDir,
                                     float[] qx, float[] qy, float[] qz, Vector3f tmpPos, Vector3f tmpNormal) {
        float jy = jointY / 16.0f;
        float cz = centerZ / 16.0f;

        for (int i = 0; i < 4; i++) {
            float wx = px[i] / 16.0f;
            float wy = py[i] / 16.0f;
            float wz = pz[i] / 16.0f;
            float ang = pa[i];
            if (Math.abs(ang) > 1.0e-5f) {
                float dy = wy - jy;
                float dz = wz - cz;
                float c = Mth.cos(ang);
                float s = Mth.sin(ang);
                wy = jy + dy * c - dz * s;
                wz = cz + dy * s + dz * c;
            }
            qx[i] = wx;
            qy[i] = wy;
            qz[i] = wz;
        }

        float e1x = qx[1] - qx[0], e1y = qy[1] - qy[0], e1z = qz[1] - qz[0];
        float e2x = qx[2] - qx[0], e2y = qy[2] - qy[0], e2z = qz[2] - qz[0];
        float nx = (e1y * e2z - e1z * e2y) * origSign;
        float ny = (e1z * e2x - e1x * e2z) * origSign;
        float nz = (e1x * e2y - e1y * e2x) * origSign;
        float lenSq = nx * nx + ny * ny + nz * nz;
        if (lenSq > 1.0e-10f) {
            float inv = Mth.invSqrt(lenSq);
            tmpNormal.set(nx * inv, ny * inv, nz * inv);
        } else {
            tmpNormal.set(fallbackDir);
        }
        entry.transformNormal(tmpNormal, tmpNormal);
        float fnx = tmpNormal.x();
        float fny = tmpNormal.y();
        float fnz = tmpNormal.z();

        for (int i = 0; i < 4; i++) {
            posMat.transformPosition(qx[i], qy[i], qz[i], tmpPos);
            consumer.addVertex(tmpPos.x(), tmpPos.y(), tmpPos.z(), color, pu[i], pv[i], overlay, light, fnx, fny, fnz);
        }
    }
}
