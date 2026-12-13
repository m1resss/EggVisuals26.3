package egg.client.module.render;
import egg.client.render.hud.WidgetLayout;
import egg.client.render.hud.TargetLayout.Spec;

import egg.client.config.ConfigManager;
import egg.client.util.IStatusEffectInstance;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ModeSetting;
import egg.client.module.setting.SliderSetting;
import egg.client.render.Render2D;
import egg.client.render.hud.HudContextMenu;
import egg.client.render.hud.HudSnapHelper;
import egg.client.render.msdf.Draw2DProcessor;
import egg.client.render.msdf.Fonts;
import egg.client.render.msdf.Primitive2D;
import egg.client.render.msdf.pipeline.DrawBatcher;
import egg.client.ui.theme.Theme;
import egg.client.util.ColorUtil;
import egg.client.util.animation.Animation;
import egg.client.util.animation.Easing;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;

public class PotionHUD extends Module implements WidgetLayout.Editable {
    private final WidgetLayout layout = new WidgetLayout(this,152,44,1,
            new Spec("Заголовок",8,4,91,12),
            new Spec("Иконка",8,22,15,15),
            new Spec("Эффект",28,23,77,13),
            new Spec("Таймер",108,23,37,13));
    @Override public WidgetLayout parts(){return layout;}
    @Override public void previewParts(GuiGraphicsExtractor context,float x,float y,float zoom){
        layout.preview(x,y,zoom,Interface.getInstance().getWatermarkBgColor(),opacity.get());
        drawEffect(context,0,createDummyEffects().getFirst(),1);
    }
    private void drawEffect(GuiGraphicsExtractor g,int row,MobEffectInstance effect,float alpha){
        if(row==0)layout.cell(0,0).text("Эффекты",10,ColorUtil.withAlphaFloat(0xFFFFFFFF,layout.alpha),false);
        var c=layout.cell(1,row);
        if(c.visible()){
            var icon=net.minecraft.client.gui.Hud.getMobEffectSprite(effect.getEffect());
            if(icon!=null)g.blitSprite(RenderPipelines.GUI_TEXTURED,icon,Math.round(c.x()),Math.round(c.y()),
                    Math.round(c.w()),Math.round(c.h()),ColorUtil.withAlphaFloat(0xFFFFFFFF,alpha));
        }
        layout.cell(2,row).text(formatEffectName(effect),10,ColorUtil.withAlphaFloat(isHarmful(effect)?0xFFFF7184:0xFFF2F5FE,alpha),false);
        layout.cell(3,row).text(formatTimer(effect),9.5f,ColorUtil.withAlphaFloat(effect.getDuration()>0 && effect.getDuration()<=100?
                0xFFFFB876:0xFFCED8ED,alpha),true);
    }

    private static PotionHUD instance;

    public static PotionHUD getInstance() {
        return instance;
    }

    private final ModeSetting style = new ModeSetting("Вид", "Интерфейс", "Стиль отображения зелий", "Интерфейс", "Капсулы");
    private final ModeSetting timerFormat = new ModeSetting("Формат таймера", "Время", "Тип отображения оставшегося времени", "Время", "Проценты");
    private final BooleanSetting showDigits = new BooleanSetting("Отображать цифры", true, "Отображать значение под иконкой (для стиля Капсулы)");
    private final SliderSetting rounding = new SliderSetting("Скругление", 6.0, 0.0, 16.0, 0.5, "Скругление углов карточки зелий");
    private final SliderSetting opacity = new SliderSetting("Непрозрачность", 175.0, 10.0, 255.0, 5.0, "Прозрачность фона карточки");
    private final SliderSetting posX = new SliderSetting("X", 0.01, 0.0, 1.0, 0.001, "Позиция X");
    private final SliderSetting posY = new SliderSetting("Y", 0.35, 0.0, 1.0, 0.001, "Позиция Y");
    private final SliderSetting scale = new SliderSetting("Размер", 1.0, 0.5, 1.5, 0.05, "Масштаб зелий");

    private boolean dragging = false;
    private float dragOffsetX = 0.0f;
    private float dragOffsetY = 0.0f;
    private final HudContextMenu contextMenu = new HudContextMenu("Эффекты");
    private HudSnapHelper.SnapResult currentSnap = null;

    private float lastX = 8.0f;
    private float lastY = 100.0f;
    private float lastW = 140.0f;
    private float lastH = 100.0f;
    private float animatedY = -1.0f;

