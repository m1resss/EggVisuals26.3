package egg.client.module.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ColorSetting;
import egg.client.module.setting.ModeSetting;
import egg.client.module.setting.SliderSetting;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.Pipelines;
import egg.client.ui.theme.Theme;
import egg.client.util.ColorUtil;
import egg.client.util.EntityUtil;
import org.joml.Vector3f;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import egg.client.render.WorldMeshBuffer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public class HitEffect extends Module {

    private static final String MODE_SLASH = "Разрез";
    private static final String MODE_IMPACT = "Линза";
    private static final String MODE_GLASS = "Витраж";

    private static final int CRIT_GOLD = 0xFFFFD15C;

    private static HitEffect instance;

    private final ModeSetting mode = new ModeSetting("Эффект", MODE_SLASH, "Стиль визуального эффекта при ударе",
            MODE_SLASH, MODE_IMPACT, MODE_GLASS);
    private final BooleanSetting onlyCrits = new BooleanSetting("Только криты", false, "Показывать эффект только при критическом ударе");
    private final BooleanSetting critBoost = new BooleanSetting("Усиление критов", true, "Двойной эффект и золотистый оттенок при крите");
    private final ModeSetting colorMode = new ModeSetting("Цвет", "Тема", "Источник цвета эффекта", "Тема", "Радуга", "Кастом");
    private final ColorSetting customColor = new ColorSetting("Свой цвет", 0xFF70B8FF, "Пользовательский цвет эффекта");
    private final SliderSetting scale = new SliderSetting("Размер", 1.0, 0.5, 2.0, 0.1, "Масштаб эффекта удара");
    private final SliderSetting duration = new SliderSetting("Длительность", 0.32, 0.15, 0.70, 0.05, "Длительность эффекта в секундах");

    private final List<SlashPulse> slashes = new ArrayList<>();
    private final List<SlashPulse> glass = new ArrayList<>();
    private final List<ImpactWave> impacts = new ArrayList<>();
    private final Random random = new Random();
    private ByteBufferBuilder quadAllocator;
    private boolean slashFlip = false;

    public HitEffect() {
        super("HitEffect", "Отображает разрез, линзу или осколки витража в месте попадания", Category.ESP);
        instance = this;
        customColor.setVisible(() -> colorMode.is("Кастом"));
        addSettings(mode, onlyCrits, critBoost, colorMode, customColor, scale, duration);
    }

    public static HitEffect getInstance() {
        return instance;
    }

    @Override
    public void onDisable() {
        super.onDisable();
        slashes.clear();
        glass.clear();
        impacts.clear();
        if (quadAllocator != null) {
            quadAllocator.close();
            quadAllocator = null;
        }
    }

    public void onAttack(Player player, Entity target) {
        if (!isEnabled() || player == null || !(target instanceof LivingEntity) || EntityUtil.isNakedInvisible(target)) {
            return;
        }

        boolean isCrit = HitParticles.isCriticalHit(player, target);
        if (onlyCrits.isEnabled() && !isCrit) {
            return;
        }

        Vec3 hitPos = HitParticles.getHitPosition(player, target);
        Vec3 normal = player.getEyePosition().subtract(hitPos);
        if (normal.lengthSqr() < 1e-6) {
            normal = player.getViewVector(1.0f).scale(-1.0);
        } else {
            normal = normal.normalize();
        }

        Vec3 shiftedHit = hitPos.add(normal.scale(0.14));
        Vec3 entityPos = target.position();
        Vec3 relOffset = shiftedHit.subtract(entityPos);
        int baseColor = resolveColor(isCrit);
        long now = System.nanoTime();
        long durNanos = Math.round(duration.get() * 1_000_000_000.0);
        float s = (float) scale.get();

        if (mode.is(MODE_GLASS)) {
            float roll = random.nextFloat() * Mth.TWO_PI;
            boolean boosted = isCrit && critBoost.isEnabled();
            float extent = (boosted ? 0.88f : 0.72f) * s;
            glass.add(new SlashPulse(target.getId(), shiftedHit, relOffset, normal, roll, extent, baseColor, now, durNanos));
            if (boosted) {
                glass.add(new SlashPulse(target.getId(), shiftedHit, relOffset, normal, roll + 0.42f,
                        extent * 0.65f, CRIT_GOLD, now + durNanos / 6, durNanos * 5 / 6));
            }
            while (glass.size() > 32) glass.removeFirst();
        } else if (mode.is(MODE_SLASH)) {
            float baseRoll = (slashFlip ? -0.66f : 0.66f) + (random.nextFloat() - 0.5f) * 0.24f;
            slashFlip = !slashFlip;
            float size = (isCrit && critBoost.isEnabled() ? 1.18f : 0.96f) * s;
            slashes.add(new SlashPulse(target.getId(), shiftedHit, relOffset, normal, baseRoll, size, baseColor, now, durNanos));
            if (isCrit && critBoost.isEnabled()) {
                slashes.add(new SlashPulse(target.getId(), shiftedHit, relOffset, normal,
                        baseRoll + 1.48f, size * 0.94f, baseColor, now + 26_000_000L, durNanos));
            }
            if (slashes.size() > 32) {
                slashes.removeFirst();
            }
        } else {
            float size = (isCrit && critBoost.isEnabled() ? 1.08f : 0.85f) * s;
            impacts.add(new ImpactWave(target.getId(), shiftedHit, relOffset, normal, size, baseColor, now, durNanos));
            if (isCrit && critBoost.isEnabled()) {
                impacts.add(new ImpactWave(target.getId(), shiftedHit, relOffset, normal,
                        size * 1.18f, baseColor, now + 45_000_000L, durNanos));
            }
            if (impacts.size() > 32) {
                impacts.removeFirst();
            }
        }
    }

    public void render(WorldMeshBuffer consumers, Vec3 camPos, float tickDelta) {
        if (!isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        if (slashes.isEmpty() && impacts.isEmpty() && glass.isEmpty()) return;

        long now = System.nanoTime();

        if (!slashes.isEmpty()) {
            renderPulses(mc, camPos, tickDelta, now, slashes, Pipelines.HIT_SLASH);
        }
        if (!glass.isEmpty()) {
            renderPulses(mc, camPos, tickDelta, now, glass, Pipelines.HIT_GLASS);
        }
        if (!impacts.isEmpty()) {
            renderImpacts(mc, camPos, tickDelta, now);
        }
    }

    private void renderPulses(Minecraft mc, Vec3 camPos, float tickDelta, long now,
                              List<SlashPulse> pulses, com.mojang.renderpearl.api.pipeline.RenderPipeline pipeline) {
        if (quadAllocator == null) {
            quadAllocator = new ByteBufferBuilder(32 * 4 * DefaultVertexFormat.POSITION_TEX_COLOR.getVertexSize());
        }
        try {
            BufferBuilder mesh = new BufferBuilder(quadAllocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            int emitted = 0;

            Iterator<SlashPulse> it = pulses.iterator();
            while (it.hasNext()) {
                SlashPulse pulse = it.next();
                if (now < pulse.startNanos) continue;
                float t = (float) (now - pulse.startNanos) / (float) pulse.durNanos;
                if (t >= 1.0f) {
                    it.remove();
                    continue;
                }

                Vec3 center = resolveAnchor(mc, pulse.entityId, pulse.fallbackPos, pulse.relOffset, tickDelta);
                Vector3f n = new Vector3f((float) pulse.normal.x, (float) pulse.normal.y, (float) pulse.normal.z).normalize();
                Vector3f refUp = Math.abs(n.y) > 0.92f ? new Vector3f(1.0f, 0.0f, 0.0f) : new Vector3f(0.0f, 1.0f, 0.0f);
                Vector3f right = new Vector3f(refUp).cross(n).normalize();
                Vector3f up = new Vector3f(n).cross(right).normalize();

                float cosR = Mth.cos(pulse.roll);
                float sinR = Mth.sin(pulse.roll);
                Vector3f rotU = new Vector3f(right).mul(cosR).add(new Vector3f(up).mul(sinR));
                Vector3f rotV = new Vector3f(right).mul(-sinR).add(new Vector3f(up).mul(cosR));

                emitEncodedQuad(mesh, center, camPos, rotU, rotV, pulse.size, t, pulse.color);
                emitted++;
            }

            if (emitted > 0) {
                var built = mesh.build();
                if (built != null) {
                    MeshDrawUtil.drawLabeled(pipeline, built, "HitEffect pulse");
                }
            }
        } finally {
            quadAllocator.discard();
        }
    }

    private void renderImpacts(Minecraft mc, Vec3 camPos, float tickDelta, long now) {
        if (quadAllocator == null) {
            quadAllocator = new ByteBufferBuilder(32 * 4 * DefaultVertexFormat.POSITION_TEX_COLOR.getVertexSize());
        }
        try {
            BufferBuilder mesh = new BufferBuilder(quadAllocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            int emitted = 0;

            Iterator<ImpactWave> it = impacts.iterator();
            while (it.hasNext()) {
                ImpactWave wave = it.next();
                if (now < wave.startNanos) continue;
                float t = (float) (now - wave.startNanos) / (float) wave.durNanos;
                if (t >= 1.0f) {
                    it.remove();
                    continue;
                }

                Vec3 center = resolveAnchor(mc, wave.entityId, wave.fallbackPos, wave.relOffset, tickDelta);
                Vector3f n = new Vector3f((float) wave.normal.x, (float) wave.normal.y, (float) wave.normal.z).normalize();
                Vector3f refUp = Math.abs(n.y) > 0.92f ? new Vector3f(1.0f, 0.0f, 0.0f) : new Vector3f(0.0f, 1.0f, 0.0f);
                Vector3f right = new Vector3f(refUp).cross(n).normalize();
                Vector3f up = new Vector3f(n).cross(right).normalize();

                emitEncodedQuad(mesh, center, camPos, right, up, wave.size, t, wave.color);
                emitted++;
            }

            if (emitted > 0) {
                var built = mesh.build();
                if (built != null) {
                    MeshDrawUtil.drawLabeled(Pipelines.HIT_IMPACT, built, "HitEffect impact");
                }
            }
        } finally {
            quadAllocator.discard();
        }
    }

    private static Vec3 resolveAnchor(Minecraft mc, int entityId, Vec3 fallbackPos, Vec3 relOffset, float tickDelta) {
        Entity e = mc.level.getEntity(entityId);
        if (e != null && e.isAlive()) {
            Vec3 lerped = e.getPosition(tickDelta);
            return lerped.add(relOffset);
        }
        return fallbackPos;
    }

    private static void emitEncodedQuad(BufferBuilder mesh, Vec3 center, Vec3 camPos,
                                        Vector3f u, Vector3f v, float halfExtent, float progress, int color) {
        int bucket = Math.round(Mth.clamp(progress, 0.0f, 1.0f) * 200.0f);
        float uShift = bucket * 10.0f;
        float uv = 1.15f;

        float cx = (float) (center.x - camPos.x);
        float cy = (float) (center.y - camPos.y);
        float cz = (float) (center.z - camPos.z);

        float ux = u.x * halfExtent;
        float uy = u.y * halfExtent;
        float uz = u.z * halfExtent;
        float vx = v.x * halfExtent;
        float vy = v.y * halfExtent;
        float vz = v.z * halfExtent;

        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;
        int a = 255;

        mesh.addVertex(cx - ux - vx, cy - uy - vy, cz - uz - vz).setUv(uShift - uv, -uv).setColor(r, g, b, a);
        mesh.addVertex(cx + ux - vx, cy + uy - vy, cz + uz - vz).setUv(uShift + uv, -uv).setColor(r, g, b, a);
        mesh.addVertex(cx + ux + vx, cy + uy + vy, cz + uz + vz).setUv(uShift + uv, uv).setColor(r, g, b, a);
        mesh.addVertex(cx - ux + vx, cy - uy + vy, cz - uz + vz).setUv(uShift - uv, uv).setColor(r, g, b, a);
    }

    private int resolveColor(boolean isCrit) {
        int col;
        if (colorMode.is("Тема")) {
            col = Theme.getAccent();
        } else if (colorMode.is("Радуга")) {
            float hue = (System.currentTimeMillis() % 4000L) / 4000.0f;
            col = Color.HSBtoRGB(hue, 0.82f, 1.0f) | 0xFF000000;
        } else {
            col = customColor.get();
        }
        if (isCrit && critBoost.isEnabled()) {
            col = ColorUtil.interpolate(col, CRIT_GOLD, 0.55f);
        }
        return col;
    }

    private record SlashPulse(int entityId, Vec3 fallbackPos, Vec3 relOffset, Vec3 normal,
                              float roll, float size, int color, long startNanos, long durNanos) {}

    private record ImpactWave(int entityId, Vec3 fallbackPos, Vec3 relOffset, Vec3 normal,
                              float size, int color, long startNanos, long durNanos) {}
}
