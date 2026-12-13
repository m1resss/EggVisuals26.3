package egg.client.module.render;

import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.ModeSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

public class FullBright extends Module {
    private final ModeSetting mode = new ModeSetting("Режим", "Ночное зрение", "Режим полного освещения", "Ночное зрение", "Гамма");

    public FullBright() {
        super("FullBright", "Увеличивает яркость мира до максимума", Category.ESP);
        addSettings(mode);
    }

    @Override
    public void onTick(Minecraft client) {
        if (!isEnabled()) {
            if (client.player != null && client.player.hasEffect(MobEffects.NIGHT_VISION)) {
                MobEffectInstance effect = client.player.getEffect(MobEffects.NIGHT_VISION);
                if (effect != null && effect.getDuration() <= 320) {
                    client.player.removeEffect(MobEffects.NIGHT_VISION);
                }
            }
            return;
        }

        if (client.player != null) {
            client.player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 400, 0, false, false, false));
        }
    }
}
