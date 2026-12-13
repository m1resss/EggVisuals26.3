package egg.client.util;

import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;

public class EntityUtil {

    private EntityUtil() {
    }

    public static boolean isInvisible(Entity entity) {
        if (entity == null) return false;
        if (entity.isInvisible()) return true;
        if (entity instanceof LivingEntity living) {
            return living.hasEffect(MobEffects.INVISIBILITY);
        }
        return false;
    }

    public static boolean hasArmor(Entity entity) {
        if (entity instanceof LivingEntity living) {
            return !living.getItemBySlot(EquipmentSlot.HEAD).isEmpty()
                    || !living.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
                    || !living.getItemBySlot(EquipmentSlot.LEGS).isEmpty()
                    || !living.getItemBySlot(EquipmentSlot.FEET).isEmpty();
        }
        return false;
    }

    public static boolean isNakedInvisible(Entity entity) {
        if (!isInvisible(entity)) return false;
        return !hasArmor(entity);
    }
}
