package egg.client.module.render;

import com.mojang.blaze3d.platform.NativeImage;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ColorSetting;
import egg.client.module.setting.SliderSetting;
import egg.client.ui.theme.Theme;
import egg.client.util.ColorUtil;
import egg.client.util.EntityUtil;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

public class Crosshair extends Module {
    private static final Identifier DAMAGE_ARC_TEX = Identifier.fromNamespaceAndPath("egg", "textures/crosshair_damage_arc");
    private static final int ARC_TEX_W = 256;
    private static final int ARC_TEX_H = 96;
    private static final float ARC_TEX_CX = 128.0f;
    private static final float ARC_TEX_CY = 248.0f;
    private static final float ARC_TEX_R = 200.0f;
    private static final float PULSE_DURATION_SEC = 0.90f;
    private static final int MAX_PULSES = 6;

    private final SliderSetting gap = new SliderSetting("Расстояние от центра", 3.0, 0.0, 10.0, 0.5, "Зазор между центром и сегментами");
    private final SliderSetting length = new SliderSetting("Длина сегментов", 3.5, 1.0, 10.0, 0.5, "Длина каждого сегмента прицела");
    private final SliderSetting thickness = new SliderSetting("Толщина", 1.0, 1.0, 3.0, 1.0, "Толщина линий прицела");
    private final BooleanSetting adaptive = new BooleanSetting("Адаптивность", false, "Расширение прицела при перезарядке удара");
    private final BooleanSetting outline = new BooleanSetting("Контур", true, "Чёрный контур вокруг сегментов");
    private final BooleanSetting dot = new BooleanSetting("Центральная метка", false, "Точка в самом центре прицела");
    private final ColorSetting crosshairColor = new ColorSetting("Цвет прицела", 0xFFFFFFFF, "Цвет прицела");
    private final BooleanSetting damageIndicator = new BooleanSetting("Индикатор урона", false, "Показывает направление прилетевшего удара дугой вокруг прицела");
    private final BooleanSetting syncDamageColor = new BooleanSetting("Синхр. цвета урона", false, "Использовать цвет темы для индикатора урона");
    private final ColorSetting damageColor = new ColorSetting("Цвет индикатора", 0xFFFF3636, "Цвет дуги направления урона");
    private final SliderSetting damageRadius = new SliderSetting("Радиус индикатора", 28.0, 16.0, 56.0, 1.0, "Расстояние дуги урона от центра прицела");

    private final List<DamagePulse> pulses = new ArrayList<>();
    private ClientLevel lastWorld;
    private DynamicTexture arcTexture;

    public Crosshair() {
        super("Crosshair", "Отображает настраиваемый прицел вместо стандартного", Category.ESP);
        syncDamageColor.setVisible(damageIndicator::get);
        damageColor.setVisible(() -> damageIndicator.get() && !syncDamageColor.get());
        damageRadius.setVisible(damageIndicator::get);
        addSettings(gap, length, thickness, adaptive, outline, dot, crosshairColor,
                damageIndicator, syncDamageColor, damageColor, damageRadius);
    }

    @Override
    public void onDisable() {
        super.onDisable();
        pulses.clear();
        lastWorld = null;
    }