    public float getLastX() { return lastX; }
    public float getLastY() { return lastY; }
    public float getLastW() { return lastW; }
    public float getLastH() { return lastH; }

    private static class AnimatedPotion {
        final MobEffect effectType;
        MobEffectInstance instance;
        final Animation anim = new Animation(0.0f, 260L, Easing.EASE_OUT_CUBIC);
        boolean removing = false;

        AnimatedPotion(MobEffect effectType, MobEffectInstance instance) {
            this.effectType = effectType;
            this.instance = instance;
            this.anim.setTarget(1.0f);
        }
    }

    private final List<AnimatedPotion> animatedPotions = new ArrayList<>();
    private final Animation cardVisibilityAnim = new Animation(0.0f, 220L, Easing.EASE_OUT_CUBIC);

    public PotionHUD() {
        super("Potions", "Показывает список действующих эффектов зелий и их таймеры", Category.ESP);
        instance = this;
        showDigits.setVisible(() -> "Капсулы".equalsIgnoreCase(style.get()));
        posX.setVisible(() -> false);
        posY.setVisible(() -> false);

        contextMenu.addMode("Вид", () -> style.get(), () -> { layout.custom.set(false); style.cycle(); });
        contextMenu.addMode("Формат", () -> timerFormat.get(), () -> timerFormat.cycle());
        contextMenu.addToggle("Цифры", () -> showDigits.isEnabled(), () -> showDigits.toggle());

        addSettings(style, timerFormat, showDigits, rounding, opacity, scale, posX, posY);
        setEnabled(true);
    }

    @Override
    public void onDisable() {
        animatedPotions.clear();
        animatedY = -1.0f;
        cardVisibilityAnim.setValue(0.0f);
    }

