package egg.client.render.world;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.render.shader.CausticUniformStorage;
import egg.client.render.shader.CausticUniforms;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.Pipelines;
import egg.client.util.ColorUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class AuroraTrailRenderer {
    private static final double STEP = 0.085;
    private static final long LIFE = 1_950_000_000L;

    private final Map<UUID, Path> paths = new HashMap<>();
    private ByteBufferBuilder allocator;

    private record Knot(Vec3 position, long born, double arc) {}

    private static final class Path {
        final ArrayList<Knot> knots = new ArrayList<>();
        Vec3 anchor;
        long seen;
        double remainder;
        double totalArc;
        int limit;

        void reset(Vec3 pos, long now) {
            knots.clear();
            anchor = pos;
            remainder = 0.0;
            totalArc = 0.0;
            seen = now;
            knots.add(new Knot(pos, now, 0.0));
        }

        void advance(Vec3 next, long now) {
            double length = anchor.distanceTo(next);
            if (length > 4.0 || now - seen > 250_000_000L) {
                reset(next, now);
                return;
            }
            double distance = STEP - remainder;
            while (distance <= length && length > 0.0) {
                double fraction = distance / length;
                long born = seen + (long) ((now - seen) * fraction);
                totalArc += STEP;
                knots.add(new Knot(anchor.lerp(next, fraction), born, totalArc));
                distance += STEP;
            }
            remainder = Math.max(0.0, length + STEP - distance);
            anchor = next;
            seen = now;
            while (!knots.isEmpty() && (knots.size() > limit + 1 || now - knots.getFirst().born > LIFE)) {
                knots.removeFirst();
            }
        }
    }

    public void updatePlayer(Player player, float delta, long now, int maxPoints) {
        Path path = paths.computeIfAbsent(player.getUUID(), id -> new Path());
        path.limit = Math.max(16, maxPoints * 2);
        Vec3 feet = player.getPosition(delta);
        float yaw = Mth.rotLerp(delta, player.yBodyRotO, player.yBodyRot) * Mth.DEG_TO_RAD;
        Vec3 next = feet.add(0.16 * Mth.sin(yaw), 0.14, -0.16 * Mth.cos(yaw));
        if (path.anchor == null || path.anchor.distanceToSqr(next) > 16.0) {
            path.reset(next, now);
            return;
        }
        double dt = Math.max(0.0, (now - path.seen) * 1.0e-9);
        path.advance(path.anchor.lerp(next, 1.0 - Math.exp(-30.0 * dt)), now);
    }

    public void render(Vec3 camPos, long now, float time, float thickness, float glow,
                       float wave, float audio, String palette, int moduleColor) {
        paths.values().removeIf(path -> path.seen != now);
        if (paths.isEmpty()) return;

        int lowerRgb;
        int upperRgb;
        switch (palette) {
            case "Арктика" -> {
                lowerRgb = 0x5CEEFF;
                upperRgb = 0x7A7BFF;
            }
            case "Космос" -> {
                lowerRgb = 0x38F9D7;
                upperRgb = 0xE254FF;
            }
            case "Цвет модуля" -> {
                lowerRgb = moduleColor & 0x00FFFFFF;
                upperRgb = shiftHue(lowerRgb, 0.14f);
            }
            default -> {
                // Классика: изумруд/бирюза снизу -> северный фиолет сверху
                lowerRgb = 0x36F7A8;
                upperRgb = 0x8F5BFF;
            }
        }

        float curtainHeight = (1.58f + 0.48f * thickness) * (1.0f + audio * 0.16f);
        float effectiveBrightness = Math.clamp(glow * (0.72f + audio * 0.25f), 0.35f, 2.5f);

        if (allocator == null) allocator = new ByteBufferBuilder(65536);
        try {
            BufferBuilder mesh = new BufferBuilder(allocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            for (Path path : paths.values()) {
                int count = path.knots.size();
                if (count < 2) continue;

                // Two silky overlapping curtains for depth and ethereal volume
                emitCurtain(mesh, path, camPos, now, time, curtainHeight, wave, lowerRgb, 0.0f, 0.0f, 1.0f);
                emitCurtain(mesh, path, camPos, now, time, curtainHeight * 0.86f, wave * 1.15f, lowerRgb, 0.075f, 1.8f, 0.56f);
            }

            var data = mesh.build();
            if (data != null) {
                float ur = ((upperRgb >> 16) & 0xFF) / 255.0f;
                float ug = ((upperRgb >> 8) & 0xFF) / 255.0f;
                float ub = (upperRgb & 0xFF) / 255.0f;
                var uniforms = CausticUniformStorage.write(new CausticUniforms(
                        0.0f,
                        time,
                        wave,
                        effectiveBrightness,
                        ur, ug, ub, 1.0f,
                        0.72f,
                        0.0f,
                        0.0f,
                        0.0f
                ));
                MeshDrawUtil.drawWithUniform(Pipelines.TRAIL_AURORA, data, "egg aurora trail", "CausticUniforms", uniforms);
            }
        } finally {
            allocator.discard();
        }
    }

    private void emitCurtain(BufferBuilder mesh, Path path, Vec3 camPos, long now, float time,
                             float height, float wave, int lowerRgb,
                             float lateralBias, float phaseOffset, float layerAlpha) {
        ArrayList<Knot> knots = path.knots;
        int n = knots.size();
        double headArc = path.totalArc + path.remainder;
        double maxSpan = Math.max(STEP * 4.0, path.limit * STEP);

        Vec3 prevBottom = null;
        Vec3 prevTop = null;
        float prevU = 0.0f;
        int prevColor = 0;

        for (int i = 0; i < n; i++) {
            Knot knot = knots.get(i);
            Vec3 prevPos = knots.get(Math.max(0, i - 1)).position;
            Vec3 nextPos = knots.get(Math.min(n - 1, i + 1)).position;
            Vec3 tangent = nextPos.subtract(prevPos);
            double horizLen = Math.hypot(tangent.x, tangent.z);
            Vec3 side = horizLen > 1.0e-4
                    ? new Vec3(-tangent.z / horizLen, 0.0, tangent.x / horizLen)
                    : new Vec3(1.0, 0.0, 0.0);

            double behindDist = Math.max(0.0, headArc - knot.arc);
            float age = Math.clamp((now - knot.born) / (float) LIFE, 0.0f, 1.0f);
            float tailFrac = Math.clamp((float) (behindDist / maxSpan), 0.0f, 1.0f);

            float headFade = smooth((float) (behindDist / 0.34));
            float tailFade = (1.0f - smooth((age - 0.56f) / 0.44f)) * (1.0f - smooth((tailFrac - 0.62f) / 0.38f));

            Vec3 rel = knot.position.subtract(camPos);
            float camFade = smooth(((float) rel.length() - 0.36f) / 0.52f);
            float alpha = headFade * tailFade * camFade * layerAlpha;

            float swayPhase = (float) (knot.arc * 1.45) - time * 1.95f + phaseOffset;
            float swayBottom = (lateralBias + 0.055f * wave * Mth.sin(swayPhase)) * headFade;
            float swayTop = (lateralBias * 1.35f + 0.145f * wave * Mth.sin(swayPhase + 0.85f)) * headFade;
            float liftWave = (0.045f * wave * Mth.cos(swayPhase * 0.75f) + 0.14f * age) * headFade;
            float localHeight = height * (0.76f + 0.24f * headFade) * (1.0f - 0.18f * tailFrac);

            Vec3 bottom = rel.add(side.scale(swayBottom)).add(0.0, liftWave, 0.0);
            Vec3 top = rel.add(side.scale(swayTop)).add(0.0, liftWave + localHeight, 0.0);
            float u = (float) (knot.arc * 0.85) + phaseOffset * 0.35f;
            int col = ColorUtil.withAlphaFloat(0xFF000000 | lowerRgb, alpha);

            if (prevBottom != null && (alpha > 0.003f || ((prevColor >>> 24) & 0xFF) > 1)) {
                vertex(mesh, prevBottom, prevU, 0.0f, prevColor);
                vertex(mesh, prevTop, prevU, 1.0f, prevColor);
                vertex(mesh, top, u, 1.0f, col);
                vertex(mesh, bottom, u, 0.0f, col);
            }

            prevBottom = bottom;
            prevTop = top;
            prevU = u;
            prevColor = col;
        }
    }

    private static int shiftHue(int rgb, float deltaHue) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        float[] hsb = java.awt.Color.RGBtoHSB(r, g, b, null);
        int shifted = java.awt.Color.HSBtoRGB((hsb[0] + deltaHue) % 1.0f, Math.max(0.55f, hsb[1]), Math.max(0.75f, hsb[2]));
        return shifted & 0x00FFFFFF;
    }

    private static float smooth(float value) {
        float t = Math.clamp(value, 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }

    private static void vertex(BufferBuilder mesh, Vec3 pos, float u, float v, int color) {
        mesh.addVertex((float) pos.x, (float) pos.y, (float) pos.z).setUv(u, v).setColor(color);
    }

    public void retainPlayers(Set<UUID> active) {
        paths.keySet().retainAll(active);
    }

    public void clear() {
        paths.clear();
        if (allocator != null) {
            allocator.close();
            allocator = null;
        }
    }
}
