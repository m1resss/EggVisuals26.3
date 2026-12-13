package egg.client.render.shader;

import com.mojang.blaze3d.vertex.PoseStack;
import egg.client.util.ColorUtil;
import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

public final class DischargeEffect {
    private LivingEntity target;
    private long lastFrame;
    private int previousHurt;
    private float visibility, clock, impactAge;
    private boolean dying;

    public void render(PoseStack matrices, Camera camera, float partialTick, LivingEntity next,
                       int color, float speed, float radius, boolean hurtColor) {
        long now = System.nanoTime();
        if (now-lastFrame > 350_000_000L) clear();
        float dt = lastFrame==0 ? 1f/60 : Math.clamp((now-lastFrame)*1e-9f,0f,.075f);
        lastFrame = now;
        if (next != null && target != next) {
            target = next;
            previousHurt = 0;
            dying = false;
            visibility = 0;
            impactAge = 1;
            clock = (next.getId() & 255)*.037f;
        }
        visibility = Mth.approach(visibility,next==null ? 0 : 1,dt*(next==null ? 4.5f : 7f));
        if (target==null || target.isRemoved() || visibility<=0) {
            clear();
            return;
        }
        boolean dead = target.isDeadOrDying();
        if (target.hurtTime>previousHurt || (dead && !dying)) impactAge=0;
        previousHurt=target.hurtTime;
        dying=dead;
        float hit = 1-impactAge;
        clock += dt*(speed/2.2f)*(1+.9f*hit*hit);
        float opacity = visibility*visibility*(3-2*visibility);
        int rgb = hurtColor ? ColorUtil.interpolate(color,0xFFFF4058,.78f*hit*hit*hit) : color;
        int tint = (rgb & 0xFFFFFF) | (Math.round((color>>>24)*opacity)<<24);
        DischargeRenderer.INSTANCE.render(matrices,camera,partialTick,target,tint,clock,impactAge,radius);
        impactAge = Math.min(1,impactAge+dt/.44f);
    }

    private void clear() {
        target=null;
        lastFrame=0;
        visibility=0;
    }

    public void reset() {
        clear();
        DischargeRenderer.INSTANCE.reset();
    }
}