    public void render(GuiGraphicsExtractor context, DeltaTracker tickCounter) {
        if (!isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return;

        boolean inChat = (mc.gui.screen() instanceof ChatScreen || mc.gui.screen() instanceof egg.client.ui.HudEditorScreen);
        List<MobEffectInstance> currentEffects = collectEffects(mc);
        if (currentEffects.isEmpty() && inChat) {
            currentEffects = createDummyEffects();
        }

        updateAnimatedPotions(currentEffects);

        boolean hasPotions = !currentEffects.isEmpty() || !animatedPotions.isEmpty();
        cardVisibilityAnim.setTarget(hasPotions ? 1.0f : 0.0f);
        float visFactor = cardVisibilityAnim.get();

        if (visFactor <= 0.005f || animatedPotions.isEmpty()) return;

        Interface iface = Interface.getInstance();
        float containerFactor = iface != null ? iface.getContainerAlphaFactor() : 1.0f;
        float combatAlpha = (iface != null ? iface.getCombatAlphaFactor("potions") : 1.0f) * visFactor * containerFactor;
        if (combatAlpha <= 0.005f) return;
        float combatScale = iface != null ? iface.getCombatScaleFactor("potions") : 1.0f;
        float s = scale.getValueFloat() * combatScale;

        if(layout.custom.get()){
            layout.place(posX.getValueFloat(),posY.getValueFloat(),s,
                    animatedPotions.size(),false,combatAlpha,Interface.getInstance().getWatermarkBgColor(),opacity.get());
            lastX=layout.x; lastY=layout.y; lastW=layout.w; lastH=layout.h;
            int row=0;
            for(AnimatedPotion ap:animatedPotions)
                drawEffect(context,row++,ap.instance,combatAlpha*ap.anim.getValue());
            DrawBatcher.flushPending();
            return;
        }
        if ("Капсулы".equalsIgnoreCase(style.get())) {
            renderCapsulesMode(context, mc, s, combatAlpha);
        } else {
            renderInterfaceMode(context, mc, s, combatAlpha, iface);
        }
    }

    private void updateAnimatedPotions(List<MobEffectInstance> current) {

        for (MobEffectInstance eff : current) {
            MobEffect type = eff.getEffect().value();
            AnimatedPotion found = null;
            for (AnimatedPotion ap : animatedPotions) {
                if (ap.effectType.equals(type)) {
                    found = ap;
                    break;
                }
            }
            if (found != null) {
                found.instance = eff;
                if (found.removing) {
                    found.removing = false;
                    found.anim.setTarget(1.0f);
                }
            } else {
                AnimatedPotion newAp = new AnimatedPotion(type, eff);
                newAp.anim.setValue(0.0f);
                newAp.anim.setTarget(1.0f);
                animatedPotions.add(newAp);
            }
        }

        for (AnimatedPotion ap : animatedPotions) {
            boolean exists = false;
            for (MobEffectInstance eff : current) {
                if (eff.getEffect().value().equals(ap.effectType)) {
                    exists = true;
                    break;
                }
            }
            if (!exists && !ap.removing) {
                ap.removing = true;
                ap.anim.setTarget(0.0f);
            }
        }

        Iterator<AnimatedPotion> it = animatedPotions.iterator();
        while (it.hasNext()) {
            AnimatedPotion ap = it.next();
            ap.anim.update();
            if (ap.removing && ap.anim.getValue() <= 0.005f) {
                it.remove();
            }
        }
    }

    private void renderInterfaceMode(GuiGraphicsExtractor context, Minecraft mc, float s, float combatAlpha, Interface iface) {
        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();

        float maxRowW = 0.0f;
        for (AnimatedPotion ap : animatedPotions) {
            if (ap.anim.getValue() <= 0.005f) continue;
            String name = formatEffectName(ap.instance);
            float nameW = Fonts.b.a(name, 10.5f * s);
            String timer = formatTimer(ap.instance);
            float timerW = Fonts.b.a(timer, 9.5f * s);
            float badgeW = Math.max(26.0f * s, timerW + 10.0f * s);
            float rowW = 8.0f * s + 14.0f * s + 6.0f * s + nameW + 10.0f * s + badgeW + 8.0f * s;
            if (rowW > maxRowW) maxRowW = rowW;
        }

        float headerW = Fonts.d.a("Эффекты", 11.0f * s) + 24.0f * s;
        float cardW = Math.max(136.0f * s, Math.max(headerW, maxRowW));

        float headerH = 21.0f * s;
        float rowH = 19.0f * s;
        float rowGap = 3.5f * s;
        float padBottom = 5.0f * s;

        float totalRowsH = 0.0f;
        for (AnimatedPotion ap : animatedPotions) {
            totalRowsH += (rowH + rowGap) * ap.anim.getValue();
        }
        float cardH = headerH + totalRowsH + padBottom;

        float radius = rounding.getValueFloat() * s;

        int baseBg = iface != null ? iface.getWatermarkBgColor() : 0xFF14151E;
        float op = opacity.getValueFloat() / 255.0f;
        int bgAlpha = (int) (op * 255.0f * combatAlpha);
        int finalBg = ColorUtil.rgba(ColorUtil.red(baseBg), ColorUtil.green(baseBg), ColorUtil.blue(baseBg), bgAlpha);
        int borderColor = ColorUtil.rgba(255, 255, 255, (int) (22 * combatAlpha));

        float userX = posX.getValueFloat() * (screenW - cardW);
        float userY = posY.getValueFloat() * (screenH - cardH);
        float px = Math.clamp(userX, 4.0f, screenW - cardW - 4.0f);
        float py = Math.clamp(userY, 15.0f, screenH - cardH - 15.0f);

        float targetY = iface != null ? iface.getAdjustedY(px, py, cardW, cardH) : py;
        if (dragging || animatedY < 0.0f) {
            animatedY = dragging ? py : targetY;
        } else if (Math.abs(animatedY - targetY) > 0.1f) {
            animatedY += (targetY - animatedY) * 0.25f;
        } else {
            animatedY = targetY;
        }
        py = animatedY;

        this.lastX = px;
        this.lastY = py;
        this.lastW = cardW;
        this.lastH = cardH;

        Interface.drawHudShadow(null, px, py, cardW, cardH, radius, combatAlpha, s);
        Draw2DProcessor.INSTANCE.drawPanelBlur(null, px, py, cardW, cardH, radius, combatAlpha);
        Draw2DProcessor.INSTANCE.drawRect(null, px, py, cardW, cardH, radius, finalBg);
        Draw2DProcessor.INSTANCE.drawOutline(null, px, py, cardW, cardH, radius, 0.8f, borderColor);

        if (iface != null && iface.isHudThemeGradient()) {
            int gradC = iface.computeHudGradientColor(iface.getHudGradientStrength(), combatAlpha);
            Draw2DProcessor.INSTANCE.drawGradient(null, px, py, cardW, cardH, radius, gradC, 0x00000000, 0x00000000, gradC);
        }
        DrawBatcher.flushPending();
        if (iface != null && iface.isHudThemeGradient() && combatAlpha > 0.15f) {
            Render2D.drawDiagonalSheen(context, px, py, cardW, cardH, radius, 1800L, combatAlpha);
        }

        Fonts.d.a(null, "Эффекты", px + 8.0f * s, py + 5.5f * s, 11.0f * s, ColorUtil.rgba(255, 255, 255, (int) (245 * combatAlpha)));
        Draw2DProcessor.INSTANCE.drawRect(null, px + 7.0f * s, py + headerH - 1.5f * s, cardW - 14.0f * s, 1.0f, 0.0f, ColorUtil.rgba(255, 255, 255, (int) (18 * combatAlpha)));

        float curY = py + headerH + 2.0f * s;

        for (AnimatedPotion ap : animatedPotions) {
            float anim = ap.anim.getValue();
            if (anim <= 0.005f) continue;

            float slideX = (1.0f - anim) * (18.0f * s);
            float rowAlpha = anim * combatAlpha;
            float effectiveH = (rowH + rowGap) * anim;

            float rowCenterY = curY + rowH / 2.0f;

            int duration = ap.instance.getDuration();
            boolean isExpiring = duration > 0 && duration <= 100 && !ap.removing;
            float flashAlpha = 1.0f;
            if (isExpiring) {
                float wave = (float) Math.sin((System.currentTimeMillis() % 10000L) * 0.015);
                flashAlpha = 0.25f + 0.75f * (0.5f + 0.5f * wave);
            }

            Identifier icon = net.minecraft.client.gui.Hud.getMobEffectSprite(ap.instance.getEffect());
            float iconSize = 13.5f * s;
            float iconX = px + 8.0f * s + slideX;
            float iconY = rowCenterY - iconSize / 2.0f;

            DrawBatcher.flushPending();
            if (icon != null) {
                int iconTint = ColorUtil.withAlphaFloat(0xFFFFFFFF, rowAlpha * flashAlpha);
                context.blitSprite(RenderPipelines.GUI_TEXTURED, icon, Math.round(iconX), Math.round(iconY), Math.round(iconSize), Math.round(iconSize), iconTint);
            }

            String name = formatEffectName(ap.instance);
            boolean harmful = isHarmful(ap.instance);
            int baseNameColor = harmful ? ColorUtil.rgba(239, 68, 68, 255) : ColorUtil.rgba(240, 243, 250, 255);
            int nameColor = ColorUtil.withAlphaFloat(baseNameColor, rowAlpha * flashAlpha);
            float nameFontSize = 10.5f * s;
            float nameX = iconX + iconSize + 6.0f * s;
            float nameY = rowCenterY - Fonts.b.a(nameFontSize) / 2.0f;
            Fonts.b.a(null, name, nameX, nameY, nameFontSize, nameColor);

            String timer = formatTimer(ap.instance);
            float timerFontSize = 9.5f * s;
            float timerTextW = Fonts.b.a(timer, timerFontSize);
            float badgeW = Math.max(26.0f * s, timerTextW + 10.0f * s);
            float badgeH = 13.5f * s;
            float badgeR = 3.5f * s;
            float badgeX = px + cardW - 8.0f * s - badgeW + slideX;
            float badgeY = rowCenterY - badgeH / 2.0f;

            int badgeBg = ColorUtil.rgba(36, 40, 52, (int) (190 * rowAlpha));
            int badgeOutline = ColorUtil.rgba(255, 255, 255, (int) (28 * rowAlpha));
            Draw2DProcessor.INSTANCE.drawRect(null, badgeX, badgeY, badgeW, badgeH, badgeR, badgeBg);
            Draw2DProcessor.INSTANCE.drawOutline(null, badgeX, badgeY, badgeW, badgeH, badgeR, 0.8f, badgeOutline);

            float textX = badgeX + (badgeW - timerTextW) / 2.0f;
            float textY = badgeY + (badgeH - Fonts.b.a(timerFontSize)) / 2.0f;
            Fonts.b.a(null, timer, textX, textY, timerFontSize, ColorUtil.rgba(235, 238, 245, (int) (240 * rowAlpha)));

            curY += effectiveH;
        }

        DrawBatcher.flushPending();
    }

    private void renderCapsulesMode(GuiGraphicsExtractor context, Minecraft mc, float s, float combatAlpha) {
        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();

        float ringR = 12.0f * s;
        float innerR = ringR - 2.0f * s;
        float discR = ringR - 1.2f * s;
        boolean digits = showDigits.isEnabled();
        float itemH = (ringR * 2.0f) + (digits ? 9.0f * s : 0.0f);
        float gap = 7.0f * s;
        float padY = 8.0f * s;
        float padX = 8.0f * s;
        float pillW = (ringR * 2.0f) + padX * 2.0f;

        float totalContentH = 0.0f;
        for (AnimatedPotion ap : animatedPotions) {
            totalContentH += (itemH + gap) * ap.anim.getValue();
        }
        float pillH = padY * 2.0f + totalContentH;
        float radius = Math.min(pillW / 2.0f, rounding.getValueFloat() * s);

        float userX = posX.getValueFloat() * (screenW - pillW);
        float userY = posY.getValueFloat() * (screenH - pillH);
        float px = Math.clamp(userX, 4.0f, screenW - pillW - 4.0f);
        float py = Math.clamp(userY, 15.0f, screenH - pillH - 15.0f);

        Interface iface = Interface.getInstance();
        float targetY = iface != null ? iface.getAdjustedY(px, py, pillW, pillH) : py;
        if (dragging || animatedY < 0.0f) {
            animatedY = dragging ? py : targetY;
        } else if (Math.abs(animatedY - targetY) > 0.1f) {
            animatedY += (targetY - animatedY) * 0.25f;
        } else {
            animatedY = targetY;
        }
        py = animatedY;

        this.lastX = px;
        this.lastY = py;
        this.lastW = pillW;
        this.lastH = pillH;

        float op = opacity.getValueFloat() / 255.0f;
        int pillBgAlpha = (int) (op * 240.0f * combatAlpha);

        Interface.drawHudShadow(null, px, py, pillW, pillH, radius, combatAlpha, s);
        Draw2DProcessor.INSTANCE.drawPanelBlur(null, px, py, pillW, pillH, radius, combatAlpha);
        Draw2DProcessor.INSTANCE.drawRect(null, px, py, pillW, pillH, radius, ColorUtil.rgba(3, 11, 14, pillBgAlpha));
        Draw2DProcessor.INSTANCE.drawOutline(null, px, py, pillW, pillH, radius, 0.8f, ColorUtil.withAlphaFloat(ColorUtil.rgba(255, 255, 255, 24), combatAlpha));

        if (iface != null && iface.isHudThemeGradient()) {
            int gradC = iface.computeHudGradientColor(iface.getHudGradientStrength(), combatAlpha);
            Draw2DProcessor.INSTANCE.drawGradient(null, px, py, pillW, pillH, radius, gradC, 0x00000000, 0x00000000, gradC);
        }
        DrawBatcher.flushPending();
        if (iface != null && iface.isHudThemeGradient() && combatAlpha > 0.15f) {
            Render2D.drawDiagonalSheen(context, px, py, pillW, pillH, radius, 1800L, combatAlpha);
        }

        float centerX = px + pillW / 2.0f;
        float curY = py + padY;

        for (AnimatedPotion ap : animatedPotions) {
            float anim = ap.anim.getValue();
            if (anim <= 0.005f) continue;

            float rowAlpha = anim * combatAlpha;
            float cy = curY + ringR;

            int duration = ap.instance.getDuration();
            int initial = 1;
            if (ap.instance instanceof IStatusEffectInstance instance) {
                initial = instance.getInitialDuration();
            }
            if (initial <= 0) initial = Math.max(duration, 1);
            float progress = duration > 1000000 ? 1.0f : Math.clamp((float) duration / (float) initial, 0.0f, 1.0f);

            boolean isExpiring = duration > 0 && duration <= 100 && !ap.removing;
            float flashAlpha = 1.0f;
            if (isExpiring) {
                float wave = (float) Math.sin((System.currentTimeMillis() % 10000L) * 0.015);
                flashAlpha = 0.25f + 0.75f * (0.5f + 0.5f * wave);
            }

            int effectColor = getEffectColor(ap.instance);
            int discBg = ColorUtil.rgba(22, 24, 32, 250);
            int trackColor = ColorUtil.rgba(ColorUtil.red(effectColor), ColorUtil.green(effectColor), ColorUtil.blue(effectColor), 45);

            Primitive2D.drawCircle(centerX, cy, discR * anim, ColorUtil.withAlphaFloat(discBg, rowAlpha));
            Primitive2D.drawProgressRing(centerX, cy, innerR * anim, ringR * anim, progress, ColorUtil.withAlphaFloat(trackColor, rowAlpha), ColorUtil.withAlphaFloat(effectColor, rowAlpha));

            Identifier icon = net.minecraft.client.gui.Hud.getMobEffectSprite(ap.instance.getEffect());
            if (icon != null) {
                float iconSize = 14.0f * s * anim;
                int ix = Math.round(centerX - iconSize / 2.0f);
                int iy = Math.round(cy - iconSize / 2.0f);
                int is = Math.max(1, Math.round(iconSize));
                context.blitSprite(RenderPipelines.GUI_TEXTURED, icon, ix, iy, is, is, ColorUtil.withAlphaFloat(0xFFFFFFFF, rowAlpha * flashAlpha));
            }

            if (digits) {
                String label = formatTimer(ap.instance);
                float fontSize = 9.5f * s * anim;
                float textW = Fonts.b.a(label, fontSize);
                float textX = centerX - textW / 2.0f;
                float textY = cy + ringR + 2.0f * s;
                Fonts.b.a(null, label, textX, textY, fontSize, ColorUtil.withAlphaFloat(ColorUtil.rgba(235, 238, 245, 235), rowAlpha * flashAlpha));
            }

            curY += (itemH + gap) * anim;
        }

        DrawBatcher.flushPending();
    }

    private List<MobEffectInstance> createDummyEffects() {
        List<MobEffectInstance> list = new ArrayList<>();
        MobEffectInstance speed = new MobEffectInstance(MobEffects.SPEED, 20 * 68, 1);
        if (speed instanceof IStatusEffectInstance inst) inst.setInitialDuration(20 * 90);
        list.add(speed);

        MobEffectInstance strength = new MobEffectInstance(MobEffects.STRENGTH, 20 * 58, 1);
        if (strength instanceof IStatusEffectInstance inst) inst.setInitialDuration(20 * 90);
        list.add(strength);

        MobEffectInstance weakness = new MobEffectInstance(MobEffects.WEAKNESS, 20 * 4, 0);
        if (weakness instanceof IStatusEffectInstance inst) inst.setInitialDuration(20 * 45);
        list.add(weakness);

        return list;
    }

    public static boolean isHarmful(MobEffectInstance effect) {
        if (effect == null || effect.getEffect() == null) return false;
        return effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL;
    }

    public static String formatEffectName(MobEffectInstance effect) {
        if (effect == null || effect.getEffect() == null) return "";
        String name = effect.getEffect().value().getDisplayName().getString();
        int amp = effect.getAmplifier();
        if (amp > 0) {
            return name + " " + toRoman(amp + 1);
        }
        return name;
    }

    private static String toRoman(int number) {
        return switch (number) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            case 5 -> "V";
            case 6 -> "VI";
            case 7 -> "VII";
            case 8 -> "VIII";
            case 9 -> "IX";
            case 10 -> "X";
            default -> String.valueOf(number);
        };
    }

