package egg.client.render.animation;

import egg.client.module.render.Animations;
import egg.client.util.animation.Animation;
import egg.client.util.animation.Easing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.Mth;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import org.joml.Matrix3x2fStack;

public final class HudAnimations {
    public static final HudAnimations INSTANCE = new HudAnimations();

    private final Animation tabListAnimation = new Animation(0.0f, 200L, Easing.EASE_OUT_QUART);
    private boolean tabListClosing = false;
    private long lastChatMessageTime = 0L;
    private long screenOpenTime = 0L;

    private HudAnimations() {
    }

    public void setTabListVisible(boolean visible) {
        Animations animations = Animations.getInstance();
        boolean animEnabled = animations != null && animations.isTabEnabled();
        float speed = (animations != null) ? animations.getSpeed() : 1.0f;
        long duration = Math.max(50L, (long) (200.0f / speed));

        if (visible) {
            this.tabListClosing = false;
            if (!animEnabled) {
                this.tabListAnimation.setValue(1.0f);
            } else {
                this.tabListAnimation.setValue(0.0f);
                this.tabListAnimation.setTarget(1.0f, duration, Easing.EASE_OUT_QUART);
            }
        } else {
            if (!animEnabled) {
                this.tabListAnimation.setValue(0.0f);
                this.tabListClosing = false;
            } else {
                this.tabListClosing = true;
                this.tabListAnimation.setTarget(0.0f, duration, Easing.EASE_OUT_QUART);
            }
        }
    }

    public boolean beginTabListTransform(GuiGraphicsExtractor drawContext, float scaledWidth) {
        Animations animations = Animations.getInstance();
        if (animations == null || !animations.isTabEnabled()) return false;

        this.tabListAnimation.update();
        float progress = this.tabListAnimation.get();
        if (progress >= 1.0f) return false;

        float cx = scaledWidth * 0.5f;
        Matrix3x2fStack matrices = drawContext.pose();
        matrices.pushMatrix();
        matrices.translate(cx, 0.0f);
        matrices.scale(progress, progress);
        matrices.translate(-cx, 0.0f);
        return true;
    }

    public void endTabListTransform(GuiGraphicsExtractor drawContext) {
        drawContext.pose().popMatrix();
    }

    public void renderClosingTabList(GuiGraphicsExtractor drawContext) {
        if (!this.tabListClosing) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            this.tabListClosing = false;
            return;
        }

        Animations animations = Animations.getInstance();
        if (animations == null || !animations.isTabEnabled()) {
            this.tabListClosing = false;
            return;
        }

        this.tabListAnimation.update();
        if (this.tabListAnimation.isFinished()) {
            this.tabListClosing = false;
            return;
        }

        Scoreboard scoreboard = mc.level.getScoreboard();
        Objective objective = scoreboard != null ? scoreboard.getDisplayObjective(DisplaySlot.LIST) : null;
        mc.gui.hud.getTabList().extractRenderState(drawContext, mc.getWindow().getGuiScaledWidth(), scoreboard, objective);
    }

    public void onChatMessage() {
        this.lastChatMessageTime = System.currentTimeMillis();
    }

    public float getChatMessageOffset() {
        Animations animations = Animations.getInstance();
        if (animations == null || !animations.isChatEnabled()) return 0.0f;

        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.gui == null) return 0.0f;

        float speed = animations.getSpeed();
        float elapsed = Math.min((float) (System.currentTimeMillis() - this.lastChatMessageTime) / (170.0f / speed), 1.0f);
        if (elapsed >= 1.0f) return 0.0f;

        float lineSpacing = (float) (mc.options.chatLineSpacing().get() + 1.0);
        int lineHeight = (int) (9.0f * lineSpacing);
        return 0.85f * lineHeight * (1.0f - elapsed);
    }

    public float getChatOpenOffset(long openedAt) {
        Animations animations = Animations.getInstance();
        if (animations == null || !animations.isChatOpenEnabled()) return 0.0f;

        float speed = animations.getSpeed();
        float elapsed = Math.min((float) (System.currentTimeMillis() - openedAt) / (170.0f / speed), 1.0f);
        float f = 1.0f - elapsed;
        if (f <= 0.0f) return 0.0f;
        return (2.70158f * f * f * f - 1.70158f * f * f) * 12.0f;
    }

    public void onScreenChange(Screen oldScreen, Screen newScreen) {
        if (newScreen != null && (oldScreen == null || oldScreen.getClass() != newScreen.getClass())) {
            this.screenOpenTime = System.currentTimeMillis();
        }
    }

    public boolean beginContainerTransform(GuiGraphicsExtractor context, Screen screen) {
        Animations animations = Animations.getInstance();
        if (animations == null || !animations.isContainersEnabled() || screen == null) return false;
        if (screen instanceof ChatScreen) return false;

        float speed = animations.getSpeed();
        float elapsed = Math.min((float) (System.currentTimeMillis() - this.screenOpenTime) / (180.0f / speed), 1.0f);
        if (elapsed >= 1.0f) return false;

        float t = elapsed - 1.0f;
        float progress = 1.0f + 2.70158f * t * t * t + 1.70158f * t * t;
        float scale = Mth.clamp(0.88f + 0.12f * progress, 0.7f, 1.05f);

        Minecraft mc = Minecraft.getInstance();
        float cx = mc.getWindow().getGuiScaledWidth() * 0.5f;
        float cy = mc.getWindow().getGuiScaledHeight() * 0.5f;

        Matrix3x2fStack matrices = context.pose();
        matrices.pushMatrix();
        matrices.translate(cx, cy);
        matrices.scale(scale, scale);
        matrices.translate(-cx, -cy);
        return true;
    }

    public void endContainerTransform(GuiGraphicsExtractor context) {
        context.pose().popMatrix();
    }

    public float getTypingProgress(long typedAt) {
        if (typedAt == 0L) return 1.0f;
        Animations animations = Animations.getInstance();
        if (animations == null || !animations.isTypingEnabled()) return 1.0f;

        float speed = animations.getSpeed();
        float elapsed = Math.min((float) (System.currentTimeMillis() - typedAt) / (130.0f / speed), 1.0f);
        if (elapsed >= 1.0f) return 1.0f;

        float f = 1.0f - elapsed;
        return 1.0f - f * f * f;
    }
}