    public void onPlayerDamaged(ClientboundDamageEventPacket packet) {
        if (!isEnabled() || !damageIndicator.get() || packet == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null) return;
        if (lastWorld != mc.level) {
            pulses.clear();
            lastWorld = mc.level;
        }

        int sourceId = packet.sourceDirectId() > 0 ? packet.sourceDirectId()
                : (packet.sourceCauseId() > 0 ? packet.sourceCauseId() : -1);
        Entity sourceEntity = sourceId > 0 ? mc.level.getEntity(sourceId) : null;
        if (sourceEntity == mc.player && packet.sourceCauseId() > 0 && packet.sourceCauseId() != mc.player.getId()) {
            sourceId = packet.sourceCauseId();
            sourceEntity = mc.level.getEntity(sourceId);
        }

        Vec3 origin = packet.sourcePosition().orElse(null);
        if (origin == null && sourceEntity != null && sourceEntity != mc.player) {
            origin = new Vec3(sourceEntity.getX(), sourceEntity.getY(), sourceEntity.getZ());
        }
        if (origin == null) return;

        double dx = origin.x - mc.player.getX();
        double dz = origin.z - mc.player.getZ();
        if (dx * dx + dz * dz < 1.0e-4) return;

        long now = System.nanoTime();
        for (DamagePulse existing : pulses) {
            boolean sameEntity = sourceId > 0 && existing.sourceEntityId == sourceId;
            boolean sameDir = false;
            if (!sameEntity) {
                double ex = existing.hitX - mc.player.getX();
                double ez = existing.hitZ - mc.player.getZ();
                double lenA = Math.hypot(dx, dz);
                double lenB = Math.hypot(ex, ez);
                if (lenA > 1e-4 && lenB > 1e-4) {
                    double dotVal = (dx * ex + dz * ez) / (lenA * lenB);
                    sameDir = dotVal > 0.90;
                }
            }
            if (sameEntity || sameDir) {
                existing.sourceEntityId = sourceId;
                existing.hitX = origin.x;
                existing.hitZ = origin.z;
                existing.createdNanos = now;
                return;
            }
        }

        if (pulses.size() >= MAX_PULSES) {
            pulses.removeFirst();
        }
        pulses.add(new DamagePulse(sourceId, origin.x, origin.z, now));
    }

    public void render(GuiGraphicsExtractor context, DeltaTracker tickCounter) {
        if (!isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.gui.screen() != null || mc.gui.hud.isHidden() || !mc.options.getCameraType().isFirstPerson()) return;

        float tickProgress = tickCounter != null ? tickCounter.getGameTimeDeltaPartialTick(true) : 0.0f;
        float cooldown = 1.0f - mc.player.getAttackStrengthScale(tickProgress);

        int cx = mc.getWindow().getGuiScaledWidth() / 2;
        int cy = mc.getWindow().getGuiScaledHeight() / 2;

        int gapVal = Math.round((float) this.gap.get());
        int lenVal = Math.max(1, Math.round((float) this.length.get()));
        int th = Math.max(1, Math.round((float) this.thickness.get()));

        int actualGap = this.adaptive.get() ? gapVal + Math.round(8.0f * cooldown) : gapVal;

        boolean isEntityAim = false;
        if (mc.hitResult instanceof EntityHitResult ehr) {
            Entity ent = ehr.getEntity();
            if (ent != null && !EntityUtil.isNakedInvisible(ent)) {
                isEntityAim = true;
            }
        }
        int color = isEntityAim ? ColorUtil.rgb(255, 60, 60) : crosshairColor.get();
        int outlineCol = 0xFF000000;
        boolean hasOutline = this.outline.get();

        int hSpanY = (th == 1) ? cy : cy - (th / 2);
        int vSpanX = (th == 1) ? cx : cx - (th / 2);

        int rX1 = cx + actualGap;
        int rX2 = rX1 + lenVal;
        int rY1 = hSpanY;
        int rY2 = rY1 + th;

        int lX1 = cx - actualGap - lenVal + 1;
        int lX2 = cx - actualGap + 1;
        int lY1 = hSpanY;
        int lY2 = lY1 + th;

        int bX1 = vSpanX;
        int bX2 = bX1 + th;
        int bY1 = cy + actualGap;
        int bY2 = bY1 + lenVal;

        int tX1 = vSpanX;
        int tX2 = tX1 + th;
        int tY1 = cy - actualGap - lenVal + 1;
        int tY2 = cy - actualGap + 1;

        if (hasOutline) {
            context.fill(rX1 - 1, rY1 - 1, rX2 + 1, rY2 + 1, outlineCol);
            context.fill(lX1 - 1, lY1 - 1, lX2 + 1, lY2 + 1, outlineCol);
            context.fill(bX1 - 1, bY1 - 1, bX2 + 1, bY2 + 1, outlineCol);
            context.fill(tX1 - 1, tY1 - 1, tX2 + 1, tY2 + 1, outlineCol);
        }

        context.fill(rX1, rY1, rX2, rY2, color);
        context.fill(lX1, lY1, lX2, lY2, color);
        context.fill(bX1, bY1, bX2, bY2, color);
        context.fill(tX1, tY1, tX2, tY2, color);

        if (this.dot.get() && actualGap > 0) {
            int dotX1 = vSpanX;
            int dotX2 = vSpanX + th;
            int dotY1 = hSpanY;
            int dotY2 = hSpanY + th;
            if (hasOutline) {
                context.fill(dotX1 - 1, dotY1 - 1, dotX2 + 1, dotY2 + 1, outlineCol);
            }
            context.fill(dotX1, dotY1, dotX2, dotY2, color);
        }
    }

