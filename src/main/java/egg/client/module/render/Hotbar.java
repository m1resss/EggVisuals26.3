package egg.client.module.render;

import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.SliderSetting;
import egg.client.render.msdf.Draw2DProcessor;
import egg.client.render.msdf.pipeline.DrawBatcher;
import egg.client.ui.theme.Theme;
import egg.client.util.ColorUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix3x2f;

public final class Hotbar extends Module {
    private static Hotbar instance;

    private final BooleanSetting blur = new BooleanSetting("Размытие", true, "Матовое стекло под хотбаром");
    private final SliderSetting opacity = new SliderSetting("Непрозрачность", 125.0, 20.0, 230.0, 5.0, "Прозрачность подложки хотбара");
    private final SliderSetting rounding = new SliderSetting("Скругление", 7.0, 2.0, 11.0, 0.5, "Радиус углов панели");
    private final SliderSetting sliderSpeed = new SliderSetting("Резкость слайдера", 34.0, 12.0, 60.0, 2.0, "Скорость перескока выделения слота");
    private final BooleanSetting accentHighlight = new BooleanSetting("Акцент темы", true, "Подсвечивать выбранный слот цветом темы");
    private final BooleanSetting liftSelected = new BooleanSetting("Подъём выбранного", true, "Приподнимать выбранный предмет выше остальных");
    private final BooleanSetting dividers = new BooleanSetting("Разделители", false, "Тонкие разделители между слотами");
    private final BooleanSetting shadow = new BooleanSetting("Тень", true, "Мягкая тень под хотбаром");

    private float animatedSlot = -1.0f;
    private final float[] slotLift = new float[9];
    private long lastFrameNanos;

    public Hotbar() {
        super("Hotbar", "Стеклянный хотбар с резким слайдером выбранного слота", Category.ESP);
        instance = this;
        addSettings(blur, opacity, rounding, sliderSpeed, accentHighlight, liftSelected, dividers, shadow);
    }

    public static Hotbar getInstance() {
        return instance;
    }

    public float getSlotLiftPixels(int slotIndex) {
        if (!isEnabled() || !liftSelected.isEnabled() || slotIndex < 0 || slotIndex >= 9) return 0.0f;
        return -2.5f * slotLift[slotIndex];
    }

