package egg.client.mixin;

import egg.client.render.EggStartupAnimation;
import egg.client.render.StartupOverlayControl;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.server.packs.resources.ReloadInstance;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = LoadingOverlay.class, priority = 900)
public abstract class EggStartupOverlayMixin implements StartupOverlayControl {
    @Unique private static final long SLIDE_TIME = 820;
    @Unique private static final long MENU_FADE_TIME = 400;

    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private ReloadInstance reload;
    @Shadow @Final private boolean fadeIn;
    @Shadow private long fadeOutStart;

    @Unique private static boolean egg$startupShown;
    @Unique private EggStartupAnimation egg$animation;
    @Unique private long egg$lastTick = -1;
    @Unique private long egg$animMs;
    @Unique private boolean egg$skipped;
    @Unique private long egg$slideMs;
    @Unique private boolean egg$menuFading;
    @Unique private long egg$fadeMs;
    @Unique private long egg$hintMs;
    @Unique private float egg$revealOpacity = 0.0f;

    @Override
    public boolean egg$skipStartup() {
        if (egg$animation == null || fadeOutStart < 0) return false;
        egg$skipped = true;
        return true;
    }

    @Override
    public float egg$getMenuRevealOpacity() {
        return egg$animation == null ? 1.0f : egg$revealOpacity;
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void egg$prepareStartup(CallbackInfo ci) {
        if (!fadeIn && !egg$startupShown) {
            egg$startupShown = true;
            egg$animation = new EggStartupAnimation();
            if (minecraft != null) {
                EggStartupAnimation.ensureAtlas(minecraft);
            }
        }
    }

    @Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
    private void egg$renderStartup(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (egg$animation == null) return;

        long now = Util.getMillis();
        long rawDt = egg$lastTick < 0 ? 0L : Math.max(0L, now - egg$lastTick);
        egg$lastTick = now;
        long dt = Math.min(rawDt, 33L);

        boolean loaded = fadeOutStart >= 0;
        if (!egg$skipped) {
            egg$animMs += dt;
        } else {
            egg$slideMs += dt;
        }
        if (loaded && !egg$skipped) {
            egg$hintMs += dt;
        }

        boolean revealMenu = egg$skipped && egg$slideMs >= SLIDE_TIME - MENU_FADE_TIME && loaded;
        int width = context.guiWidth();
        int height = context.guiHeight();

        float menuOpacity = 0f;
        if (revealMenu) {
            if (!egg$menuFading) {
                egg$menuFading = true;
            } else {
                egg$fadeMs += dt;
            }
            menuOpacity = egg$fade(egg$fadeMs / (float) MENU_FADE_TIME);
        }
        egg$revealOpacity = menuOpacity;
        if (revealMenu) {
            if (minecraft.gui.screen() != null) {
                minecraft.gui.screen().extractRenderStateWithTooltipAndSubtitles(context, 0, 0, delta);
            } else {
                context.extractDeferredElements(0, 0, delta);
            }
            context.nextStratum();
        }
        int backgroundAlpha = Math.round(255 * (1f - menuOpacity));
        context.fill(0, 0, width, height, (backgroundAlpha << 24) | 0x0B0D10);
        egg$animation.drawCaption(minecraft, context, now, loaded ? 1f : reload.getActualProgress(),
                loaded, egg$fade(egg$hintMs / 320f), 1f - egg$fade(egg$slideMs / 180f));

        if (menuOpacity < 1f) {
            float travel = egg$fade(egg$slideMs / (float) (SLIDE_TIME - MENU_FADE_TIME));
            egg$animation.draw(minecraft, context, egg$animMs + egg$slideMs, travel,
                    egg$fade((egg$animMs + 20f) / 140f) * (1f - menuOpacity));
        }

        if (revealMenu && backgroundAlpha == 0 && minecraft.gui.overlay() == (Object) this) {
            minecraft.gui.setOverlay(null);
        }
        ci.cancel();
    }

    @Unique
    private static float egg$fade(float progress) {
        float time = Mth.clamp(progress, 0f, 1f);
        return time * time * (3f - 2f * time);
    }
}
