package egg.client.mixin;

import egg.client.module.render.SwingAnimation;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityMixin {

    @Inject(method = "getModifiedSwingDuration", at = @At("RETURN"), cancellable = true)
    private void egg$modifyHandSwingDuration(CallbackInfoReturnable<Integer> cir) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && (Object) this == mc.player) {
            SwingAnimation swing = SwingAnimation.getInstance();
            if (swing != null && swing.isEnabled()) {
                cir.setReturnValue(swing.modifySwingDuration(cir.getReturnValue()));
            }
        }
    }
}
