package egg.client.mixin;

import egg.client.module.player.ThirdPerson;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public class EntityMixin {

    @Inject(method = "turn", at = @At("HEAD"), cancellable = true)
    private void egg$onChangeLookDirection(double cursorDeltaX, double cursorDeltaY, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && (Object) this == mc.player) {
            ThirdPerson tp = ThirdPerson.getInstance();
            if (tp != null && tp.handleLookDelta(cursorDeltaX, cursorDeltaY)) {
                ci.cancel();
            }
        }
    }
}
