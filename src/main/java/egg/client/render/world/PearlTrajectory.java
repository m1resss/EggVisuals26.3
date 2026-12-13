package egg.client.render.world;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public record PearlTrajectory(List<Vec3> points, Vec3 impact, Direction impactSide, float impactTicks) {
    public static PearlTrajectory predict(ClientLevel world, Entity source, Entity owner, Vec3 start, Vec3 velocity) {
        List<Vec3> points = new ArrayList<>();
        points.add(start);
        Vec3 position = start;
        for (int tick = 0; tick < 160 && position.y >= world.getMinY() - 16; tick++) {
            Vec3 next = position.add(velocity);
            BlockPos nextBlock = BlockPos.containing(next);
            if (!world.hasChunk(nextBlock.getX() >> 4, nextBlock.getZ() >> 4)) break;

            HitResult block = world.clip(new ClipContext(position, next,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, source));
            Vec3 end = block.getType() == HitResult.Type.MISS ? next : block.getLocation();
            HitResult entity = ProjectileUtil.getEntityHitResult(world, source, position, end,
                    new AABB(position, end).inflate(1.0), candidate -> candidate != owner && candidate.canBeHitByProjectile(), 0.3f);
            if (entity != null || block.getType() != HitResult.Type.MISS) {
                Vec3 impact = entity != null ? entity.getLocation() : end;
                Direction side = entity != null
                        ? Direction.UP
                        : (block instanceof BlockHitResult bhr ? bhr.getDirection() : Direction.UP);
                float segLen = (float) Math.max(1.0e-5, position.distanceTo(next));
                float frac = (float) Math.clamp(position.distanceTo(impact) / segLen, 0.0, 1.0);
                points.add(impact);
                return new PearlTrajectory(points, impact, side, tick + frac);
            }
            position = next;
            double drag = world.getFluidState(BlockPos.containing(position)).is(FluidTags.WATER) ? 0.8f : 0.99f;
            velocity = new Vec3(velocity.x * drag, (velocity.y - 0.03) * drag, velocity.z * drag);
            points.add(position);
        }
        return new PearlTrajectory(points, null, Direction.UP, 0.0f);
    }

    public Vec3 pointBeforeImpact(double distance) {
        Vec3 end = points.getLast();
        for (int i = points.size() - 2; i >= 0; i--) {
            Vec3 previous = points.get(i);
            double length = end.distanceTo(previous);
            if (length > distance) return end.lerp(previous, distance / length);
            distance -= length;
            end = previous;
        }
        return end;
    }
}
