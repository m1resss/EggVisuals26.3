package egg.client.cosmetic;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import egg.client.cosmetic.CosmeticsManager.AnimationPose;
import egg.client.module.cosmetic.CosmeticsModule;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import egg.client.render.WorldMeshBuffer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class SnowLeopardCompanion {
    public static final String ID = "083_snow_leopard";

    private static final SnowLeopardCompanion INSTANCE = new SnowLeopardCompanion();
    private static final int REST_DELAY = 88;
    private static final int LUNGE_DURATION = 11;
    private static final AABB COLLISION_BOX = new AABB(-0.23, 0, -0.23, 0.23, 0.80, 0.23);

    private ClientLevel world;
    private LocalPlayer owner;
    private Vec3 position;
    private Vec3 previousPosition;
    private Vec3 previousOwnerPosition;
    private Vec3 heading;
    private Vec3 lungeDirection = Vec3.ZERO;
    private double lungeRemaining;
    private LivingEntity pendingTarget;
    private float yaw;
    private float previousYaw;
    private float stride;
    private float swing;
    private float previousSwing;
    private float rest;
    private float previousRest;
    private int stillTicks;
    private int cooldown;
    private int lungeTick = -1;

    private SnowLeopardCompanion() {}

    public static SnowLeopardCompanion getInstance() {
        return INSTANCE;
    }

    private static boolean isSelected() {
        CosmeticsModule cosmetics = CosmeticsModule.getInstance();
        return cosmetics != null && cosmetics.isEnabled() && ID.equals(cosmetics.getSelectedPetId());
    }

    public void onAttack(Player attacker, Entity victim) {
        if (attacker != owner || position == null || cooldown > 0 || !isSelected()) return;
        if (!(victim instanceof LivingEntity target) || target == owner || target.isSpectator() || !target.isAlive()) return;
        if (position.distanceToSqr(target.position()) <= 28.0) pendingTarget = target;
    }

    public void tick(Minecraft client) {
        if (client.level == null || client.player == null || !client.player.isAlive() || client.player.isSpectator() || !isSelected()) {
            reset(null, null);
            return;
        }
        if (world != client.level || owner != client.player) reset(client.level, client.player);

        Vec3 ownerPosition = owner.position();
        Vec3 ownerMotion = ownerPosition.subtract(previousOwnerPosition);
        previousOwnerPosition = ownerPosition;
        if (ownerMotion.horizontalDistanceSqr() > 0.0025) heading = horizontal(ownerMotion).normalize();
        Vec3 flank = new Vec3(heading.z, 0, -heading.x);
        Vec3 followSpot = ownerPosition.subtract(heading.scale(1.62)).add(flank.scale(0.92));
        if (position == null || position.distanceToSqr(ownerPosition) > 100.0) {
            placeNear(ownerPosition, followSpot, flank);
            return;
        }

        previousPosition = position;
        previousYaw = yaw;
        previousRest = rest;
        previousSwing = swing;
        if (cooldown > 0) cooldown--;
        if (pendingTarget != null) {
            startLunge(pendingTarget);
            pendingTarget = null;
        }
        if (lungeTick >= 0) {
            tickLunge();
            stillTicks = 0;
        } else {
            Vec3 delta = horizontal(followSpot.subtract(position));
            double distance = delta.horizontalDistance();
            if (distance > 0.33) {
                double speed = Math.min(0.48, 0.065 + distance * 0.19);
                Vec3 step = delta.scale(Math.min(speed, distance - 0.24) / distance);
                position = steer(step);
            }
            Vec3 step = horizontal(position.subtract(previousPosition));
            if (step.horizontalDistanceSqr() > 0.0002) {
                face(step, 0.38f);
            } else if (stillTicks < REST_DELAY) {
                face(horizontal(ownerPosition.subtract(position)), 0.14f);
            }
            stillTicks = step.horizontalDistanceSqr() < 0.0006 && ownerMotion.lengthSqr() < 0.0006
                    ? Math.min(REST_DELAY, stillTicks + 1) : 0;
        }

        double speed = position.subtract(previousPosition).horizontalDistance();
        stride += (float) speed * 12.7f;
        swing = Mth.lerp(0.46f, swing, Math.min(1f, (float) speed * 4.8f));
        rest = Mth.approach(rest, stillTicks >= REST_DELAY ? 1f : 0f, stillTicks >= REST_DELAY ? 0.075f : 0.19f);
    }

    private void reset(ClientLevel world, LocalPlayer owner) {
        this.world = world;
        this.owner = owner;
        position = null;
        previousPosition = null;
        previousOwnerPosition = owner == null ? Vec3.ZERO : owner.position();
        heading = owner == null ? Vec3.ZERO : Vec3.directionFromRotation(0, owner.getYRot());
        pendingTarget = null;
        stillTicks = 0;
        cooldown = 0;
        lungeTick = -1;
        stride = 0f;
        swing = previousSwing = 0f;
        rest = 0f;
        previousRest = 0f;
    }

    private void placeNear(Vec3 ownerPosition, Vec3 followSpot, Vec3 flank) {
        position = null;
        previousPosition = null;
        pendingTarget = null;
        lungeTick = -1;
        stillTicks = 0;
        rest = previousRest = swing = previousSwing = 0f;
        if (owner.isInWater() || owner.getAbilities().flying) return;
        for (Vec3 spot : List.of(followSpot, followSpot.subtract(flank.scale(1.84)),
                ownerPosition.add(flank.scale(1.25)), ownerPosition.subtract(flank.scale(1.25)))) {
            Vec3 start = spot.add(0, 0.85, 0);
            if (!world.noCollision(COLLISION_BOX.move(start))) continue;
            Vec3 ground = groundBelow(start, 2.35);
            if (ground != null && ground.distanceToSqr(ownerPosition) > 0.75) {
                position = previousPosition = ground;
                face(heading, 1f);
                previousYaw = yaw;
                return;
            }
        }
    }

    private void startLunge(LivingEntity target) {
        if (target.level() != world || !target.isAlive()) return;
        Vec3 delta = horizontal(target.position().subtract(position));
        if (delta.horizontalDistanceSqr() < 0.45 || Math.abs(target.getY() - position.y) > 1.25) return;
        double reach = delta.horizontalDistance() - (target.getBbWidth() * 0.5 + 0.56);
        if (reach > 4.15) return;
        lungeDirection = delta.normalize();
        lungeRemaining = Math.max(0, reach);
        lungeTick = 0;
        cooldown = 48;
    }

    private void tickLunge() {
        int frame = ++lungeTick;
        face(lungeDirection, 0.48f);
        if (frame > 1 && frame <= 8 && lungeRemaining > 0.01) {
            double speed = frame == 2 || frame == 8 ? 0.48 : 0.66;
            Vec3 proposed = walk(position, lungeDirection.scale(Math.min(speed, lungeRemaining)));
            if (proposed != null) {
                lungeRemaining -= Math.max(0, proposed.subtract(position).dot(lungeDirection));
                position = proposed;
            }
        }
        if (frame >= LUNGE_DURATION) lungeTick = -1;
    }

    private Vec3 steer(Vec3 step) {
        Vec3 direct = walk(position, step);
        if (direct != null && direct.subtract(position).horizontalDistanceSqr() > step.horizontalDistanceSqr() * 0.42) {
            return direct;
        }
        Vec3 left = walk(position, step.yRot(0.85f));
        Vec3 right = walk(position, step.yRot(-0.85f));
        Vec3 preferred = left != null && (right == null || left.subtract(position).dot(step) >= right.subtract(position).dot(step))
                ? left : right;
        return preferred != null ? preferred : direct != null ? direct : position;
    }

    private Vec3 walk(Vec3 origin, Vec3 step) {
        Vec3 movement = collide(origin, step);
        Vec3 flat = groundBelow(origin.add(movement), 1.15);
        if (movement.horizontalDistanceSqr() >= step.horizontalDistanceSqr() * 0.85 && flat != null) return flat;

        Vec3 raised = origin.add(collide(origin, new Vec3(0, 1.02, 0)));
        Vec3 upperMovement = collide(raised, step);
        if (upperMovement.horizontalDistanceSqr() > movement.horizontalDistanceSqr() + 0.001) {
            Vec3 upper = groundBelow(raised.add(upperMovement), raised.y - origin.y + 1.15);
            if (upper != null) return upper;
        }
        return flat;
    }

    private Vec3 groundBelow(Vec3 origin, double range) {
        Vec3 drop = collide(origin, new Vec3(0, -range, 0));
        if (drop.y <= -range + 0.001) return null;
        Vec3 grounded = origin.add(drop);
        return world.getFluidState(BlockPos.containing(grounded.add(0, 0.06, 0))).isEmpty() ? grounded : null;
    }

    private Vec3 collide(Vec3 origin, Vec3 movement) {
        return Entity.collideBoundingBox((Entity) null, movement, COLLISION_BOX.move(origin), world, List.of());
    }

    private static Vec3 horizontal(Vec3 vector) {
        return new Vec3(vector.x, 0, vector.z);
    }

    private void face(Vec3 direction, float amount) {
        if (direction.horizontalDistanceSqr() < 0.0001) return;
        float desired = (float) Math.toDegrees(Math.atan2(-direction.x, -direction.z));
        yaw += Mth.wrapDegrees(desired - yaw) * amount;
    }

    public void render(PoseStack matrices, WorldMeshBuffer consumers, Vec3 camera, float tickDelta) {
        if (position == null || previousPosition == null || !isSelected()) return;
        Vec3 rendered = previousPosition.lerp(position, tickDelta);
        float resting = Mth.lerp(tickDelta, previousRest, rest);
        float attack = lungeTick < 0 ? -1f : (lungeTick + tickDelta) / LUNGE_DURATION;
        float phase = stride - (1f - tickDelta) * (float) position.subtract(previousPosition).horizontalDistance() * 12.7f;
        float time = (world.getGameTime() % 24000 + tickDelta) * 0.05f;
        float gait = Mth.lerp(tickDelta, previousSwing, swing);
        int light = net.minecraft.util.LightCoordsUtil.getLightCoords(world, BlockPos.containing(rendered.add(0, 0.55, 0)));
        matrices.pushPose();
        try {
            matrices.translate(rendered.x - camera.x, rendered.y - camera.y + 0.016, rendered.z - camera.z);
            matrices.rotate(Axis.YP.rotationDegrees(Mth.lerp(tickDelta, previousYaw, yaw)));
            CosmeticsManager.getInstance().renderGroundPet(matrices, consumers, light, pose(phase, gait, resting, attack, time));
        } finally {
            matrices.popPose();
        }
    }

    private Map<String, AnimationPose> pose(float phase, float gait, float resting, float attack, float time) {
        Map<String, AnimationPose> poses = new HashMap<>();
        float moving = gait * (1f - resting);
        float gallop = Mth.clamp((moving - 0.68f) / 0.32f, 0f, 1f);
        float frontOffset = Mth.lerp(gallop, Mth.PI, 0.34f);
        float backOffset = Mth.lerp(gallop, 0.32f, Mth.PI - 0.28f);
        float leap = attack < 0f ? 0f : Mth.sin(attack * Mth.PI);
        float swipe = attack < 0f ? 0f : Math.max(0, 1f - Math.abs(attack - 0.56f) * 2.8f);
        float breath = Mth.sin(time * 2.8f);
        poses.put("body", new AnimationPose(
                new Vector3f(moving * Mth.sin(phase * 2) * 2.4f + gallop * Mth.sin(phase) * 5f - leap * 8f, 0, 0),
                new Vector3f(0, -3.45f * resting + breath * (0.10f + resting * 0.13f)
                        + moving * Math.abs(Mth.cos(phase)) * 0.40f + leap * 1.8f, 0),
                new Vector3f(1f, 1f, 1f)));
        putRotation(poses, "head", resting * 10f + leap * 12f + breath * 2.2f, Mth.sin(time * 1.5f) * (1 - moving) * 5f, 0);
        putRotation(poses, "tail", resting * -14f - leap * 11f, Mth.sin(time * 3.3f) * (9f + moving * 7f), 0);
        putRotation(poses, "tail_middle", 0, Mth.sin(time * 3.3f - 0.65f) * 17f, 0);
        putRotation(poses, "tail_tip", 0, Mth.sin(time * 3.3f - 1.25f) * 19f, 0);

        leg(poses, "front_left", phase, moving, resting, -80f, leap * -12f, 0f);
        leg(poses, "front_right", phase + frontOffset, moving, resting, -87f, -swipe * 52f, swipe * 13f);
        leg(poses, "back_left", phase + Mth.PI + 0.32f, moving, resting, -66f, leap * 30f, 0f);
        leg(poses, "back_right", phase + backOffset, moving, resting, -72f, leap * 25f, 0f);
        return poses;
    }

    private static void leg(Map<String, AnimationPose> poses, String bone, float phase, float gait, float rest,
                            float restPitch, float lunge, float roll) {
        float stride = Mth.sin(phase);
        putRotation(poses, bone, stride * gait * 35f + restPitch * rest + lunge, 0, roll);
        putRotation(poses, bone + "_paw", Math.max(0f, -stride) * gait * 29f - rest * 14f, 0, 0);
    }

    private static void putRotation(Map<String, AnimationPose> poses, String part, float pitch, float yaw, float roll) {
        poses.put(part, new AnimationPose(new Vector3f(pitch, yaw, roll), new Vector3f(), new Vector3f(1f, 1f, 1f)));
    }
}
