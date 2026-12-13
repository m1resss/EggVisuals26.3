package egg.client.mixin;


import egg.client.module.render.WorldTweaks;
import egg.client.render.world.WorldWeatherEffects;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.world.level.material.FogType;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
    @Inject(method = "setupFog", at = @At("RETURN"))
    private void egg$weatherFog(Camera camera, int distance, DeltaTracker ticks, float darkness,
                                ClientLevel world, CallbackInfoReturnable<FogData> cir) {
        FogData data = cir.getReturnValue();
        WorldTweaks tweaks = WorldTweaks.getInstance();
        if (tweaks != null && camera.getFluidInCamera() == FogType.NONE
                && (tweaks.isEnabled() || tweaks.hasWeatherEffects())) {
            data.color = tweaks.fogColor(data.color, WorldWeatherEffects.weatherFog(tweaks), tweaks.frame());
            tweaks.applyFog(data, tweaks.frame());
        }
        WorldWeatherEffects.captureFog(data, data.color);
    }
}