    private String formatTimer(MobEffectInstance effect) {
        int duration = effect.getDuration();
        if ("Проценты".equalsIgnoreCase(timerFormat.get())) {
            int initial = 1;
            if (effect instanceof IStatusEffectInstance inst) {
                initial = inst.getInitialDuration();
            }
            if (initial <= 0) initial = Math.max(duration, 1);
            float progress = duration > 1000000 ? 1.0f : Math.clamp((float) duration / (float) initial, 0.0f, 1.0f);
            return Math.round(progress * 100.0f) + "%";
        } else {
            int sec = duration / 20;
            return duration > 1000000 ? "∞" : String.format("%d:%02d", sec / 60, sec % 60);
        }
    }

    private List<MobEffectInstance> collectEffects(Minecraft mc) {
        List<MobEffectInstance> list = new ArrayList<>();
        if (mc.player != null) {
            Collection<MobEffectInstance> playerEffects = mc.player.getActiveEffects();
            if (playerEffects != null) {
                list.addAll(playerEffects);
            }
        }
        return list;
    }

    public static int getEffectColor(MobEffectInstance effect) {
        var entry = effect.getEffect();
        if (entry.equals(MobEffects.STRENGTH)) {
            return 0xFFF97316;
        } else if (entry.equals(MobEffects.SPEED)) {
            return 0xFF38BDF8;
        } else if (entry.equals(MobEffects.REGENERATION) || entry.equals(MobEffects.HEALTH_BOOST)) {
            return 0xFF22C55E;
        } else if (entry.equals(MobEffects.HASTE) || entry.equals(MobEffects.ABSORPTION)) {
            return 0xFFFACC15;
        } else if (entry.equals(MobEffects.RESISTANCE)) {
            return 0xFF94A3B8;
        } else if (entry.equals(MobEffects.FIRE_RESISTANCE)) {
            return 0xFFFB923C;
        } else if (entry.equals(MobEffects.INVISIBILITY)) {
            return 0xFF818CF8;
        } else if (entry.value().getCategory() == MobEffectCategory.HARMFUL) {
            return 0xFFEF4444;
        }
        int c = entry.value().getColor();
        return 0xFF000000 | c;
    }

