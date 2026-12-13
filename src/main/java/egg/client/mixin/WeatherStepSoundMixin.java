package egg.client.mixin;

import egg.client.module.render.WorldTweaks;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class WeatherStepSoundMixin {
    @Inject(method = "playStepSound", at = @At("HEAD"), cancellable = true)
    private void egg$weatherStep(BlockPos pos, BlockState state, CallbackInfo ci) {
        Entity entity = (Entity) (Object) this;
        WorldTweaks tweaks = WorldTweaks.getInstance();
        if (tweaks == null || !entity.level().isClientSide() || !tweaks.hasWeatherEffects()) return;
        if (!entity.level().canSeeSky(pos.above()) || !state.getFluidState().isEmpty()) return;

        WorldTweaks.Frame weather = tweaks.frame();
        SoundEvent event;
        float gain;
        float pitch = 0.94f + entity.getRandom().nextFloat() * 0.12f;
        if (weather.snow() > 0.2f) {
            event = SoundEvents.SNOW_STEP;
            gain = 0.2f;
        } else if (weather.rain() > 0.3f) {
            event = SoundEvents.WET_GRASS_STEP;
            gain = 0.22f;
        } else if (weather.mist() > 0.9f) {
            event = state.getSoundType().getStepSound();
            gain = 0.08f;
            pitch *= 0.78f;
        } else {
            return;
        }
        entity.playSound(event, state.getSoundType().getVolume() * gain, state.getSoundType().getPitch() * pitch);
        ci.cancel();
    }
}