    public void render(GuiGraphicsExtractor context, Player player) {
        if (!isEnabled() || player == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return;

        int midX = context.guiWidth() / 2;
        int guiH = context.guiHeight();
        float barX = midX - 91.0f;
        float barY = guiH - 22.0f;
        float barW = 182.0f;
        float barH = 22.0f;

        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f : Mth.clamp((now - lastFrameNanos) * 1.0e-9f, 0.001f, 0.06f);
        lastFrameNanos = now;

        int selected = Mth.clamp(player.getInventory().getSelectedSlot(), 0, 8);
        float k = 1.0f - (float) Math.exp(-dt * sliderSpeed.getValueFloat());
        if (animatedSlot < 0.0f) {
            animatedSlot = selected;
            for (int i = 0; i < 9; i++) slotLift[i] = (i == selected && liftSelected.isEnabled()) ? 1.0f : 0.0f;
        } else {
            animatedSlot = Mth.lerp(k, animatedSlot, selected);
            if (Math.abs(animatedSlot - selected) < 0.002f) {
                animatedSlot = selected;
            }
            for (int i = 0; i < 9; i++) {
                float target = (i == selected && liftSelected.isEnabled()) ? 1.0f : 0.0f;
                slotLift[i] = Mth.lerp(k, slotLift[i], target);
                if (Math.abs(slotLift[i] - target) < 0.003f) slotLift[i] = target;
            }
        }

        float rad = Mth.clamp(rounding.getValueFloat(), 2.0f, 11.0f);
        float bgAlpha = Mth.clamp(opacity.getValueFloat() / 255.0f, 0.05f, 0.95f);
        int bgColor = ColorUtil.withAlphaFloat(0xFF0E1118, bgAlpha);
        int outlineColor = ColorUtil.rgba(210, 218, 236, 32);
        int accent = accentHighlight.isEnabled()
                ? ColorUtil.lerp(Theme.getAccent(), 0xFFFFFFFF, 0.25f)
                : 0xFFFFFFFF;

        Draw2DProcessor draw = Draw2DProcessor.INSTANCE;
        Matrix3x2f mat = new Matrix3x2f();

        if (blur.isEnabled() && Interface.isHudBlurEnabled()) {
            draw.captureBlur(Interface.getHudBlurStrength());
        }

        // Main 9-slot glass bar
        drawGlassCapsule(draw, mat, barX, barY, barW, barH, rad, bgColor, outlineColor);

        // Optional subtle slot dividers
        if (dividers.isEnabled()) {
            int divCol = ColorUtil.rgba(215, 224, 240, 22);
            for (int i = 1; i < 9; i++) {
                float dx = barX + 1.0f + i * 20.0f;
                draw.drawRect(mat, dx - 0.35f, barY + 5.0f, 0.7f, barH - 10.0f, 0.35f, divCol);
            }
        }

        // Snappy sliding selection pill with velocity stretch + matching slot lift
        float velocity = Math.abs(selected - animatedSlot);
        float stretch = Math.min(5.0f, velocity * 2.6f);
        float slotW = 20.0f + stretch;
        float slotH = 20.0f;
        float slotCenterX = barX + 11.0f + animatedSlot * 20.0f;
        float slotX = Mth.clamp(slotCenterX - slotW * 0.5f, barX + 1.0f, barX + barW - 1.0f - slotW);
        float activeLift = liftSelected.isEnabled() ? -2.5f * slotLift[selected] : 0.0f;
        float slotY = barY + 1.0f + activeLift;
        float slotRad = Math.max(2.0f, rad - 1.2f);

        if (activeLift < -0.1f) {
            // Raised floating glass slot tile so the item sits cleanly inside its lifted frame
            if (shadow.isEnabled()) {
                draw.drawGlow(mat, slotX + 0.5f, slotY + 1.0f, slotW - 1.0f, slotH - 1.0f, slotRad,
                        ColorUtil.withAlphaFloat(0xFF02060C, 0.48f * slotLift[selected]), 6.0f);
            }
            if (blur.isEnabled() && Interface.isHudBlurEnabled()) {
                draw.drawPanelBlur(mat, slotX, slotY, slotW, slotH, slotRad, slotLift[selected]);
            }
            draw.drawRect(mat, slotX, slotY, slotW, slotH, slotRad,
                    ColorUtil.withAlphaFloat(0xFF141822, Mth.clamp(bgAlpha + 0.16f, 0.35f, 0.92f) * slotLift[selected]));
        }
        draw.drawRect(mat, slotX, slotY, slotW, slotH, slotRad, ColorUtil.withAlphaFloat(accent, 0.17f));
        draw.drawOutline(mat, slotX, slotY, slotW, slotH, slotRad, 0.9f, ColorUtil.withAlphaFloat(accent, 0.72f));

        // Crisp bottom accent indicator bar riding with the lifted slider
        float indW = 10.0f + stretch * 0.4f;
        float indX = slotX + (slotW - indW) * 0.5f;
        draw.drawRect(mat, indX, slotY + slotH - 2.0f, indW, 1.5f, 0.75f, ColorUtil.withAlphaFloat(accent, 0.95f));

        // Offhand glass pill (only when offhand has an item)
        ItemStack offhand = player.getOffhandItem();
        if (!offhand.isEmpty()) {
            HumanoidArm offArm = player.getMainArm().getOpposite();
            float offX = offArm == HumanoidArm.LEFT ? (midX - 91.0f - 29.0f) : (midX + 91.0f + 7.0f);
            drawGlassCapsule(draw, mat, offX, barY, 22.0f, 22.0f, rad, bgColor, outlineColor);
        }

        DrawBatcher.flushPending();
    }

    private void drawGlassCapsule(Draw2DProcessor draw, Matrix3x2f mat, float x, float y, float w, float h,
                                  float rad, int bgColor, int outlineColor) {
        if (shadow.isEnabled()) {
            Interface.drawHudShadow(mat, x, y, w, h, rad, 1.0f, 1.0f);
        }
        if (blur.isEnabled() && Interface.isHudBlurEnabled()) {
            draw.drawPanelBlur(mat, x, y, w, h, rad, 1.0f);
        }
        draw.drawRect(mat, x, y, w, h, rad, bgColor);
        draw.drawOutline(mat, x, y, w, h, rad, 0.75f, outlineColor);
    }

    @Override
    public void onDisable() {
        animatedSlot = -1.0f;
        java.util.Arrays.fill(slotLift, 0.0f);
        lastFrameNanos = 0L;
    }
}