    public void renderChatOverlay(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        if (!isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return;
        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();

        var bounds = new HudSnapHelper.HudElementBounds("potion", lastX, lastY, lastW, lastH);
        int scalePercent = Math.round(scale.getValueFloat() * 100.0f);
        if (dragging) {
            onChatMouseDragged(mouseX, mouseY, 0);
            HudSnapHelper.renderDragOverlay(bounds, currentSnap, screenW, screenH, scalePercent);
        } else {
            HudSnapHelper.renderHoverOverlay(bounds, screenW, screenH, mouseX, mouseY, scalePercent);
        }

        if (contextMenu.isOpen()) {
            contextMenu.setScale(scale.getValueFloat());
            contextMenu.render(context, mouseX, mouseY);
        }
        DrawBatcher.flushPending();
    }

    public boolean onMouseScrolled(double mouseX, double mouseY, double amount) {
        if (!isEnabled()) return false;
        if (mouseX >= lastX - 4.0f && mouseX <= lastX + lastW + 4.0f
                && mouseY >= lastY - 4.0f && mouseY <= lastY + lastH + 4.0f) {
            double cur = scale.getValue();
            double next = Math.clamp(cur + (amount > 0 ? 0.05 : -0.05), 0.5, 1.5);
            next = Math.round(next * 100.0) / 100.0;
            scale.setValue(next);
            ConfigManager.save();
            return true;
        }
        return false;
    }

    public boolean onChatMouseClicked(double mouseX, double mouseY, int button) {
        if (!isEnabled()) return false;

        if (contextMenu.isOpen()) {
            contextMenu.setScale(scale.getValueFloat());
            if (contextMenu.mouseClicked(mouseX, mouseY, button)) {
                return true;
            }
        }

        boolean inside = mouseX >= lastX - 3.0f && mouseX <= lastX + lastW + 3.0f && mouseY >= lastY - 3.0f && mouseY <= lastY + lastH + 3.0f;
        if (inside) {
            if (button == 1) {
                contextMenu.openSmart("potion", lastX, lastY, lastW, lastH, (float) mouseX, (float) mouseY, scale.getValueFloat());
                return true;
            } else if (button == 0) {
                dragging = true;
                dragOffsetX = (float) mouseX - lastX;
                dragOffsetY = (float) mouseY - lastY;
                return true;
            }
        }

        return false;
    }

    public boolean onChatMouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && dragging) {
            dragging = false;
            currentSnap = null;
            ConfigManager.save();
            return true;
        }
        return false;
    }

    public boolean onChatMouseDragged(double mouseX, double mouseY, int button) {
        if (dragging && button == 0) {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.getWindow() == null) return false;
            int screenW = mc.getWindow().getGuiScaledWidth();
            int screenH = mc.getWindow().getGuiScaledHeight();

            float proposedX = (float) mouseX - dragOffsetX;
            float proposedY = (float) mouseY - dragOffsetY;

            HudSnapHelper.SnapResult snap = HudSnapHelper.calculateSnap("potion", proposedX, proposedY, lastW, lastH, screenW, screenH);
            this.currentSnap = snap;

            float maxAvailX = Math.max(1.0f, screenW - lastW);
            float maxAvailY = Math.max(1.0f, screenH - lastH);

            posX.setValue(Math.clamp(snap.snappedX / maxAvailX, 0.0, 1.0));
            posY.setValue(Math.clamp(snap.snappedY / maxAvailY, 0.0, 1.0));
            return true;
        }
        return false;
    }
}
