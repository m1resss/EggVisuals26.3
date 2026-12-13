package egg.client.module.render;

import egg.client.config.ConfigManager;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ModeSetting;
import egg.client.module.setting.SliderSetting;
import egg.client.render.Render2D;
import egg.client.render.hud.TargetLayout;
import egg.client.render.hud.HudContextMenu;
import egg.client.render.hud.HudCaptureSurface;
import egg.client.render.hud.HudSnapHelper;
import egg.client.render.hud.TargetPortrait;
import egg.client.render.msdf.Draw2DProcessor;
import egg.client.render.DynamicGuiTextures;
import egg.client.render.msdf.Fonts;
import egg.client.render.msdf.pipeline.DrawBatcher;
import egg.client.render.world.WorldTargetHudRenderer;
import egg.client.ui.ClickGuiScreen;
import egg.client.ui.theme.Theme;
import egg.client.util.ColorUtil;
import egg.client.util.EntityUtil;
import egg.client.util.RollingNumber;
import egg.client.util.animation.SpringAnimation;
import org.joml.Matrix3x2f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import egg.client.render.WorldMeshBuffer;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public class TargetHUD extends Module {

    private static TargetHUD instance;

    private static final Identifier HEART_ICON = Identifier.fromNamespaceAndPath("egg", "textures/hud/heart.png");
    private static final Identifier HEART_OUTLINE_ICON = Identifier.fromNamespaceAndPath("egg", "textures/icons/hud_heart_outline.png");
    private static final Identifier CROSS_ICON = Identifier.fromNamespaceAndPath("egg", "textures/icons/gui_cross.png");
    private static final String STYLE_CLASSIC = "Классик";
    private static final String STYLE_SPLIT = "Раздельный";
    private static final String STYLE_PULSE = "Пульс";
    private static final int PULSE_W = 166, PULSE_H = 48;
    private float pulseAge = 1f, pulseStrength, pulseOrigin, pulseHealth;

    private final ModeSetting style = new ModeSetting("Стиль", STYLE_CLASSIC, "Внешний вид Target HUD", STYLE_CLASSIC, STYLE_SPLIT, STYLE_PULSE, "Свой");
    private final ModeSetting mode = new ModeSetting("Режим", "В мире", "Расположение Target HUD", "В мире", "Экран");
    private final SliderSetting hudScale = new SliderSetting("Масштаб", 1.0, 0.5, 2.0, 0.05, "Масштаб Target HUD");
    private final SliderSetting opacity = new SliderSetting("Непрозрачность", 65.0, 10.0, 100.0, 5.0, "Прозрачность Target HUD (%)");
    private final SliderSetting targetTimeout = new SliderSetting("Таймаут цели", 3.0, 0.5, 8.0, 0.5, "Сколько секунд держать цель после отвода прицела");
    private final BooleanSetting onlyPlayers = new BooleanSetting("Только игроки", true, "Отображать карточку только для игроков");
    private final BooleanSetting hitParticles = new BooleanSetting("Партиклы при ударе", true, "Отображать вылетающие частицы на полоске здоровья при получении урона");
    private final BooleanSetting hudThemeGradient = new BooleanSetting("Градиент HUD", true, "Мягкий градиент по бокам карточки");
    private final SliderSetting hudGradientStrength = new SliderSetting("Сила градиента", 60.0, 5.0, 100.0, 5.0, "Интенсивность градиента");
    private final BooleanSetting eatIndicator = new BooleanSetting("Индикатор еды", true, "Отображать процесс еды и зелий поверх головы");
    private final BooleanSetting showDurabilityPercent = new BooleanSetting("Прочность в %", false, "Показывать процент прочности текстом поверх брони");
    private final BooleanSetting ghostBar = new BooleanSetting("Ghost Bar", true, "Призрачный след на полоске здоровья при получении урона");
    private final SliderSetting posX = new SliderSetting("X", 0.52, 0.0, 1.0, 0.001, "Позиция X");
    private final SliderSetting posY = new SliderSetting("Y", 0.68, 0.0, 1.0, 0.001, "Позиция Y");

    private ClientLevel presentedWorld;
    private LivingEntity currentTarget = null;
    private LivingEntity presentedTarget;
    private TargetPortrait presentedPortrait;
    private float presentedBaseScale = 1.0f;
    private float targetTimer = 0.0f;
    private float animAlpha = 0.0f;
    private float visualHp = 20.0f;
    private float ghostHp = 20.0f;
    private float ghostFreezeTimer = 0.0f;
    private float visualAbsorption = 0.0f;
    private long lastFrameNanos = 0L;
    private final SpringAnimation popSpring = new SpringAnimation(0.0f, 240.0f, 18.0f);

    private final WorldTargetHudRenderer worldRenderer = new WorldTargetHudRenderer();

    private boolean dragging = false;
    private float dragOffsetX = 0.0f;
    private float dragOffsetY = 0.0f;
    private final HudContextMenu contextMenu = new HudContextMenu("Target HUD");
    private HudSnapHelper.SnapResult currentSnap = null;

    private float lastRenderX = 0.0f;
    private float lastRenderY = 0.0f;
    private float lastRenderW = 134.0f;
    private float lastRenderH = 44.0f;
    private float animatedScreenY = -1.0f;

    public ModeSetting getMode() { return mode; }
    public float getLastX() { return lastRenderX; }
    public float getLastY() { return lastRenderY; }
    public float getLastW() { return lastRenderW; }
    public float getLastH() { return lastRenderH; }

    private final List<HitParticle> particles = new ArrayList<>();
    private LivingEntity lastDamageTarget = null;
    private float lastKnownHp = -1.0f;
    private int lastHurtTime = 0;

    private final RollingNumber hpRolling = new RollingNumber();
    private LivingEntity lastHpTarget = null;
    private final Matrix3x2f cardMat = new Matrix3x2f();

    private LivingEntity lastEatTarget = null;
    private float smoothEatProgress = 0.0f;
    private ItemStack lastEatStack = ItemStack.EMPTY;
    private float eatTimerSeconds = 0.0f;

    public TargetHUD() {
        super("Target HUD", "Показывает здоровье, броню и имя противника в прицеле", Category.ESP);
        instance = this;

        posX.setVisible(() -> false);
        posY.setVisible(() -> false);
        ghostBar.setVisible(() -> !style.is(STYLE_SPLIT));

        contextMenu.addMode("Стиль", () -> style.get(), () -> style.cycle());
        contextMenu.addMode("Режим", () -> mode.get(), () -> mode.cycle());
        contextMenu.addToggle("Только игроки", () -> onlyPlayers.isEnabled(), () -> onlyPlayers.toggle());
        contextMenu.addToggle("Частицы удара", () -> hitParticles.isEnabled(), () -> hitParticles.toggle());
        contextMenu.addToggle("Градиент HUD", () -> hudThemeGradient.isEnabled(), () -> hudThemeGradient.toggle());
        contextMenu.addToggle("Индикатор еды", () -> eatIndicator.isEnabled(), () -> eatIndicator.toggle());
        contextMenu.addToggle("Прочность в %", () -> showDurabilityPercent.isEnabled(), () -> showDurabilityPercent.toggle());
        contextMenu.addToggle("Ghost Bar", () -> ghostBar.isEnabled(), () -> ghostBar.toggle());

        addSettings(style, mode, hudScale, opacity, targetTimeout, onlyPlayers, hitParticles, hudThemeGradient, hudGradientStrength, eatIndicator, showDurabilityPercent, ghostBar, posX, posY);
    }

    public static TargetHUD getInstance() {
        return instance;
    }

    @Override
    public void onDisable() {
        super.onDisable();
        this.animatedScreenY = -1.0f;
        this.particles.clear();
        this.lastDamageTarget = null;
        this.lastKnownHp = -1.0f;
        this.lastHpTarget = null;
        this.hpRolling.reset(-1);
        this.popSpring.setValue(0.0f);
        this.lastEatTarget = null;
        this.smoothEatProgress = 0.0f;
        this.lastEatStack = ItemStack.EMPTY;
        this.eatTimerSeconds = 0.0f;
        this.worldRenderer.close();
        this.presentedWorld = null;
        this.currentTarget = null;
        this.presentedTarget = null;
        this.presentedPortrait = null;
        this.targetTimer = 0.0f;
        this.animAlpha = 0.0f;
    }

    public void render(GuiGraphicsExtractor context, DeltaTracker tickCounter) {
        if (!isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        boolean inGui = mc.gui.screen() instanceof ClickGuiScreen || (mc.gui.screen() instanceof ChatScreen || mc.gui.screen() instanceof egg.client.ui.HudEditorScreen);
        if (mode.is("В мире") && !inGui) return;
        Display display = updateDisplay(mc, inGui, false);
        if (display == null) return;
        LivingEntity renderTarget = display.target;
        boolean shown = display.shown;
        float maxHealth = display.maxHealth;
        float actualAbsorption = display.absorption;
        float dt = display.dt;

        boolean splitStyle = style.is(STYLE_SPLIT);
        boolean pulse = style.is(STYLE_PULSE) || style.is("Свой");
        float cardW = pulse ? PULSE_W : splitStyle ? 153.0f : 134.0f;
        float cardH = pulse ? PULSE_H : splitStyle ? 34.0f : 44.0f;
        float cardRadius = splitStyle ? 7.5f : 12.0f;
        float baseScale = shown ? hudScale.getValueFloat() : presentedBaseScale;
        if (pulse) {
            baseScale = Math.min(baseScale, (mc.getWindow().getGuiScaledWidth() - 9f) / (cardW * 1.1f));
        }
        float scale = baseScale * popScale(splitStyle);

        float cardX;
        float cardY;

        if (!shown) {
            cardX = lastRenderX + (lastRenderW - cardW * scale) * 0.5f;
            cardY = lastRenderY + (lastRenderH - cardH * scale) * 0.5f;
        } else {

            float screenW = mc.getWindow().getGuiScaledWidth();
            float screenH = mc.getWindow().getGuiScaledHeight();

            float rawX = posX.getValueFloat() * (screenW - cardW * scale);
            float rawY = posY.getValueFloat() * (screenH - cardH * scale);
            cardX = Math.clamp(rawX, 4.0f, screenW - cardW * scale - 4.0f);
            cardY = Math.clamp(rawY, 4.0f, screenH - cardH * scale - 4.0f);

            Interface iface = Interface.getInstance();
            float targetY = iface != null ? iface.getAdjustedY(cardX, cardY, cardW * scale, cardH * scale) : cardY;
            if (dragging || animatedScreenY < 0.0f) {
                animatedScreenY = dragging ? cardY : targetY;
            } else if (Math.abs(animatedScreenY - targetY) > 0.1f) {
                animatedScreenY += (targetY - animatedScreenY) * 0.25f;
            } else {
                animatedScreenY = targetY;
            }
            cardY = animatedScreenY;
        }

        if (shown) presentedBaseScale = baseScale;
        this.lastRenderX = cardX;
        this.lastRenderY = cardY;
        this.lastRenderW = cardW * scale;
        this.lastRenderH = cardH * scale;

        if (pulse) {
            if (style.is("Свой")) renderCustomCard(context, display, cardX, cardY, scale, animAlpha);
            else renderPulseCard(context, display, cardX, cardY, scale, animAlpha);
        } else if (splitStyle) {
            renderSplitCard(context, renderTarget, cardX, cardY, cardW, cardH, scale, animAlpha, maxHealth, actualAbsorption, dt);
        } else {
            renderCard(context, renderTarget, cardX, cardY, cardW, cardH, cardRadius, scale, animAlpha, maxHealth, actualAbsorption, dt);
        }
    }

    public void renderWorld(Camera camera, float tickDelta, WorldMeshBuffer consumers) {
        Minecraft mc = Minecraft.getInstance();
        if (!isEnabled() || !mode.is("В мире") || mc.player == null || mc.level == null
                || mc.gui.hud.isHidden() || mc.gui.screen() != null) return;
        Display display = updateDisplay(mc, false, true);
        if (display == null || display.target == mc.player) {
            worldRenderer.reset();
            return;
        }
        boolean split = style.is(STYLE_SPLIT);
        boolean pulse = style.is(STYLE_PULSE) || style.is("Свой");
        int width = pulse ? PULSE_W : split ? 153 : 134;
        int height = pulse ? PULSE_H : split ? 34 : 44;
        int inset = WorldTargetHudRenderer.PADDING;
        boolean worldBlur = Interface.isHudBlurEnabled() && (!style.is("Свой") || (layout.background.get() && layout.blur.get()));
        consumers.endBatch();
        worldRenderer.render(camera, tickDelta, display.target, width, height,
                hudScale.getValueFloat() * popScale(split), animAlpha, worldBlur, context -> {
                    if (pulse) {
                        if (style.is("Свой")) renderCustomCard(context, display, inset, inset, 1, 1);
                        else renderPulseCard(context, display, inset, inset, 1f, 1f);
                    } else if (split) {
                        renderSplitCard(context, display.target, inset, inset, width, height,
                                1f, 1f, display.maxHealth, display.absorption, display.dt);
                    } else {
                        renderCard(context, display.target, inset, inset, width, height, 12f,
                                1f, 1f, display.maxHealth, display.absorption, display.dt);
                    }
                });
    }

    private float popScale(boolean split) {
        float amount = split ? 0.17f : 0.10f;
        return 1f - amount + amount * popSpring.get();
    }

    private Display updateDisplay(Minecraft mc, boolean inGui, boolean inWorld) {
        long now = System.nanoTime();
        if (lastFrameNanos == 0L) lastFrameNanos = now;
        float dt = (float) ((now - lastFrameNanos) * 1e-9);
        lastFrameNanos = now;
        if (dt <= 0.0f || dt > 0.1f) dt = 0.016f;

        if (presentedWorld != mc.level) {
            currentTarget = null;
            presentedTarget = null;
            presentedPortrait = null;
            targetTimer = 0.0f;
            animAlpha = 0.0f;
            popSpring.setValue(0.0f);
            presentedWorld = mc.level;
            worldRenderer.reset();
        }

        updateTargetAcquisition(mc, dt);
        LivingEntity candidate = currentTarget != null && currentTarget.isAlive() ? currentTarget : inGui ? mc.player : null;
        boolean shown = candidate != null && (!inWorld || !isOccludedByWall(mc, candidate));

        if (shown) {
            animAlpha = Math.min(1.0f, animAlpha + dt * 7.0f);
            popSpring.setTarget(1.0f);
            if (presentedTarget != candidate || candidate instanceof Player) {
                presentedPortrait = TargetPortrait.of(candidate);
            }
            presentedTarget = candidate;
        } else {
            animAlpha = Math.max(0.0f, animAlpha - dt * 4.3f);
            popSpring.setTarget(0.0f);
        }

        popSpring.update(dt);
        if (animAlpha <= 0.01f || presentedTarget == null) {
            if (!shown) {
                presentedTarget = null;
                presentedPortrait = null;
            }
            return null;
        }
        LivingEntity renderTarget = presentedTarget;

        float maxHealth = Math.max(1.0f, renderTarget.getMaxHealth());
        float actualHealth = Math.clamp(renderTarget.getHealth(), 0.0f, maxHealth);
        float actualAbsorption = Math.max(0.0f, renderTarget.getAbsorptionAmount());

        if (lastHpTarget != renderTarget) {
            pulseAge = 1f;
            pulseHealth = actualHealth + actualAbsorption;
            visualAbsorption = actualAbsorption;
            particles.clear();
            lastHpTarget = renderTarget;
            visualHp = actualHealth;
            ghostHp = actualHealth;
            ghostFreezeTimer = 0.0f;
            hpRolling.reset((int) Math.ceil(actualHealth));
        } else {
            if (actualHealth < visualHp - 0.05f) {
                ghostFreezeTimer = 0.35f;
            } else if (actualHealth > visualHp + 0.05f) {
                ghostHp = actualHealth;
                ghostFreezeTimer = 0.0f;
            }

            visualHp += (actualHealth - visualHp) * Math.min(1.0f, dt * 16.0f);

            if (ghostFreezeTimer > 0.0f) {
                ghostFreezeTimer -= dt;
            } else {
                ghostHp += (visualHp - ghostHp) * Math.min(1.0f, dt * 4.5f);
            }
            if (Math.abs(ghostHp - visualHp) < 0.05f) {
                ghostHp = visualHp;
            }
        }
        pulseAge = Math.min(1f, pulseAge + dt);
        float loss = pulseHealth - actualHealth - actualAbsorption;
        if (loss > 0.01f) {
            pulseAge = 0f;
            pulseStrength = Math.clamp(0.35f + loss / maxHealth * 2f, 0f, 1f);
            pulseOrigin = actualHealth / maxHealth;
        }
        pulseHealth = actualHealth + actualAbsorption;
        visualAbsorption += (actualAbsorption - visualAbsorption) * Math.min(1.0f, dt * 10.0f);

        return new Display(renderTarget, shown, maxHealth, actualAbsorption, dt);
    }

    private record Display(LivingEntity target, boolean shown, float maxHealth, float absorption, float dt) {}

    private void renderCard(GuiGraphicsExtractor context, LivingEntity target, float x, float y, float w, float h,
                            float radius, float scale, float alpha, float maxHp, float absorption, float dt) {
        Matrix3x2f mat = null;
        boolean customScale = Math.abs(scale - 1.0f) > 0.001f;
        if (customScale) {
            mat = this.cardMat.identity();
            mat.translate(x, y);
            mat.scale(scale, scale);
            mat.translate(-x, -y);

            context.pose().pushMatrix();
            context.pose().translate(x, y);
            context.pose().scale(scale, scale);
            context.pose().translate(-x, -y);
        }

        float op = opacity.getValueFloat() / 100.0f;
        int bgAlpha = (int) (200.0f * alpha * op);
        int borderAlpha = (int) (Math.max(16.0f, 32.0f * op) * alpha);

        int bgColor = ColorUtil.rgba(3, 11, 14, bgAlpha);
        int borderColor = ColorUtil.rgba(255, 255, 255, borderAlpha);

        Interface.drawHudShadow(mat, x, y, w, h, radius, alpha * op, 1f);
        if (!HudCaptureSurface.isActive()) Draw2DProcessor.INSTANCE.drawPanelBlur(mat, x, y, w, h, radius, alpha);
        Draw2DProcessor.INSTANCE.drawRect(mat, x, y, w, h, radius, bgColor);
        Draw2DProcessor.INSTANCE.drawOutline(mat, x, y, w, h, radius, 0.8f, borderColor);

        if (hudThemeGradient.isEnabled()) {
            Interface iface = Interface.getInstance();
            int gradC = iface != null ? iface.computeHudGradientColor(hudGradientStrength.getValueFloat(), alpha * op)
                    : ColorUtil.rgba(168, 85, 247, (int) ((hudGradientStrength.getValueFloat() / 100.0f) * 45.0f * alpha * op));
            Draw2DProcessor.INSTANCE.drawGradient(mat, x, y, w, h, radius, gradC, 0x00000000, 0x00000000, gradC);
        }
        DrawBatcher.flushPending();
        if (hudThemeGradient.isEnabled() && alpha > 0.15f) {
            Render2D.drawDiagonalSheen(context, x, y, w, h, radius, 0L, alpha);
        }

        Minecraft mc = Minecraft.getInstance();

        if (lastEatTarget != target) {
            lastEatTarget = target;
            smoothEatProgress = 0.0f;
            lastEatStack = ItemStack.EMPTY;
            eatTimerSeconds = 0.0f;
        }

        boolean eating = false;
        ItemStack activeStack = target.isUsingItem() ? target.getUseItem() : ItemStack.EMPTY;
        if (activeStack.isEmpty() && target.isUsingItem()) {
            if (isConsumable(target.getMainHandItem())) {
                activeStack = target.getMainHandItem();
            } else if (isConsumable(target.getOffhandItem())) {
                activeStack = target.getOffhandItem();
            }
        }
        if (target.isUsingItem() && isConsumable(activeStack)) {
            eating = true;
            lastEatStack = activeStack.copy();
            int timeLeft = target.getUseItemRemainingTicks();
            if (timeLeft > 0) {
                float tickDelta = (mc != null && mc.getDeltaTracker() != null) ? mc.getDeltaTracker().getGameTimeDeltaPartialTick(false) : 0.0f;
                eatTimerSeconds = Math.max(0.0f, (float) timeLeft - tickDelta) * 0.05f;
            } else {
                if (eatTimerSeconds <= 0.0f) {
                    int maxTime = lastEatStack.getUseDuration(target);
                    eatTimerSeconds = (maxTime > 0 ? maxTime : 32) * 0.05f;
                } else {
                    eatTimerSeconds = Math.max(0.0f, eatTimerSeconds - dt);
                }
            }
        } else {
            eatTimerSeconds = Math.max(0.0f, eatTimerSeconds - dt);
        }

        float targetEatProgress = (eating && eatIndicator.get()) ? 1.0f : 0.0f;
        if (smoothEatProgress < targetEatProgress) {
            smoothEatProgress = Math.min(targetEatProgress, smoothEatProgress + dt * 10.0f);
        } else if (smoothEatProgress > targetEatProgress) {
            smoothEatProgress = Math.max(targetEatProgress, smoothEatProgress - dt * 8.0f);
        }
        if (smoothEatProgress <= 0.001f) {
            smoothEatProgress = 0.0f;
            if (!eating) {
                lastEatStack = ItemStack.EMPTY;
                eatTimerSeconds = 0.0f;
            }
        }

        float headSize = 30.0f;
        float headX = x + 7.0f;
        float headY = y + 7.0f;
        float headRadius = 7.0f;

        int headBgColor = ColorUtil.rgba(30, 30, 36, (int) (240 * alpha));
        if (target.hurtTime > 0) {
            float hurtFactor = target.hurtTime / 10.0f;
            headBgColor = ColorUtil.interpolate(headBgColor, ColorUtil.rgba(220, 30, 30, (int) (240 * alpha)), hurtFactor);
        }
        Draw2DProcessor.INSTANCE.drawRect(mat, headX, headY, headSize, headSize, headRadius, headBgColor);

        if (smoothEatProgress > 0.01f) {
            renderBlurredHead(mat, presentedPortrait, target, headX, headY, headSize, headRadius, alpha, smoothEatProgress);
        } else {
            presentedPortrait.draw(mat, target, headX, headY, headSize, headRadius, alpha);
        }

        if (smoothEatProgress > 0.01f && !lastEatStack.isEmpty()) {
            DrawBatcher.flushPending();

            float itemScale = 0.82f * (0.85f + 0.15f * smoothEatProgress) * alpha;
            float itemCx = headX + headSize * 0.5f;
            float itemCy = headY + 8.5f;

            context.pose().pushMatrix();
            context.pose().translate(itemCx, itemCy);
            context.pose().scale(itemScale, itemScale);
            context.pose().translate(-8.0f, -8.0f);
            context.item(lastEatStack, 0, 0);
            context.pose().popMatrix();

            String timerStr = String.format(Locale.US, "%.2fсек", Math.max(0.0f, eatTimerSeconds));
            float tw = Fonts.b.a(timerStr, 7.0f);
            float pillW = tw + 4.0f;
            float pillH = 7.5f;
            float pillX = headX + (headSize - pillW) * 0.5f;
            float pillY = headY + 19.5f;

            int pillBg = ColorUtil.rgba(8, 8, 12, (int) (185 * smoothEatProgress * alpha));
            Draw2DProcessor.INSTANCE.drawRect(mat, pillX, pillY, pillW, pillH, 2.5f, pillBg);

            int textCol = ColorUtil.rgba(255, 255, 255, (int) (245 * smoothEatProgress * alpha));
            Fonts.b.a(mat, timerStr, headX + (headSize - tw) * 0.5f, pillY + 0.5f, 7.0f, textCol);
        }

        float textX = x + 43.0f;
        float contentW = 84.0f;
        float rightX = textX + contentW;
        float topY = y + 5.5f;

        int curHp = (int) Math.ceil(target.getHealth());
        if (lastHpTarget != target) {
            lastHpTarget = target;
            hpRolling.reset(curHp);
        } else {
            hpRolling.update(curHp);
        }

        String hpValueStr = String.valueOf(curHp);
        float hpValW = Fonts.b.a(hpValueStr, 9.5f);
        float hpSuffixW = Fonts.b.a("hp", 6.5f);
        String absStr = absorption > 0.0f ? " +" + String.format("%.0f", Math.ceil(absorption)) : "";
        float absTextW = absorption > 0.0f ? Fonts.b.a(absStr, 8.5f) : 0.0f;
        float hpTotalW = hpValW + hpSuffixW + (absorption > 0.0f ? 2.0f + absTextW : 0.0f);
        float hpStartX = rightX - hpTotalW;

        int hpTextColor = ColorUtil.rgba(255, 255, 255, (int) (240 * alpha));
        hpRolling.render(mat, hpStartX, topY, 9.5f, hpTextColor, 1.0f);

        int hpSuffixColor = ColorUtil.rgba(156, 163, 175, (int) (210 * alpha));
        Fonts.b.a(mat, "hp", hpStartX + hpValW + 0.5f, topY + 2.5f, 6.5f, hpSuffixColor);

        if (absorption > 0.0f) {
            int absTextColor = ColorUtil.rgba(255, 215, 0, (int) (255 * alpha));
            Fonts.b.a(mat, absStr, hpStartX + hpValW + hpSuffixW + 2.0f, topY + 1.0f, 8.5f, absTextColor);
        }

        String name = target.getName().getString();
        if (egg.client.module.misc.Globals.isEggUser(target)) {
            name = "🥚 " + name;
        }
        float availNameW = hpStartX - textX - 4.0f;
        String displayName = name;
        if (Fonts.b.a(displayName, 9.5f) > availNameW) {
            while (displayName.length() > 3 && Fonts.b.a(displayName + "...", 9.5f) > availNameW) {
                displayName = displayName.substring(0, displayName.length() - 1);
            }
            displayName += "...";
        }
        int nameColor = ColorUtil.rgba(255, 255, 255, (int) (255 * alpha));
        Fonts.b.a(mat, displayName, textX, topY, 9.5f, nameColor);

        ItemStack[] equipStacks = new ItemStack[] {
            target.getItemBySlot(EquipmentSlot.HEAD),
            target.getItemBySlot(EquipmentSlot.CHEST),
            target.getItemBySlot(EquipmentSlot.LEGS),
            target.getItemBySlot(EquipmentSlot.FEET),
            target.getMainHandItem()
        };

        float equipY = y + 16.0f;
        float slotW = 14.0f;
        float slotH = 14.0f;
        float slotGap = 3.0f;
        float slotSep = 5.0f;

        for (int i = 0; i < 5; i++) {
            ItemStack stack = equipStacks[i];
            float slotX = textX + i * (slotW + slotGap) + (i == 4 ? (slotSep - slotGap) : 0.0f);
            boolean empty = stack == null || stack.isEmpty();
            int slotBg = ColorUtil.rgba(255, 255, 255, (int) ((empty ? 6 : 13) * alpha));
            int slotBorder = ColorUtil.rgba(255, 255, 255, (int) ((empty ? 12 : 24) * alpha));
            Draw2DProcessor.INSTANCE.drawRect(mat, slotX, equipY, slotW, slotH, 2.5f, slotBg);
            Draw2DProcessor.INSTANCE.drawOutline(mat, slotX, equipY, slotW, slotH, 2.5f, 0.6f, slotBorder);
        }

        for (int i = 0; i < 5; i++) {
            ItemStack stack = equipStacks[i];
            if (stack == null || stack.isEmpty()) continue;
            float slotX = textX + i * (slotW + slotGap) + (i == 4 ? (slotSep - slotGap) : 0.0f);

            if (stack.isDamageableItem() && stack.getMaxDamage() > 0) {
                int maxDmg = stack.getMaxDamage();
                int curDmg = stack.getDamageValue();
                int curDurability = Math.max(0, maxDmg - curDmg);
                float durRatio = Math.clamp((float) curDurability / (float) maxDmg, 0.0f, 1.0f);

                if (durRatio < 1.0f) {
                    float barX = slotX + 1.2f;
                    float barY = equipY + slotH - 1.6f;
                    float barWidth = slotW - 2.4f;
                    float barHeight = 1.0f;

                    int durColor;
                    if (durRatio > 0.5f) {
                        durColor = ColorUtil.interpolate(0xFFFFD700, 0xFF33FF55, (durRatio - 0.5f) * 2.0f);
                    } else {
                        durColor = ColorUtil.interpolate(0xFFFF3333, 0xFFFFD700, durRatio * 2.0f);
                    }

                    Draw2DProcessor.INSTANCE.drawRect(mat, barX, barY, barWidth, barHeight, 0.5f, ColorUtil.rgba(0, 0, 0, (int) (180 * alpha)));
                    Draw2DProcessor.INSTANCE.drawRect(mat, barX, barY, Math.max(1.0f, barWidth * durRatio), barHeight, 0.5f, ColorUtil.withAlpha(durColor, (int) (240 * alpha)));
                }
            }
        }

        DrawBatcher.flushPending();

        for (int i = 0; i < 5; i++) {
            ItemStack stack = equipStacks[i];
            if (stack == null || stack.isEmpty()) continue;
            float slotX = textX + i * (slotW + slotGap) + (i == 4 ? (slotSep - slotGap) : 0.0f);
            float itemCx = slotX + slotW * 0.5f;
            float itemCy = equipY + 6.0f;
            float itemScale = 0.60f * alpha;

            context.pose().pushMatrix();
            context.pose().translate(itemCx, itemCy);
            context.pose().scale(itemScale, itemScale);
            context.pose().translate(-8.0f, -8.0f);
            context.item(stack, 0, 0);
            context.pose().popMatrix();
        }

        for (int i = 0; i < 5; i++) {
            ItemStack stack = equipStacks[i];
            if (stack == null || stack.isEmpty()) continue;
            float slotX = textX + i * (slotW + slotGap) + (i == 4 ? (slotSep - slotGap) : 0.0f);

            if (stack.isDamageableItem() && stack.getMaxDamage() > 0) {
                int maxDmg = stack.getMaxDamage();
                int curDmg = stack.getDamageValue();
                int curDurability = Math.max(0, maxDmg - curDmg);
                float durRatio = Math.clamp((float) curDurability / (float) maxDmg, 0.0f, 1.0f);

                if (showDurabilityPercent.isEnabled() && durRatio < 1.0f) {
                    int pct = (int) Math.round(durRatio * 100.0f);
                    String pctStr = pct + "%";
                    float textScale = 0.55f;
                    int textW = mc.font.width(pctStr);
                    int textH = mc.font.lineHeight;

                    int durColor;
                    if (durRatio > 0.5f) {
                        durColor = ColorUtil.interpolate(0xFFFFD700, 0xFF33FF55, (durRatio - 0.5f) * 2.0f);
                    } else {
                        durColor = ColorUtil.interpolate(0xFFFF3333, 0xFFFFD700, durRatio * 2.0f);
                    }
                    int pctColor = ColorUtil.withAlpha(durColor, (int) (255 * alpha));

                    context.pose().pushMatrix();
                    context.pose().translate(slotX + slotW * 0.5f, equipY + 6.0f);
                    context.pose().scale(textScale, textScale);
                    context.text(mc.font, pctStr, -textW / 2, -textH / 2, pctColor);
                    context.pose().popMatrix();
                }
            } else if (stack.getCount() > 1) {
                String countStr = String.valueOf(stack.getCount());
                float countScale = 0.55f;
                int cw = mc.font.width(countStr);
                int ch = mc.font.lineHeight;
                int countColor = ColorUtil.rgba(255, 255, 255, (int) (245 * alpha));

                context.pose().pushMatrix();
                context.pose().translate(slotX + slotW - 1.0f - (cw * countScale), equipY + slotH - 1.5f - (ch * countScale));
                context.pose().scale(countScale, countScale);
                context.text(mc.font, countStr, 0, 0, countColor);
                context.pose().popMatrix();
            }
        }

        float barX = textX;
        float barY = y + 33.0f;
        float barW = contentW;
        float barH = 4.0f;
        float barRadius = 2.0f;

        int trackColor = ColorUtil.rgba(255, 255, 255, (int) (38 * alpha));
        Draw2DProcessor.INSTANCE.drawRect(mat, barX, barY, barW, barH, barRadius, trackColor);

        int themeCol1 = Theme.getGradient1();
        int themeCol2 = Theme.getGradient2();
        int themeFill1 = ColorUtil.withAlpha(themeCol1, (int) (255 * alpha));
        int themeFill2 = ColorUtil.withAlpha(themeCol2, (int) (255 * alpha));

        float totalMax = maxHp + Math.max(0.0f, visualAbsorption);
        float baseRatio = Math.clamp(visualHp / totalMax, 0.0f, 1.0f);
        float baseW = barW * baseRatio;

        float ghostRatio = Math.clamp(ghostHp / totalMax, 0.0f, 1.0f);
        float ghostW = barW * ghostRatio;

        if (ghostBar.isEnabled() && ghostW > 1.0f) {
            int darkCol1 = ColorUtil.lerp(themeCol1, 0xFF000000, 0.65f);
            int darkCol2 = ColorUtil.lerp(themeCol2, 0xFF000000, 0.65f);
            int ghostFill1 = ColorUtil.withAlpha(darkCol1, (int) (230 * alpha));
            int ghostFill2 = ColorUtil.withAlpha(darkCol2, (int) (230 * alpha));
            Draw2DProcessor.INSTANCE.drawGradient(mat, barX, barY, ghostW, barH, barRadius, ghostFill1, ghostFill2, ghostFill1, ghostFill2);
        }

        if (baseW > 1.0f) {
            Draw2DProcessor.INSTANCE.drawGradient(mat, barX, barY, baseW, barH, barRadius, themeFill1, themeFill2, themeFill1, themeFill2);
        }

        float tipX = barX + baseW;
        float tipY = barY + barH / 2.0f;

        if (visualAbsorption > 0.01f) {
            float absRatio = Math.clamp(visualAbsorption / totalMax, 0.0f, 1.0f - baseRatio);
            float absW = Math.max(3.0f, barW * absRatio);
            float absX = barX + baseW;
            tipX = absX + absW;

            int goldCol1 = ColorUtil.rgba(255, 215, 0, (int) (255 * alpha));
            int goldCol2 = ColorUtil.rgba(255, 179, 0, (int) (255 * alpha));
            Draw2DProcessor.INSTANCE.drawGradient(mat, absX, barY, absW, barH, barRadius, goldCol1, goldCol2, goldCol1, goldCol2);
        }

        float curActualHp = target.getHealth();
        int curHurt = target.hurtTime;
        if (lastDamageTarget != target || lastKnownHp < 0.0f) {
            lastDamageTarget = target;
            lastKnownHp = curActualHp;
            lastHurtTime = curHurt;
        } else {
            float diff = lastKnownHp - curActualHp;
            boolean damaged = diff > 0.01f || (curHurt > 0 && lastHurtTime == 0);
            if (damaged && hitParticles.get()) {
                spawnDamageParticles(tipX, tipY, Math.max(diff, 1.0f));
            }
            lastKnownHp = curActualHp;
            lastHurtTime = curHurt;
        }

        if (!particles.isEmpty()) {
            final float deltaSec = dt;
            particles.removeIf(p -> !p.update(deltaSec));
            if (hitParticles.get()) {
                for (HitParticle p : particles) {
                    p.render(mat, alpha);
                }
            } else {
                particles.clear();
            }
        }

        DrawBatcher.flushPending();
        if (customScale) {
            context.pose().popMatrix();
        }
    }

    public final TargetLayout layout = new TargetLayout(this);

    public void editLayout() { style.set("Свой"); }

    public void previewLayout(GuiGraphicsExtractor context,float x,float y,float scale) {
        Display d=updateDisplay(Minecraft.getInstance(),true,false);
        if(d!=null) renderCustomCard(context,d,x,y,scale,1);
    }

    private void renderCustomCard(GuiGraphicsExtractor ctx,Display d,float x,float y,float scale,float alpha){
        Minecraft mc=Minecraft.getInstance();
        LivingEntity target=d.target;
        updateEatState(target,d.dt,mc);
        var draw=Draw2DProcessor.INSTANCE;
        Matrix3x2f mat=cardMat.identity().translate(x,y).scale(scale);
        float radius=layout.rounding.getValueFloat();
        float op=opacity.getValueFloat()*.01f*alpha;
        int accent=Theme.getAccent();
        float hp=Math.clamp(visualHp/d.maxHealth,0f,1f);
        int color=ColorUtil.lerp(0xFFFF5569,accent,Math.clamp((hp-.12f)*3.3f,0f,1f));
        if(layout.background.get()){
            Interface.drawHudShadow(mat,0,0,PULSE_W,PULSE_H,radius,op*layout.shadow.getValueFloat()*.01f,1f);
            if(layout.blur.get() && !HudCaptureSurface.isActive()) draw.drawPanelBlur(mat,0,0,PULSE_W,PULSE_H,radius,alpha);
            draw.drawRect(mat,0,0,PULSE_W,PULSE_H,radius,ColorUtil.withAlphaFloat(layout.useFill.get()?layout.fill.get():0xFF090B13,op));
            if(hudThemeGradient.get()){
                int glow=ColorUtil.withAlphaFloat(accent,op*hudGradientStrength.getValueFloat()*.004f);
                draw.drawGradient(mat,0,0,PULSE_W,PULSE_H,radius,glow,0,glow,0);
            }
            if(layout.line.get()>0)draw.drawOutline(mat,0,0,PULSE_W,PULSE_H,radius,layout.line.getValueFloat(),layout.outline(alpha));
        }
        int white=ColorUtil.withAlphaFloat(0xFFF9FAFF,alpha);
        for(int i=0;i<layout.parts.length;i++){
            TargetLayout.Part p=layout.parts[i];
            if(!p.visible.get()) continue;
            float px=x+p.left()*scale,py=y+p.top()*scale,k=scale*p.scale.getValueFloat();
            mat.identity().translate(px,py).scale(k);
            ctx.pose().pushMatrix();
            try{
                ctx.pose().translate(px,py);
                ctx.pose().scale(k,k);
                switch(i){
                    case 0 -> drawPortrait(ctx,mat,target,0,0,p.width,Math.min(18,radius*.85f),alpha);
                    case 1 -> {
                        String name=target.getName().getString();
                        if(Fonts.b.a(name,10)>p.width){
                            while(!name.isEmpty() && Fonts.b.a(name+"...",10)>p.width)
                                name=name.substring(0,name.offsetByCodePoints(name.length(),-1));
                            name+="...";
                        }
                        Fonts.b.a(mat,name,0,Fonts.b.a(10f,5.5f),10f,white);
                    }
                    case 2 -> {
                        String value=Integer.toString((int)Math.ceil(target.getHealth()+d.absorption));
                        float fs=Math.min(11f,220f/Math.max(1f,Fonts.b.a(value,11f)));
                        float start=p.width-Fonts.b.a(value,fs);
                        draw.a(mat,DynamicGuiTextures.getSmoothHeart(),start-11,1.5f,8,8,0,
                                ColorUtil.withAlphaFloat(d.absorption>0?0xFFFFD469:color,alpha));
                        Fonts.b.a(mat,value,start,Fonts.b.a(fs,5.5f),fs,white);
                    }
                    case 3 -> {
                        draw.drawRect(mat,0,0,p.width,4,2,ColorUtil.withAlphaFloat(0x38FFFFFF,alpha));
                        float trail=Math.clamp(ghostHp/d.maxHealth,0f,1f);
                        if(ghostBar.get() && trail>hp)
                            draw.drawRect(mat,0,0,p.width*trail,4,2,ColorUtil.withAlphaFloat(0x99FF6877,alpha));
                        if(hp>0){
                            int start=ColorUtil.withAlphaFloat(color,alpha);
                            int end=ColorUtil.withAlphaFloat(ColorUtil.lerp(color,0xFFFFFFFF,.54f),alpha);
                            draw.drawGradient(mat,0,0,p.width*hp,4,Math.min(2,p.width*hp/2),start,end,start,end);
                            drawDamage(mat,target,p.width*hp,2,d.dt,alpha);
                        }
                    }
                    case 4 -> drawGear(ctx,mat,target,0,0,alpha,d.dt,0,0,true);
                    case 5 -> {
                        var info=mc.getConnection()==null?null:mc.getConnection().getPlayerInfo(target.getUUID());
                        int ping=info==null?-1:info.getLatency();
                        int c=ColorUtil.withAlphaFloat(ping<0?0xFF999EAE:ping<100?0xFF78E7B5:ping<200?0xFFFFD27A:0xFFFF6578,alpha);
                        for(int j=0;j<3;j++) draw.drawRect(mat,j*2.7f,7-j*2,1.8f,2+j*2,.7f,c);
                        Fonts.b.a(mat,ping<0?"-":String.valueOf(Math.min(999,ping)),9,Fonts.b.a(8f,5.5f),8f,white);
                    }
                }
            }finally{ ctx.pose().popMatrix(); }
        }
    }

    private void renderPulseCard(GuiGraphicsExtractor context, Display d, float x, float y, float scale, float alpha) {
        Minecraft mc = Minecraft.getInstance();
        LivingEntity target = d.target;
        updateEatState(target, d.dt, mc);
        Matrix3x2f mat = cardMat.identity().translate(x, y).scale(scale);
        Draw2DProcessor draw = Draw2DProcessor.INSTANCE;
        float op = opacity.getValueFloat() * 0.01f * alpha;
        float hp = Math.clamp(visualHp / d.maxHealth, 0f, 1f);
        float hurt = Math.max(0f, 1f - pulseAge * 3f) * pulseStrength;
        int accent = ColorUtil.lerp(Theme.getAccent(), 0xFFFFFFFF, 0.22f);
        int vital = ColorUtil.lerp(0xFFFF677B, accent, Math.clamp((hp - 0.15f) * 4f, 0f, 1f));
        context.pose().pushMatrix();
        try {
            context.pose().translate(x, y);
            context.pose().scale(scale, scale);
            Interface.drawHudShadow(mat, 0, 0, PULSE_W, PULSE_H, 12, op, 1f);
            if (!HudCaptureSurface.isActive()) draw.drawPanelBlur(mat, 0, 0, PULSE_W, PULSE_H, 12, alpha);
            draw.drawRect(mat, 0, 0, PULSE_W, PULSE_H, 12, ColorUtil.withAlphaFloat(0xFF030B12, op));
            if (hudThemeGradient.isEnabled()) {
                int tint = ColorUtil.withAlphaFloat(accent, op * hudGradientStrength.getValueFloat() * 0.004f);
                draw.drawGradient(mat, 0, 0, PULSE_W, PULSE_H, 12, tint, 0, tint, 0);
            }
            draw.drawOutline(mat, 0, 0, PULSE_W, PULSE_H, 12, 0.6f, ColorUtil.withAlphaFloat(0x1BFFFFFF, alpha));

            drawPortrait(context, mat, target, 8, 9, 30, 15, alpha);
            DrawBatcher.flushPending();
            float shield = Math.clamp(visualAbsorption / d.maxHealth, 0f, 1f);
            int rim = ColorUtil.lerp(vital, 0xFFFFFFFF, hurt);
            draw.drawTimerRing(x + 23*scale, y + 24*scale, 16.4f*scale, 18f*scale, shield,
                    ColorUtil.withAlphaFloat(rim, (0.50f + 0.45f*hurt) * alpha),
                    ColorUtil.withAlphaFloat(0xFFFFD469, alpha));

            float left = 47f, right = PULSE_W - 8f;
            String hpText = Integer.toString((int)Math.ceil(target.getHealth()));
            String extra = d.absorption > 0 ? "+" + (int)Math.ceil(d.absorption) : "";
            float extraW = extra.isEmpty() ? 0f : Fonts.b.a(extra, 9f) + 2f;
            float hpSize = 11.5f;
            float hpX = right - extraW - Fonts.b.a(hpText, hpSize);
            float hpY = Fonts.b.a(hpSize, 10.5f);
            float heartX = hpX - 12f;
            Fonts.b.a(mat, hpText, hpX, hpY + 0.8f, hpSize, ColorUtil.withAlphaFloat(0x94000910, alpha));
            Fonts.b.a(mat, hpText, hpX, hpY, hpSize, ColorUtil.withAlphaFloat(0xFFFFFFFF, alpha));
            if (!extra.isEmpty()) Fonts.b.a(mat, extra, right - extraW + 2f, Fonts.b.a(9f, 10.5f), 9f,
                    ColorUtil.withAlphaFloat(0xFFFFDC75, alpha));
            draw.a(mat, DynamicGuiTextures.getSmoothHeart(), heartX, 6f, 9f, 9f, 0,
                    ColorUtil.withAlphaFloat(ColorUtil.lerp(vital, 0xFFFFFFFF, 0.55f), alpha));
            String name = target.getName().getString();
            if (egg.client.module.misc.Globals.isEggUser(target)) name = "🥚 " + name;
            float available = heartX - 5f - left;
            if (Fonts.b.a(name, 10f) > available) {
                while (!name.isEmpty() && Fonts.b.a(name + "...", 10f) > available)
                    name = name.substring(0, name.offsetByCodePoints(name.length(), -1));
                name += "...";
            }
            Fonts.b.a(mat, name, left, Fonts.b.a(10f, 10.5f), 10f, ColorUtil.withAlphaFloat(0xFFF6F8FF, alpha));

            float width = right - left;
            float ghost = ghostBar.isEnabled() ? ghostHp / d.maxHealth : 0f;
            float strength = pulseStrength * Math.max(0f, 1f - pulseAge / 0.64f);
            for (int i = 0; i < 32; i++) {
                float u = (i + 0.5f) / 32f;
                float wave = Math.abs(u - pulseOrigin) - pulseAge * 1.94f;
                float peak = Math.max(0f, 1f - Math.abs(wave) * 9f) * strength;
                float barH = (i % 4 == 0 ? 6f : 4f) + 7f * peak;
                float filled = Math.clamp(hp * 32f - i, 0f, 1f);
                int track = u > hp && u < ghost ? 0xA6FF8792 : 0x32FFFFFF;
                int lit = ColorUtil.lerp(vital, 0xFFFFFFFF, 0.38f*u);
                int col = ColorUtil.lerp(ColorUtil.lerp(track, lit, filled), 0xFFFFFFFF, peak);
                draw.drawRect(mat, left + i * width / 32f, 24f - barH / 2f,
                        width / 32f - 1f, barH, 1.1f, ColorUtil.withAlphaFloat(col, alpha));
            }
            drawGear(context, mat, target, left, 31f, alpha, d.dt, left + hp*width, 24f, false);
        } finally {
            context.pose().popMatrix();
        }
    }

    private void renderSplitCard(GuiGraphicsExtractor context, LivingEntity target, float x, float y, float w, float h,
                                 float scale, float alpha, float maxHp, float absorption, float dt) {
        Minecraft mc = Minecraft.getInstance();
        Matrix3x2f mat = null;
        boolean customScale = Math.abs(scale - 1.0f) > 0.001f;
        if (customScale) {
            mat = this.cardMat.identity();
            mat.translate(x, y);
            mat.scale(scale, scale);
            mat.translate(-x, -y);

            context.pose().pushMatrix();
            context.pose().translate(x, y);
            context.pose().scale(scale, scale);
            context.pose().translate(-x, -y);
        }

        updateEatState(target, dt, mc);

        float op = opacity.getValueFloat() / 100.0f;
        int bgAlpha = (int) (208.0f * alpha * op);
        int borderAlpha = (int) (Math.max(18.0f, 36.0f * op) * alpha);

        int bgColor = ColorUtil.rgba(3, 11, 14, bgAlpha);
        int borderColor = ColorUtil.rgba(255, 255, 255, borderAlpha);

        float headBoxSize = h;
        float headBoxR = 7.0f;
        float gap = 5.0f;
        float infoX = x + headBoxSize + gap;
        float infoW = w - headBoxSize - gap;
        float infoR = 7.5f;

        Interface.drawHudShadow(mat, x, y, headBoxSize, headBoxSize, headBoxR, alpha * op, 1f);
        if (!HudCaptureSurface.isActive()) Draw2DProcessor.INSTANCE.drawPanelBlur(mat, x, y, headBoxSize, headBoxSize, headBoxR, alpha);
        Draw2DProcessor.INSTANCE.drawRect(mat, x, y, headBoxSize, headBoxSize, headBoxR, bgColor);
        Draw2DProcessor.INSTANCE.drawOutline(mat, x, y, headBoxSize, headBoxSize, headBoxR, 0.8f, borderColor);

        Interface.drawHudShadow(mat, infoX, y, infoW, h, infoR, alpha * op, 1f);
        if (!HudCaptureSurface.isActive()) Draw2DProcessor.INSTANCE.drawPanelBlur(mat, infoX, y, infoW, h, infoR, alpha);
        Draw2DProcessor.INSTANCE.drawRect(mat, infoX, y, infoW, h, infoR, bgColor);
        Draw2DProcessor.INSTANCE.drawOutline(mat, infoX, y, infoW, h, infoR, 0.8f, borderColor);

        if (hudThemeGradient.isEnabled()) {
            Interface iface = Interface.getInstance();
            int gradC = iface != null ? iface.computeHudGradientColor(hudGradientStrength.getValueFloat(), alpha * op)
                    : ColorUtil.rgba(168, 85, 247, (int) ((hudGradientStrength.getValueFloat() / 100.0f) * 42.0f * alpha * op));
            Draw2DProcessor.INSTANCE.drawGradient(mat, infoX, y, infoW, h, infoR, gradC, 0x00000000, 0x00000000, gradC);
        }

        float headPad = 2.5f;
        float headX = x + headPad;
        float headY = y + headPad;
        float headSize = headBoxSize - headPad * 2.0f;
        float headRadius = 5.0f;

        drawPortrait(context, mat, target, headX, headY, headSize, headRadius, alpha);

        float padX = 7.5f;
        float topY = y + 4.5f;
        float pillH = 11.0f;

        int curHp = (int) Math.ceil(target.getHealth());
        if (lastHpTarget != target) {
            lastHpTarget = target;
            hpRolling.reset(curHp);
        } else {
            hpRolling.update(curHp);
        }

        float hpRatio = Mth.clamp(visualHp / Math.max(1.0f, maxHp), 0.0f, 1.0f);
        int pillBaseRgb;
        int pillEdgeRgb;
        if (hpRatio >= 0.55f) {
            float k = (hpRatio - 0.55f) / 0.45f;
            pillBaseRgb = ColorUtil.interpolate(0xFF9A7B22, 0xFF288C46, k);
            pillEdgeRgb = ColorUtil.interpolate(0xFFD1AE3D, 0xFF44BD67, k);
        } else {
            float k = hpRatio / 0.55f;
            pillBaseRgb = ColorUtil.interpolate(0xFFA82B36, 0xFF9A7B22, k);
            pillEdgeRgb = ColorUtil.interpolate(0xFFE0525E, 0xFFD1AE3D, k);
        }

        String hpStr = String.valueOf(curHp);
        String absStr = absorption > 0.0f ? "+" + (int) Math.ceil(absorption) : "";
        float hpFont = 7.9f;
        float hpNumW = Fonts.b.a(hpStr, hpFont);
        float absW = absorption > 0.0f ? Fonts.b.a(absStr, 6.8f) + 1.5f : 0.0f;
        float heartSize = 7.4f;
        float hpPillW = 5.0f + hpNumW + absW + 2.6f + heartSize + 4.2f;
        float hpPillX = infoX + infoW - padX - hpPillW;

        int pillBg = ColorUtil.withAlpha(pillBaseRgb, (int) (178 * alpha));
        int pillBorder = ColorUtil.withAlpha(pillEdgeRgb, (int) (220 * alpha));
        Draw2DProcessor.INSTANCE.drawRect(mat, hpPillX, topY, hpPillW, pillH, 3.6f, pillBg);
        Draw2DProcessor.INSTANCE.drawOutline(mat, hpPillX, topY, hpPillW, pillH, 3.6f, 0.7f, pillBorder);

        float hpTextX = hpPillX + 4.8f;
        float hpTextY = Fonts.b.a(hpFont, topY + pillH * 0.5f);
        int hpTextColor = ColorUtil.rgba(255, 255, 255, (int) (252 * alpha));
        hpRolling.render(mat, hpTextX, hpTextY, hpFont, hpTextColor, 1.0f);

        if (absorption > 0.0f) {
            Fonts.b.a(mat, absStr, hpTextX + hpNumW + 1.5f, Fonts.b.a(6.8f, topY + pillH * 0.5f),
                    6.8f, ColorUtil.rgba(255, 224, 96, (int) (250 * alpha)));
        }

        float heartX = hpPillX + hpPillW - 4.0f - heartSize;
        float heartY = topY + (pillH - heartSize) * 0.5f + 0.1f;
        Draw2DProcessor.INSTANCE.a(mat, HEART_OUTLINE_ICON, heartX, heartY, heartSize, heartSize, 0.0f,
                ColorUtil.rgba(255, 255, 255, (int) (255 * alpha)));

        String name = target.getName().getString();
        if (egg.client.module.misc.Globals.isEggUser(target)) {
            name = "🥚 " + name;
        }
        float nameX = infoX + padX;
        float availNameW = Math.max(20.0f, hpPillX - nameX - 5.0f);
        String displayName = name;
        float nameFont = 8.9f;
        if (Fonts.b.a(displayName, nameFont) > availNameW) {
            while (displayName.length() > 3 && Fonts.b.a(displayName + "...", nameFont) > availNameW) {
                displayName = displayName.substring(0, displayName.length() - 1);
            }
            displayName += "...";
        }
        Fonts.b.a(mat, displayName, nameX, Fonts.b.a(nameFont, topY + pillH * 0.5f),
                nameFont, ColorUtil.rgba(246, 248, 252, (int) (255 * alpha)));

        drawGear(context, mat, target, infoX + padX, y + 18.8f, alpha, dt,
                hpPillX + hpPillW * 0.5f, topY + pillH * 0.5f, false);

        if (customScale) {
            context.pose().popMatrix();
        }
    }

    private void drawPortrait(GuiGraphicsExtractor context, Matrix3x2f mat, LivingEntity target,
                              float headX, float headY, float headSize, float headRadius, float alpha) {
        int headBgColor = ColorUtil.rgba(24, 24, 30, (int) (235 * alpha));
        if (target.hurtTime > 0) {
            float hurtFactor = target.hurtTime / 10.0f;
            headBgColor = ColorUtil.interpolate(headBgColor, ColorUtil.rgba(220, 34, 34, (int) (240 * alpha)), hurtFactor);
        }
        Draw2DProcessor.INSTANCE.drawRect(mat, headX, headY, headSize, headSize, headRadius, headBgColor);

        if (smoothEatProgress > 0.01f) {
            renderBlurredHead(mat, presentedPortrait, target, headX, headY, headSize, headRadius, alpha, smoothEatProgress);
        } else {
            presentedPortrait.draw(mat, target, headX, headY, headSize, headRadius, alpha);
        }

        if (smoothEatProgress > 0.01f && !lastEatStack.isEmpty()) {
            DrawBatcher.flushPending();
            float itemScale = 0.78f * (0.85f + 0.15f * smoothEatProgress) * alpha;
            float itemCx = headX + headSize * 0.5f;
            float itemCy = headY + 8.5f;
            context.pose().pushMatrix();
            context.pose().translate(itemCx, itemCy);
            context.pose().scale(itemScale, itemScale);
            context.pose().translate(-8.0f, -8.0f);
            context.item(lastEatStack, 0, 0);
            context.pose().popMatrix();

            String timerStr = String.format(Locale.US, "%.2f", Math.max(0.0f, eatTimerSeconds));
            float tw = Fonts.b.a(timerStr, 6.8f);
            float pillW = tw + 4.0f;
            float pillH = 7.0f;
            float pillX = headX + (headSize - pillW) * 0.5f;
            float pillY = headY + headSize - 8.5f;
            Draw2DProcessor.INSTANCE.drawRect(mat, pillX, pillY, pillW, pillH, 2.5f,
                    ColorUtil.rgba(8, 8, 12, (int) (190 * smoothEatProgress * alpha)));
            Fonts.b.a(mat, timerStr, headX + (headSize - tw) * 0.5f, pillY + 0.4f, 6.8f,
                    ColorUtil.rgba(255, 255, 255, (int) (245 * smoothEatProgress * alpha)));
        }
    }

    private void drawDamage(Matrix3x2f mat, LivingEntity target, float hitX, float hitY, float dt, float alpha) {
        float curActualHp = target.getHealth();
        int curHurt = target.hurtTime;
        if (lastDamageTarget != target || lastKnownHp < 0.0f) {
            lastDamageTarget = target;
            lastKnownHp = curActualHp;
            lastHurtTime = curHurt;
        } else {
            float diff = lastKnownHp - curActualHp;
            boolean damaged = diff > 0.01f || (curHurt > 0 && lastHurtTime == 0);
            if (damaged && hitParticles.get()) {
                spawnDamageParticles(hitX, hitY, Math.max(diff, 1.0f));
            }
            lastKnownHp = curActualHp;
            lastHurtTime = curHurt;
        }

        if (!particles.isEmpty()) {
            final float deltaSec = dt;
            particles.removeIf(p -> !p.update(deltaSec));
            if (hitParticles.get()) {
                for (HitParticle p : particles) {
                    p.render(mat, alpha);
                }
            } else {
                particles.clear();
            }
        }

    }

    private void drawGear(GuiGraphicsExtractor context, Matrix3x2f mat, LivingEntity target, float startX,
                          float rowY, float alpha, float dt, float hitX, float hitY, boolean custom) {
        Minecraft mc = Minecraft.getInstance();
        ItemStack[] equipStacks = new ItemStack[]{
                target.getItemBySlot(EquipmentSlot.HEAD),
                target.getItemBySlot(EquipmentSlot.CHEST),
                target.getItemBySlot(EquipmentSlot.LEGS),
                target.getItemBySlot(EquipmentSlot.FEET),
                target.getMainHandItem(),
                target.getOffhandItem()
        };


        boolean pulse = !custom && style.is(STYLE_PULSE);
        float slotSize = pulse ? 13f : 12f;
        float armorGap = pulse ? 5f : 2.6f;
        float groupGap = pulse ? 13f : 8f;

        for (int i = 0; i < 6; i++) {
            ItemStack stack = equipStacks[i];
            float slotX = computeSplitSlotX(startX, i, slotSize, armorGap, groupGap);
            boolean empty = stack == null || stack.isEmpty();
            if (empty) {
                float crossSize = 6.8f;
                float cx = slotX + (slotSize - crossSize) * 0.5f;
                float cy = rowY + (slotSize - crossSize) * 0.5f;
                Draw2DProcessor.INSTANCE.a(mat, CROSS_ICON, cx, cy, crossSize, crossSize, 0.0f,
                        ColorUtil.rgba(255, 255, 255, (int) (58 * alpha)));
            } else if (stack.isDamageableItem() && stack.getMaxDamage() > 0) {
                int maxDmg = stack.getMaxDamage();
                int curDmg = stack.getDamageValue();
                float durRatio = Math.clamp((float) Math.max(0, maxDmg - curDmg) / (float) maxDmg, 0.0f, 1.0f);
                if (durRatio < 1.0f) {
                    int durColor = durRatio > 0.5f
                            ? ColorUtil.interpolate(0xFFFFD700, 0xFF33FF55, (durRatio - 0.5f) * 2.0f)
                            : ColorUtil.interpolate(0xFFFF3333, 0xFFFFD700, durRatio * 2.0f);
                    float barW = slotSize - 2.0f;
                    Draw2DProcessor.INSTANCE.drawRect(mat, slotX + 1.0f, rowY + slotSize - 1.2f, barW, 1.0f, 0.4f,
                            ColorUtil.rgba(0, 0, 0, (int) (175 * alpha)));
                    Draw2DProcessor.INSTANCE.drawRect(mat, slotX + 1.0f, rowY + slotSize - 1.2f,
                            Math.max(1.0f, barW * durRatio), 1.0f, 0.4f, ColorUtil.withAlpha(durColor, (int) (235 * alpha)));
                }
            }
        }

        if (!custom) drawDamage(mat,target,hitX,hitY,dt,alpha);
        DrawBatcher.flushPending();

        for (int i = 0; i < 6; i++) {
            ItemStack stack = equipStacks[i];
            if (stack == null || stack.isEmpty()) continue;
            float slotX = computeSplitSlotX(startX, i, slotSize, armorGap, groupGap);
            float itemCx = slotX + slotSize * 0.5f;
            float itemCy = rowY + slotSize * 0.5f - 0.3f;
            float itemScale = (pulse || custom ? 0.72f : 0.62f) * alpha;

            context.pose().pushMatrix();
            context.pose().translate(itemCx, itemCy);
            context.pose().scale(itemScale, itemScale);
            context.pose().translate(-8.0f, -8.0f);
            context.item(stack, 0, 0);
            context.pose().popMatrix();

            if (stack.isDamageableItem() && stack.getMaxDamage() > 0 && showDurabilityPercent.isEnabled()) {
                float durRatio = Math.clamp((float) Math.max(0, stack.getMaxDamage() - stack.getDamageValue()) / (float) stack.getMaxDamage(), 0.0f, 1.0f);
                if (durRatio < 1.0f && mc != null && mc.font != null) {
                    String pctStr = Math.round(durRatio * 100.0f) + "%";
                    int durColor = durRatio > 0.5f
                            ? ColorUtil.interpolate(0xFFFFD700, 0xFF33FF55, (durRatio - 0.5f) * 2.0f)
                            : ColorUtil.interpolate(0xFFFF3333, 0xFFFFD700, durRatio * 2.0f);
                    float textScale = 0.52f;
                    int textW = mc.font.width(pctStr);
                    int textH = mc.font.lineHeight;
                    context.pose().pushMatrix();
                    context.pose().translate(itemCx, itemCy);
                    context.pose().scale(textScale, textScale);
                    context.text(mc.font, pctStr, -textW / 2, -textH / 2, ColorUtil.withAlpha(durColor, (int) (255 * alpha)));
                    context.pose().popMatrix();
                }
            } else if (stack.getCount() > 1 && mc != null && mc.font != null) {
                String countStr = String.valueOf(stack.getCount());
                float countScale = 0.52f;
                int cw = mc.font.width(countStr);
                int ch = mc.font.lineHeight;
                context.pose().pushMatrix();
                context.pose().translate(slotX + slotSize - 0.5f - (cw * countScale), rowY + slotSize - 1.0f - (ch * countScale));
                context.pose().scale(countScale, countScale);
                context.text(mc.font, countStr, 0, 0, ColorUtil.rgba(255, 255, 255, (int) (245 * alpha)));
                context.pose().popMatrix();
            }
        }
    }

    private static float computeSplitSlotX(float startX, int index, float slotSize, float armorGap, float groupGap) {
        if (index < 4) {
            return startX + index * (slotSize + armorGap);
        }
        return startX + 4 * slotSize + 3 * armorGap + groupGap + (index - 4) * (slotSize + armorGap);
    }

    private void updateEatState(LivingEntity target, float dt, Minecraft mc) {
        if (lastEatTarget != target) {
            lastEatTarget = target;
            smoothEatProgress = 0.0f;
            lastEatStack = ItemStack.EMPTY;
            eatTimerSeconds = 0.0f;
        }

        boolean eating = false;
        ItemStack activeStack = target.isUsingItem() ? target.getUseItem() : ItemStack.EMPTY;
        if (activeStack.isEmpty() && target.isUsingItem()) {
            if (isConsumable(target.getMainHandItem())) {
                activeStack = target.getMainHandItem();
            } else if (isConsumable(target.getOffhandItem())) {
                activeStack = target.getOffhandItem();
            }
        }
        if (target.isUsingItem() && isConsumable(activeStack)) {
            eating = true;
            lastEatStack = activeStack.copy();
            int timeLeft = target.getUseItemRemainingTicks();
            if (timeLeft > 0) {
                float tickDelta = (mc != null && mc.getDeltaTracker() != null) ? mc.getDeltaTracker().getGameTimeDeltaPartialTick(false) : 0.0f;
                eatTimerSeconds = Math.max(0.0f, (float) timeLeft - tickDelta) * 0.05f;
            } else if (eatTimerSeconds <= 0.0f) {
                int maxTime = lastEatStack.getUseDuration(target);
                eatTimerSeconds = (maxTime > 0 ? maxTime : 32) * 0.05f;
            } else {
                eatTimerSeconds = Math.max(0.0f, eatTimerSeconds - dt);
            }
        } else {
            eatTimerSeconds = Math.max(0.0f, eatTimerSeconds - dt);
        }

        float targetEatProgress = (eating && eatIndicator.get()) ? 1.0f : 0.0f;
        if (smoothEatProgress < targetEatProgress) {
            smoothEatProgress = Math.min(targetEatProgress, smoothEatProgress + dt * 10.0f);
        } else if (smoothEatProgress > targetEatProgress) {
            smoothEatProgress = Math.max(targetEatProgress, smoothEatProgress - dt * 8.0f);
        }
        if (smoothEatProgress <= 0.001f) {
            smoothEatProgress = 0.0f;
            if (!eating) {
                lastEatStack = ItemStack.EMPTY;
                eatTimerSeconds = 0.0f;
            }
        }
    }

    private void spawnDamageParticles(float tipX, float tipY, float damage) {
        int count = Math.clamp(8 + (int) (damage * 3.0f), 10, 24);
        int themeCol = Theme.getAccent();
        int themeHover = Theme.getAccentHover();
        ThreadLocalRandom rng = ThreadLocalRandom.current();

        for (int i = 0; i < count; i++) {
            double angle = rng.nextDouble(-Math.PI * 0.85, Math.PI * 0.35);
            float speed = (float) rng.nextDouble(28.0, 85.0);
            float vx = (float) Math.cos(angle) * speed;
            float vy = (float) Math.sin(angle) * speed;

            float whiteFactor = (float) rng.nextDouble(0.1, 0.6);
            int baseC = rng.nextBoolean() ? themeCol : themeHover;
            int pColor = ColorUtil.interpolate(baseC, 0xFFFFFFFF, whiteFactor);

            float size = (float) rng.nextDouble(1.8, 3.4);
            float lifetime = (float) rng.nextDouble(0.45, 0.85);

            particles.add(new HitParticle(
                tipX + (float) rng.nextDouble(-2.0, 2.0),
                tipY + (float) rng.nextDouble(-1.5, 1.5),
                vx, vy, size, pColor, lifetime
            ));
        }
    }

    private static class HitParticle {
        private float x, y;
        private float vx, vy;
        private final float size;
        private final int color;
        private float life;
        private final float maxLife;

        HitParticle(float x, float y, float vx, float vy, float size, int color, float maxLife) {
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.vy = vy;
            this.size = size;
            this.color = color;
            this.life = maxLife;
            this.maxLife = maxLife;
        }

        boolean update(float dt) {
            life -= dt;
            if (life <= 0.0f) return false;
            vy += 50.0f * dt;
            vx *= Math.max(0.0f, 1.0f - 2.8f * dt);
            vy *= Math.max(0.0f, 1.0f - 2.8f * dt);
            x += vx * dt;
            y += vy * dt;
            return true;
        }

        void render(Matrix3x2f mat, float cardAlpha) {
            float progress = life / maxLife;
            float pAlpha = progress * cardAlpha;
            if (pAlpha <= 0.01f) return;

            int c = ColorUtil.withAlpha(color, (int) (255 * pAlpha));
            int glowC = ColorUtil.withAlpha(color, (int) (120 * pAlpha));
            float r = size * (0.6f + 0.4f * progress);

            Draw2DProcessor.INSTANCE.drawGlow(mat, x - r, y - r, r * 2.0f, r * 2.0f, r, glowC, 3.5f);
            Draw2DProcessor.INSTANCE.drawRect(mat, x - r, y - r, r * 2.0f, r * 2.0f, r, c);
        }
    }



    private void updateTargetAcquisition(Minecraft mc, float dt) {
        LivingEntity found = findHoveredTarget(mc);
        if (found != null) {
            this.currentTarget = found;
            this.targetTimer = (float) targetTimeout.get();
        } else {
            if (this.targetTimer > 0.0f) {
                this.targetTimer -= dt;
                if (this.targetTimer <= 0.0f) {
                    this.currentTarget = null;
                    this.lastDamageTarget = null;
                    this.lastKnownHp = -1.0f;
                }
            } else {
                this.currentTarget = null;
                this.lastDamageTarget = null;
                this.lastKnownHp = -1.0f;
            }
        }
        if (this.currentTarget != null && (EntityUtil.isNakedInvisible(this.currentTarget) || (onlyPlayers.get() && !(this.currentTarget instanceof Player)))) {
            this.currentTarget = null;
            this.lastDamageTarget = null;
            this.lastKnownHp = -1.0f;
            this.targetTimer = 0.0f;
        }
    }

    private LivingEntity findHoveredTarget(Minecraft mc) {
        if (mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof LivingEntity living) {
            if (living != mc.player && living.isAlive() && !EntityUtil.isNakedInvisible(living) && (!onlyPlayers.get() || living instanceof Player)) {
                return living;
            }
        }

        Vec3 eye = mc.player.getEyePosition();
        Vec3 look = mc.player.getViewVector(1.0f);
        double reach = 32.0;
        Vec3 end = eye.add(look.scale(reach));

        BlockHitResult blockHit = mc.level.clip(new ClipContext(
                eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player
        ));
        double maxDistSq = reach * reach;
        if (blockHit.getType() != HitResult.Type.MISS) {
            maxDistSq = eye.distanceToSqr(blockHit.getLocation());
            end = blockHit.getLocation();
        }

        AABB box = mc.player.getBoundingBox().expandTowards(look.scale(reach)).inflate(1.0);
        LivingEntity closest = null;
        double closestDistSq = maxDistSq;

        for (Entity e : mc.level.getEntities(mc.player, box)) {
            if (e instanceof LivingEntity living && e != mc.player && living.isAlive() && !EntityUtil.isNakedInvisible(living)) {
                if (onlyPlayers.get() && !(living instanceof Player)) {
                    continue;
                }
                AABB eb = living.getBoundingBox().inflate(0.3);
                Optional<Vec3> hit = eb.clip(eye, end);
                if (hit.isPresent()) {
                    double dSq = eye.distanceToSqr(hit.get());
                    if (dSq < closestDistSq) {
                        closestDistSq = dSq;
                        closest = living;
                    }
                }
            }
        }
        return closest;
    }

    private boolean isOccludedByWall(Minecraft mc, LivingEntity target) {
        Vec3 eye = mc.player.getEyePosition();
        Vec3 targetEye = target.getEyePosition();

        BlockHitResult hitEye = mc.level.clip(new ClipContext(
                eye, targetEye, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player
        ));
        if (hitEye.getType() != HitResult.Type.MISS) {
            Vec3 targetCenter = target.getBoundingBox().getCenter();
            BlockHitResult hitCenter = mc.level.clip(new ClipContext(
                    eye, targetCenter, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player
            ));
            return hitCenter.getType() != HitResult.Type.MISS;
        }
        return false;
    }

    public void renderChatOverlay(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        if (!isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return;
        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();

        var bounds = new HudSnapHelper.HudElementBounds("target", lastRenderX, lastRenderY, lastRenderW, lastRenderH);
        int scalePercent = Math.round(hudScale.getValueFloat() * 100.0f);
        if (dragging && !mode.is("Экран")) dragging = false;
        if (dragging) {
            mouseDragged(mouseX, mouseY);
            HudSnapHelper.renderDragOverlay(bounds, currentSnap, screenW, screenH, scalePercent);
        } else {
            HudSnapHelper.renderHoverOverlay(bounds, screenW, screenH, mouseX, mouseY, scalePercent);
        }

        if (contextMenu.isOpen()) {
            contextMenu.setScale(hudScale.getValueFloat());
            contextMenu.render(context, mouseX, mouseY);
        }
        DrawBatcher.flushPending();
    }

    public boolean onMouseScrolled(double mouseX, double mouseY, double amount) {
        if (!isEnabled()) return false;
        boolean inside = mouseX >= lastRenderX - 4.0f && mouseX <= lastRenderX + lastRenderW + 4.0f
                && mouseY >= lastRenderY - 4.0f && mouseY <= lastRenderY + lastRenderH + 4.0f;
        if (inside) {
            double cur = hudScale.getValue();
            double step = amount > 0 ? 0.05 : -0.05;
            hudScale.setValue(Math.clamp(Math.round((cur + step) * 100.0) / 100.0, 0.5, 2.0));
            ConfigManager.save();
            return true;
        }
        return false;
    }

    public boolean onChatMouseClicked(double mx, double my, int button) {
        if (!isEnabled()) return false;

        if (contextMenu.isOpen()) {
            contextMenu.setScale(hudScale.getValueFloat());
            if (contextMenu.mouseClicked(mx, my, button)) {
                return true;
            }
        }

        boolean inside = mx >= lastRenderX - 3.0f && mx <= lastRenderX + lastRenderW + 3.0f
                && my >= lastRenderY - 3.0f && my <= lastRenderY + lastRenderH + 3.0f;
        if (inside) {
            if (button == 1) {
                contextMenu.openSmart("target", lastRenderX, lastRenderY, lastRenderW, lastRenderH, (float) mx, (float) my, hudScale.getValueFloat());
                return true;
            } else if (button == 0 && mode.is("Экран")) {
                this.dragging = true;
                this.dragOffsetX = (float) mx - lastRenderX;
                this.dragOffsetY = (float) my - lastRenderY;
                return true;
            }
        }
        return false;
    }

    public boolean onChatMouseReleased(double mx, double my, int button) {
        if (button == 0 && this.dragging) {
            this.dragging = false;
            this.currentSnap = null;
            ConfigManager.save();
            return true;
        }
        return false;
    }

    public boolean onChatMouseDragged(double mx, double my, int button) {
        if (this.dragging && button == 0) {
            mouseDragged(mx, my);
            return true;
        }
        return false;
    }

    public void mouseDragged(double mx, double my) {
        if (this.dragging && mode.is("Экран")) {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null || mc.getWindow() == null) return;
            float screenW = mc.getWindow().getGuiScaledWidth();
            float screenH = mc.getWindow().getGuiScaledHeight();

            float proposedX = (float) mx - dragOffsetX;
            float proposedY = (float) my - dragOffsetY;

            HudSnapHelper.SnapResult snap = HudSnapHelper.calculateSnap("target", proposedX, proposedY, lastRenderW, lastRenderH, screenW, screenH);
            this.currentSnap = snap;

            float maxAvailX = Math.max(1.0f, screenW - lastRenderW);
            float maxAvailY = Math.max(1.0f, screenH - lastRenderH);

            posX.setValue(Math.clamp(snap.snappedX / maxAvailX, 0.0, 1.0));
            posY.setValue(Math.clamp(snap.snappedY / maxAvailY, 0.0, 1.0));
        }
    }

    private void renderBlurredHead(Matrix3x2f mat, TargetPortrait portrait, LivingEntity target,
                                   float x, float y, float size, float radius, float alpha, float blurFactor) {
        float blurSpread = blurFactor * 1.8f;
        float baseAlpha = alpha * (1.0f - blurFactor * 0.35f);

        float[][] samples = {
            {0.0f, 0.0f, 0.28f},
            {-blurSpread, 0.0f, 0.12f},
            {blurSpread, 0.0f, 0.12f},
            {0.0f, -blurSpread, 0.12f},
            {0.0f, blurSpread, 0.12f},
            {-blurSpread * 0.7f, -blurSpread * 0.7f, 0.06f},
            {-blurSpread * 0.7f, blurSpread * 0.7f, 0.06f},
            {blurSpread * 0.7f, -blurSpread * 0.7f, 0.06f},
            {blurSpread * 0.7f, blurSpread * 0.7f, 0.06f}
        };

        for (float[] s : samples) {
            portrait.draw(mat, target, x + s[0], y + s[1], size, radius, baseAlpha * (s[2] / 0.28f));
        }

        int frostDark = ColorUtil.rgba(12, 12, 18, (int) (185 * blurFactor * alpha));
        Draw2DProcessor.INSTANCE.drawRect(mat, x, y, size, size, radius, frostDark);

        int accentBorder = ColorUtil.withAlpha(Theme.getAccent(), (int) (160 * blurFactor * alpha));
        Draw2DProcessor.INSTANCE.drawOutline(mat, x, y, size, size, radius, 1.0f, accentBorder);

        int accentGlow = ColorUtil.withAlpha(Theme.getAccent(), (int) (50 * blurFactor * alpha));
        Draw2DProcessor.INSTANCE.drawGlow(mat, x, y, size, size, radius, accentGlow, 3.5f);
    }

    private static boolean isConsumable(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        ItemUseAnimation action = stack.getUseAnimation();
        return action == ItemUseAnimation.EAT || action == ItemUseAnimation.DRINK;
    }
}
