package egg.client.mixin;

import egg.client.module.ModuleManager;
import egg.client.module.render.KillEffect;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelExtractor.class)
public class LevelExtractorMixin {
    @Inject(method = "isEntityVisible", at = @At("HEAD"), cancellable = true)
    private void egg$hideKillEffectOriginal(Entity entity, Frustum frustum, double x, double y, double z,
                                             float delta, long frame, CallbackInfoReturnable<Boolean> cir) {
        KillEffect effect = ModuleManager.getInstance().getModule(KillEffect.class);
        if (effect != null && effect.shouldHideOriginal(entity)) cir.setReturnValue(false);
    }
}
