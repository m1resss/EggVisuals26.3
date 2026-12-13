package egg.client.mixin;

import egg.client.module.player.ThirdPerson;
import egg.client.module.ModuleManager;
import egg.client.module.render.AspectRatio;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Camera.class)
public class CameraMixin {

    @Redirect(
            method = "alignWithEntity",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewYRot(F)F")
    )
    private float egg$freeLookYaw(Entity entity, float tickProgress) {
        ThirdPerson tp = ThirdPerson.getInstance();
        if (tp != null && tp.isActiveFor(entity)) {
            return tp.getCameraYaw();
        }
        return entity.getViewYRot(tickProgress);
    }

    @Redirect(
            method = "alignWithEntity",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewXRot(F)F")
    )
    private float egg$freeLookPitch(Entity entity, float tickProgress) {
        ThirdPerson tp = ThirdPerson.getInstance();
        if (tp != null && tp.isActiveFor(entity)) {
            return tp.getCameraPitch();
        }
        return entity.getViewXRot(tickProgress);
    }

    @ModifyArg(
            method = "alignWithEntity",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getMaxZoom(F)F"),
            index = 0
    )
    private float egg$freeLookDistance(float desiredDistance) {
        ThirdPerson tp = ThirdPerson.getInstance();
        if (tp != null && tp.isEnabled()) {
            return tp.getCameraDistance();
        }
        return desiredDistance;
    }

    @ModifyArgs(method = "setupPerspective", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/Projection;setupPerspective(FFFFF)V"))
    private void egg$adjustAspectRatio(Args args) {
        AspectRatio aspect = ModuleManager.getInstance().getModule(AspectRatio.class);
        if (aspect != null && aspect.isEnabled()) {
            args.set(3, (float) args.get(4) * aspect.getRatio());
        }
    }
}
