package egg.client.render.world;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.Pipelines;
import egg.client.util.ColorUtil;
import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class NewYearTrailRenderer {
    private static final double STEP = 0.095;
    private static final int LIGHT_INTERVAL = 4;
    private static final long LIFE = 1_850_000_000L;
    private static final int[] CLASSIC = {0xFFFF4353, 0xFFFFCE78, 0xFF42D99A, 0xFFFFE1A3};
    private static final int[] GOLD = {0xFFFFAC41, 0xFFFFE7AF, 0xFFFFC267};
    private static final int[] ICE = {0xFF73DFFF, 0xFFD4F7FF, 0xFF94AAFF};
    private final Map<UUID, Path> paths = new HashMap<>();
    private final Vector3f right = new Vector3f();
    private final Vector3f up = new Vector3f();
    private ByteBufferBuilder allocator;

    private record Knot(Vec3 position, long born, long index) {}

    private static final class Path {
        final ArrayList<Knot> knots = new ArrayList<>();
        Vec3 anchor;
        long seen;
        double remainder;
        long sequence;
        int limit;

        void reset(Vec3 pos, long now) {
            knots.clear();
            anchor = pos;
            remainder = 0;
            sequence = 0;
            seen = now;
            knots.add(new Knot(pos, now, sequence));
        }

        void advance(Vec3 next, long now) {
            double length = anchor.distanceTo(next);
            if (length > 4.0 || now - seen > 250_000_000L) {
                reset(next, now);
                return;
            }
            // Carry the unused arc length across frames, even around corners.
            double distance = STEP - remainder;
            while (distance <= length && length > 0) {
                double fraction = distance / length;
                long born = seen + (long) ((now - seen) * fraction);
                knots.add(new Knot(anchor.lerp(next, fraction), born, ++sequence));
                distance += STEP;
            }
            remainder = Math.max(0, length + STEP - distance);
            anchor = next;
            seen = now;
            while (!knots.isEmpty() && (knots.size() > limit + 1 || now - knots.getFirst().born > LIFE)) {
                knots.removeFirst();
            }
        }
    }

    public void updatePlayer(Player player, float delta, long now, int maxPoints) {
        Path path = paths.computeIfAbsent(player.getUUID(), id -> new Path());
        path.limit = maxPoints * 2;
        Vec3 feet = player.getPosition(delta);
        float yaw = Mth.rotLerp(delta, player.yBodyRotO, player.yBodyRot) * Mth.DEG_TO_RAD;
        Vec3 next = feet.add(0.17 * Mth.sin(yaw), player.getBbHeight() * 0.58, -0.17 * Mth.cos(yaw));
        if (path.anchor == null || path.anchor.distanceToSqr(next) > 16.0) {
            path.reset(next, now);
            return;
        }
        double dt = (now - path.seen) * 1e-9;
        path.advance(path.anchor.lerp(next, 1.0 - Math.exp(-32.0 * dt)), now);
    }

    public void render(Camera camera, Vec3 camPos, long now, float time, float thickness, float glow,
                       float wave, float audio, String palette, int moduleColor) {
        paths.values().removeIf(path -> path.seen != now);
        if (paths.isEmpty()) return;
        int[] colors = switch (palette) {
            case "Тёплое золото" -> GOLD;
            case "Ледяная сказка" -> ICE;
            case "Цвет модуля" -> new int[]{moduleColor, ColorUtil.lerp(moduleColor, 0xFFFFFFFF, 0.45f)};
            default -> CLASSIC;
        };
        right.set(1, 0, 0).rotate(camera.rotation());
        up.set(0, 1, 0).rotate(camera.rotation());
        if (allocator == null) allocator = new ByteBufferBuilder(65536);
        try {
            BufferBuilder mesh = new BufferBuilder(allocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            for (Path path : paths.values()) {
                Vec3 previous = null;
                float lastAlpha = 0;
                for (Knot knot : path.knots) {
                    double behind = path.sequence - knot.index + path.remainder / STEP;
                    float age = (float) (now - knot.born) / LIFE;
                    float fade = (1f - smooth((age - 0.60f) / 0.40f))
                            * (1f - smooth(((float) behind / path.limit - 0.68f) / 0.32f));
                    float phase = (float) ((knot.index % 24) * Math.TAU / 24);
                    float sag = (1f - Mth.cos(phase)) * 0.056f;
                    float drift = 0.019f * wave * Mth.sin(phase + time * 2.2f);
                    Vec3 pos = knot.position.subtract(camPos).add(0, (drift - sag) * smooth((float) behind / 5f), 0);
                    fade *= smooth(((float) pos.length() - 0.32f) / 0.55f);
                    if (previous != null) cord(mesh, previous, pos, lastAlpha, fade, thickness);
                    if (knot.index % LIGHT_INTERVAL == 0 && fade > 0.001f) {
                        long slot = knot.index / LIGHT_INTERVAL;
                        boolean star = slot % 5 == 2;
                        int color = star ? (colors == ICE ? 0xFFDEF9FF : 0xFFFFCF68) : colors[(int) (slot % colors.length)];
                        float twinkle = 0.87f + 0.13f * Mth.sin(time * 3.1f + phase);
                        float opacity = fade * smooth((float) behind / 3f);
                        float size = (star ? 0.106f : 0.080f) * (0.65f + 0.35f * thickness);
                        float tilt = 0.13f * wave * Mth.sin(time * 2.4f + phase);
                        Vec3 light = pos.add(right.x * tilt * size, -size * 0.72f, right.z * tilt * size);
                        cord(mesh, pos, light, opacity, opacity, thickness * 0.58f);
                        sprite(mesh, light, size * 2.4f, 0, 2, ColorUtil.withAlphaFloat(color, opacity * twinkle * glow * 0.32f));
                        sprite(mesh, light, size, tilt, star ? 1 : 0,
                                ColorUtil.withAlphaFloat(ColorUtil.lerp(color, 0xFFFFFFFF, audio * 0.23f), opacity * twinkle));
                    }
                    previous = pos;
                    lastAlpha = fade;
                }
                if (previous != null) {
                    Vec3 end = path.anchor.subtract(camPos);
                    cord(mesh, previous, end, lastAlpha, lastAlpha, thickness);
                }
            }
            var data = mesh.build();
            if (data != null) MeshDrawUtil.drawLabeled(Pipelines.TRAIL_NEW_YEAR, data, "egg winter lights");
        } finally {
            allocator.discard();
        }
    }

    private static float smooth(float value) {
        float t = Math.clamp(value, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    private static void cord(BufferBuilder mesh, Vec3 a, Vec3 b, float fadeA, float fadeB, float thickness) {
        if (fadeA + fadeB < 0.002f) return;
        Vec3 cross = a.cross(b);
        if (cross.lengthSqr() < 1e-12) return;
        Vec3 offset = cross.normalize().scale(0.0065 * thickness);
        int start = ColorUtil.withAlphaFloat(0xFF395046, fadeA);
        int end = ColorUtil.withAlphaFloat(0xFF395046, fadeB);
        vertex(mesh, a.subtract(offset), 6, 0, start);
        vertex(mesh, a.add(offset), 6, 1, start);
        vertex(mesh, b.add(offset), 7, 1, end);
        vertex(mesh, b.subtract(offset), 7, 0, end);
    }

    private void sprite(BufferBuilder mesh, Vec3 pos, float size, float angle, int kind, int color) {
        float x = Mth.cos(angle) * size;
        float y = Mth.sin(angle) * size;
        Vec3 u = new Vec3(right.x*x + up.x*y, right.y*x + up.y*y, right.z*x + up.z*y);
        Vec3 v = new Vec3(up.x*x - right.x*y, up.y*x - right.y*y, up.z*x - right.z*y);
        int start = kind * 2;
        vertex(mesh, pos.subtract(u).subtract(v), start, 0, color);
        vertex(mesh, pos.add(u).subtract(v), start + 1, 0, color);
        vertex(mesh, pos.add(u).add(v), start + 1, 1, color);
        vertex(mesh, pos.subtract(u).add(v), start, 1, color);
    }

    private static void vertex(BufferBuilder mesh, Vec3 pos, float u, float v, int color) {
        mesh.addVertex((float) pos.x, (float) pos.y, (float) pos.z).setUv(u, v).setColor(color);
    }

    public void retainPlayers(Set<UUID> players) {
        paths.keySet().retainAll(players);
    }

    public void clear() {
        paths.clear();
        if (allocator != null) {
            allocator.close();
            allocator = null;
        }
    }
}
