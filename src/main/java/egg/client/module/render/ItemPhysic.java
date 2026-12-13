package egg.client.module.render;

import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.render.world.ItemGroundPose;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;

public class ItemPhysic extends Module {
    private final BooleanSetting smallItems = new BooleanSetting("Small Items", false, "Уменьшить размер лежащих предметов");
    private final Map<ItemEntity, Motion> motions = new WeakHashMap<>();

    public ItemPhysic() {
        super("ItemPhysic", "Кладет выброшенные предметы плашмя на землю с анимацией падения", Category.ESP);
        addSettings(smallItems);
    }

    public boolean isSmall() {
        return smallItems.get();
    }

    public ItemGroundPose poseFor(ItemEntity entity, ItemEntityRenderState state) {
        float resting = ItemGroundPose.restingPitch(state.item.getModelBoundingBox());
        float age = state.ageInTicks;
        boolean grounded = hasSupport(entity);
        Motion motion = motions.computeIfAbsent(entity, ignored -> new Motion());
        if (!grounded) {
            float speed = entity.isInWater() ? 0.075f : 0.24f;
            float yaw = entity.bobOffs + age * speed;
            float pitch = resting * 0.5f + Mth.sin(age * 0.42f + entity.bobOffs) * 1.1f;
            motion.set(yaw, pitch, age, false);
            return new ItemGroundPose(yaw, pitch, 0f);
        }
        if (!motion.grounded) {
            boolean justLanded = age - motion.age <= 2.5f && age >= motion.age;
            motion.set(justLanded ? motion.yaw : entity.bobOffs,
                    justLanded ? motion.pitch : resting, justLanded ? age : age - 5f, true);
        }
        float t = Mth.clamp((age - motion.age) / 5f, 0f, 1f);
        float eased = t * (2f - t);
        return new ItemGroundPose(motion.yaw, Mth.lerp(eased, motion.pitch, resting), eased);
    }

    private static boolean hasSupport(ItemEntity entity) {
        if (entity.onGround()) return true;
        if (entity.isInWater() || Math.abs(entity.getDeltaMovement().y) > 0.025) return false;
        var pos = entity.position();
        return entity.level().clip(new ClipContext(pos.add(0, 0.03, 0), pos.add(0, -0.045, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, entity)).getType() == HitResult.Type.BLOCK;
    }

    private static final class Motion {
        private float yaw;
        private float pitch;
        private float age = Float.NEGATIVE_INFINITY;
        private boolean grounded;

        private void set(float yaw, float pitch, float age, boolean grounded) {
            this.yaw = yaw;
            this.pitch = pitch;
            this.age = age;
            this.grounded = grounded;
        }
    }
}