    public void renderDamageIndicator(GuiGraphicsExtractor context, DeltaTracker tickCounter) {
        if (!isEnabled() || !damageIndicator.get() || pulses.isEmpty() || context == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null || mc.gui.screen() != null
                || mc.gui.hud.isHidden() || !mc.options.getCameraType().isFirstPerson()) {
            return;
        }
        if (lastWorld != mc.level) {
            pulses.clear();
            lastWorld = mc.level;
            return;
        }

        long now = System.nanoTime();
        Iterator<DamagePulse> it = pulses.iterator();
        while (it.hasNext()) {
            DamagePulse pulse = it.next();
            float age = (now - pulse.createdNanos) / 1_000_000_000.0f;
            if (age < 0.0f || age >= PULSE_DURATION_SEC) {
                it.remove();
            }
        }
        if (pulses.isEmpty()) return;

        ensureArcTexture(mc);
        if (arcTexture == null) return;

        float tickProgress = tickCounter != null ? tickCounter.getGameTimeDeltaPartialTick(true) : 1.0f;
        double px = Mth.lerp(tickProgress, mc.player.xOld, mc.player.getX());
        double pz = Mth.lerp(tickProgress, mc.player.zOld, mc.player.getZ());
        float yawRad = mc.player.getViewYRot(tickProgress) * Mth.DEG_TO_RAD;
        double fx = -Math.sin(yawRad);
        double fz = Math.cos(yawRad);
        double rx = -fz;
        double rz = fx;

        float cx = mc.getWindow().getGuiScaledWidth() / 2.0f;
        float cy = mc.getWindow().getGuiScaledHeight() / 2.0f;
        float baseRadius = damageRadius.getValueFloat();
        int baseColor = syncDamageColor.get() ? Theme.getAccent() : damageColor.get();

        var matrices = context.pose();
        for (DamagePulse pulse : pulses) {
            double sx = pulse.hitX;
            double sz = pulse.hitZ;
            if (pulse.sourceEntityId > 0) {
                Entity src = mc.level.getEntity(pulse.sourceEntityId);
                if (src != null && src.isAlive()) {
                    sx = Mth.lerp(tickProgress, src.xOld, src.getX());
                    sz = Mth.lerp(tickProgress, src.zOld, src.getZ());
                }
            }

            double dx = sx - px;
            double dz = sz - pz;
            if (dx * dx + dz * dz < 1.0e-4) continue;

            double forwardDot = fx * dx + fz * dz;
            double rightDot = rx * dx + rz * dz;
            float baseAngle = (float) Math.atan2(rightDot, forwardDot);

            float age = (now - pulse.createdNanos) / 1_000_000_000.0f;
            float t = Mth.clamp(age / PULSE_DURATION_SEC, 0.0f, 1.0f);
            float fadeIn = Mth.clamp(age / 0.055f, 0.0f, 1.0f);
            float fadeOut = (float) Math.pow(1.0f - t, 1.55);
            float alpha = fadeIn * fadeOut;
            if (alpha <= 0.01f) continue;

            float kick = (float) Math.exp(-age * 16.0f) * 4.5f;
            float radius = baseRadius + kick;
            float arcScale = radius / ARC_TEX_R;
            int tintedColor = ColorUtil.withAlphaFloat(baseColor, alpha);

            context.nextStratum();
            matrices.pushMatrix();
            matrices.translate(cx, cy);
            matrices.rotate(baseAngle);
            matrices.scale(arcScale, arcScale);
            context.blit(
                    RenderPipelines.GUI_TEXTURED,
                    DAMAGE_ARC_TEX,
                    -Math.round(ARC_TEX_CX),
                    -Math.round(ARC_TEX_CY),
                    0.0f,
                    0.0f,
                    ARC_TEX_W,
                    ARC_TEX_H,
                    ARC_TEX_W,
                    ARC_TEX_H,
                    ARC_TEX_W,
                    ARC_TEX_H,
                    tintedColor
            );
            matrices.popMatrix();
        }
    }

