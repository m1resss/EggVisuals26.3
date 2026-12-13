package egg.client.util;

import egg.client.render.msdf.AnimationUtil;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;

public interface IStatusEffectInstance {
    AnimationUtil getAnimation();

    int getInitialDuration();

    void setInitialDuration(int i);

    int getDuration();

    int getAmplifier();

    Holder<MobEffect> getEffectType();
}
