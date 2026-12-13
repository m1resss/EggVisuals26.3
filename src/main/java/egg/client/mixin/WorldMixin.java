package egg.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import egg.client.module.render.WorldTweaks;
import egg.client.module.render.WorldTweaks.Frame;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Level.class)
public abstract class WorldMixin {
    @ModifyReturnValue(method = "getClockTimeTicks", at = @At("RETURN"))
    private long egg$time(long time) {
        WorldTweaks tweaks = WorldTweaks.getInstance();
        return tweaks == null || !((Level) (Object) this).isClientSide() ? time : tweaks.transformTime(time);
    }

    @ModifyReturnValue(method = "getRainLevel", at = @At("RETURN"))
    private float egg$rain(float rain) {
        WorldTweaks tweaks = WorldTweaks.getInstance();
        if (tweaks == null || !((Level) (Object) this).isClientSide() || !tweaks.hasWeatherEffects()) return rain;
        Frame frame = tweaks.frame();
        return Math.min(1, frame.rainGradient() + (1 - frame.amount()) * rain);
    }

    @ModifyReturnValue(method = "getThunderLevel", at = @At("RETURN"))
    private float egg$thunder(float thunder) {
        WorldTweaks tweaks = WorldTweaks.getInstance();
        if (tweaks == null || !((Level) (Object) this).isClientSide() || !tweaks.hasWeatherEffects()) return thunder;
        Frame frame = tweaks.frame();
        return Math.min(frame.thunder(), frame.rainGradient()) + (1 - frame.amount()) * thunder;
    }
}