    private void ensureArcTexture(Minecraft mc) {
        if (arcTexture != null) return;
        NativeImage image = new NativeImage(ARC_TEX_W, ARC_TEX_H, false);
        try {
            final float maxAng = 0.36f;
            for (int y = 0; y < ARC_TEX_H; y++) {
                float dy = ARC_TEX_CY - (y + 0.5f);
                for (int x = 0; x < ARC_TEX_W; x++) {
                    float dx = (x + 0.5f) - ARC_TEX_CX;
                    float r = (float) Math.hypot(dx, dy);
                    float ang = Math.abs((float) Math.atan2(dx, dy));

                    float u = Mth.clamp(ang / maxAng, 0.0f, 1.0f);
                    float centerPeak = 3.5f * (float) Math.exp(-ang * ang * 45.0f);
                    float spineR = ARC_TEX_R + centerPeak * 0.5f;
                    float coreHalf = 8.0f * (float) Math.pow(Math.cos(u * Mth.PI * 0.5f), 0.72) + centerPeak * 0.45f;

                    float radialDist = Math.abs(r - spineR);
                    float d;
                    if (ang <= maxAng) {
                        d = radialDist - coreHalf;
                    } else {
                        float angArc = (ang - maxAng) * spineR;
                        d = (float) Math.hypot(Math.max(0.0f, radialDist), angArc);
                    }

                    float coreAlpha = Mth.clamp(1.0f - (d + 1.5f) / 3.5f, 0.0f, 1.0f);
                    float glowAlpha = d > 0.0f ? (float) Math.exp(-d * 0.14f) * 0.36f : 0.0f;
                    float tipFade = u > 0.78f ? 1.0f - (u - 0.78f) / 0.22f * 0.25f : 1.0f;
                    int alphaByte = Mth.clamp(Math.round(Math.max(coreAlpha, glowAlpha) * tipFade * 255.0f), 0, 255);
                    image.setPixel(x, y, (alphaByte << 24) | 0x00FFFFFF);
                }
            }
            DynamicTexture tex = new DynamicTexture(() -> DAMAGE_ARC_TEX.toString(), image);
            tex.upload();
            mc.getTextureManager().register(DAMAGE_ARC_TEX, tex);
            arcTexture = tex;
        } catch (Throwable ignored) {
            image.close();
        }
    }

    private static final class DamagePulse {
        int sourceEntityId;
        double hitX;
        double hitZ;
        long createdNanos;

        DamagePulse(int sourceEntityId, double hitX, double hitZ, long createdNanos) {
            this.sourceEntityId = sourceEntityId;
            this.hitX = hitX;
            this.hitZ = hitZ;
            this.createdNanos = createdNanos;
        }
    }
}
