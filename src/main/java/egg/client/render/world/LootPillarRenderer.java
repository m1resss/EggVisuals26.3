package egg.client.render.world;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.render.msdf.Draw2DProcessor;
import egg.client.render.msdf.Fonts;
import egg.client.render.msdf.pipeline.DrawBatcher;
import egg.client.render.shader.CausticUniforms;
import egg.client.render.shader.CausticUniformStorage;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.Pipelines;
import egg.client.util.ColorUtil;
import egg.client.util.ProjectUtil;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector2f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.ToIntFunction;

public final class LootPillarRenderer {
    private static final double MAX_RANGE = 44.0;
    private static final double MAX_RANGE_SQ = MAX_RANGE * MAX_RANGE;
    private static final float BEAM_HALF_WIDTH = 0.085f;
    private static final float HALO_RADIUS = 0.15f;

    private final List<PillarCluster> activeClusters = new ArrayList<>();
    private final Map<Integer, Long> losCache = new ConcurrentHashMap<>();
    private final Vector2f screenPos = new Vector2f();

    private ByteBufferBuilder allocator;
    private ClientLevel lastWorld;
    private long lastNanos;
    private float simTime;

    public void renderWorld3D(Camera camera, float tickDelta, Vec3 camPos, float targetHeight, float opacityPct,
                              boolean showIcons, boolean throughWalls, ToIntFunction<ItemStack> classifier) {
        activeClusters.clear();
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null) {
            losCache.clear();
            return;
        }
        if (lastWorld != mc.level) {
            losCache.clear();
            lastWorld = mc.level;
        }

        long now = System.nanoTime();
        if (lastNanos == 0L) {
            lastNanos = now;
        } else {
            float dt = Math.min(0.05f, (now - lastNanos) / 1_000_000_000.0f);
            lastNanos = now;
            simTime += dt;
        }

        List<PillarCluster> clusters = new ArrayList<>();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof ItemEntity item) || !item.isAlive()) continue;
            ItemStack stack = item.getItem();
            if (stack.isEmpty()) continue;

            double ix = Mth.lerp(tickDelta, item.xOld, item.getX());
            double iy = Mth.lerp(tickDelta, item.yOld, item.getY());
            double iz = Mth.lerp(tickDelta, item.zOld, item.getZ());

            double dx = ix - camPos.x;
            double dy = iy - camPos.y;
            double dz = iz - camPos.z;
            double distSq = dx * dx + dy * dy + dz * dz;
            if (distSq > MAX_RANGE_SQ) continue;

            int color = classifier.applyAsInt(stack);
            if (color == 0) continue;

            String hoverName = stack.getHoverName().getString();
            PillarCluster merged = null;
            for (PillarCluster c : clusters) {
                if (c.matches(ix, iy, iz, stack.getItem(), color, hoverName)) {
                    merged = c;
                    break;
                }
            }
            if (merged != null) {
                merged.merge(ix, iy, iz, stack.getCount(), item.tickCount);
            } else {
                clusters.add(new PillarCluster(item.getId(), stack, hoverName, color, ix, iy, iz, item.tickCount));
            }
        }

        if (clusters.isEmpty()) return;

        // Stagger heights slightly when distinct rare items land right on top of each other
        for (int i = 0; i < clusters.size(); i++) {
            PillarCluster c = clusters.get(i);
            int rank = 0;
            for (int j = 0; j < i; j++) {
                PillarCluster prev = clusters.get(j);
                double dx = c.x - prev.x;
                double dz = c.z - prev.z;
                if (dx * dx + dz * dz <= 0.42 * 0.42 && Math.abs(c.y - prev.y) <= 0.7) {
                    rank++;
                }
            }
            float desired = targetHeight + Math.min(3, rank) * 0.20f;
            c.height = clampCeiling(mc.level, c.x, c.y, c.z, desired);
            c.dist = (float) Math.sqrt((c.x - camPos.x) * (c.x - camPos.x)
                    + (c.y - camPos.y) * (c.y - camPos.y)
                    + (c.z - camPos.z) * (c.z - camPos.z));

            float distFade = Mth.clamp(((float) MAX_RANGE - c.dist) / 8.0f, 0.0f, 1.0f);
            float nearFade = Mth.lerp(Mth.clamp((c.dist - 0.65f) / 0.70f, 0.0f, 1.0f), 0.62f, 1.0f);
            float spawnFade = Mth.clamp(c.maxAge / 6.0f, 0.2f, 1.0f);
            c.fade = distFade * nearFade * spawnFade;
            c.iconY = c.y + c.height + 0.13 + Math.sin(simTime * 2.2f + c.seedIdx) * 0.022;
        }

        if (allocator == null) allocator = new ByteBufferBuilder(8192);
        BufferBuilder buf = new BufferBuilder(allocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);

        for (int i = 0; i < clusters.size(); i++) {
            PillarCluster c = clusters.get(i);
            int alphaByte = Mth.clamp(Math.round(c.fade * 255.0f), 0, 255);
            if (alphaByte <= 2) continue;

            float bx = (float) (c.x - camPos.x);
            float by = (float) (c.y - camPos.y) + 0.02f;
            float bz = (float) (c.z - camPos.z);

            float horizLen = (float) Math.hypot(bx, bz);
            float rx;
            float rz;
            if (horizLen > 0.01f) {
                rx = (-bz / horizLen) * BEAM_HALF_WIDTH;
                rz = (bx / horizLen) * BEAM_HALF_WIDTH;
            } else {
                rx = BEAM_HALF_WIDTH;
                rz = 0.0f;
            }

            float vBase = (c.seedIdx & 63) * 4.0f;
            float vTop = vBase + 1.0f;
            float yTop = by + c.height;
            int beamColor = ColorUtil.withAlpha(c.color, alphaByte);

            buf.addVertex(bx - rx, by, bz - rz).setUv(-1.0f, vBase).setColor(beamColor);
            buf.addVertex(bx + rx, by, bz + rz).setUv(1.0f, vBase).setColor(beamColor);
            buf.addVertex(bx + rx, yTop, bz + rz).setUv(1.0f, vTop).setColor(beamColor);
            buf.addVertex(bx - rx, yTop, bz - rz).setUv(-1.0f, vTop).setColor(beamColor);

            float hy = by - 0.005f;
            int haloColor = ColorUtil.withAlpha(c.color, Mth.clamp(Math.round(alphaByte * 0.85f), 0, 255));
            buf.addVertex(bx - HALO_RADIUS, hy, bz - HALO_RADIUS).setUv(-1.0f, -3.0f).setColor(haloColor);
            buf.addVertex(bx + HALO_RADIUS, hy, bz - HALO_RADIUS).setUv(1.0f, -3.0f).setColor(haloColor);
            buf.addVertex(bx + HALO_RADIUS, hy, bz + HALO_RADIUS).setUv(1.0f, -1.0f).setColor(haloColor);
            buf.addVertex(bx - HALO_RADIUS, hy, bz + HALO_RADIUS).setUv(-1.0f, -1.0f).setColor(haloColor);
        }

        MeshData built = buf.build();
        if (built != null) {
            CausticUniforms uniforms = new CausticUniforms(
                    0.0f, simTime, 0.0f, 1.0f,
                    1.0f, 1.0f, 1.0f, 1.0f,
                    Mth.clamp(opacityPct / 100.0f, 0.0f, 1.0f), 0.0f, 0.0f, 0.0f
            );
            GpuBufferSlice slice = CausticUniformStorage.write(uniforms);
            MeshDrawUtil.drawWithUniform(Pipelines.LOOT_PILLAR, built, "Egg loot pillars", "CausticUniforms", slice);
        }

        if (showIcons) {
            clusters.sort(Comparator.comparingDouble((PillarCluster c) -> c.dist).reversed());
            for (PillarCluster c : clusters) {
                if (c.fade <= 0.05f) continue;
                if (throughWalls || hasLineOfSight(mc, c.anchorId, c.x, c.iconY, c.z)) {
                    activeClusters.add(c);
                }
            }
        }
    }

    public void render2D(GuiGraphicsExtractor context, float tickDelta, float opacityPct) {
        if (activeClusters.isEmpty()) return;
        float globalAlpha = Mth.clamp(opacityPct / 100.0f, 0.0f, 1.0f);
        Draw2DProcessor draw = Draw2DProcessor.INSTANCE;

        for (PillarCluster c : activeClusters) {
            if (!ProjectUtil.toScreen(c.x, c.iconY, c.z, tickDelta, screenPos) || !ProjectUtil.isOnScreen(screenPos)) {
                continue;
            }
            float fade = c.fade * globalAlpha;
            if (fade <= 0.04f) continue;

            float s = Mth.clamp(0.84f - (c.dist - 4.0f) * 0.010f, 0.54f, 0.84f);
            float boxSize = 16.0f * s;
            float x = screenPos.x - boxSize * 0.5f;
            float y = screenPos.y - boxSize * 0.5f;
            float radius = 4.2f * s;

            int bg = ColorUtil.withAlpha(0xFF0E1016, Math.round(142.0f * fade));
            int border = ColorUtil.withAlpha(c.color, Math.round(152.0f * fade));
            int dotCol = ColorUtil.withAlpha(c.color, Math.round(215.0f * fade));

            draw.drawRect(null, x, y, boxSize, boxSize, radius, bg);
            draw.drawOutline(null, x, y, boxSize, boxSize, radius, 0.7f, border);
            draw.drawRect(null, screenPos.x - 0.8f * s, y + boxSize + 1.1f * s, 1.6f * s, 1.6f * s, 0.8f * s, dotCol);

            DrawBatcher.flushPending();
            context.pose().pushMatrix();
            context.pose().translate(screenPos.x, screenPos.y);
            float itemScale = s * (11.2f / 16.0f);
            context.pose().scale(itemScale, itemScale);
            context.item(c.stack, -8, -8);
            context.pose().popMatrix();

            if (c.totalCount > 1) {
                String countText = c.totalCount >= 100 ? "99+" : "x" + c.totalCount;
                float fontSize = 5.6f * s;
                float tw = Fonts.ROCKSTAR_SEMIBOLD.a(countText, fontSize);
                draw.drawRect(null, x + boxSize - tw - 2.6f * s, y + boxSize - 6.8f * s,
                        tw + 3.2f * s, 7.2f * s, 2.2f * s,
                        ColorUtil.withAlpha(0xFF090B10, Math.round(185.0f * fade)));
                Fonts.ROCKSTAR_SEMIBOLD.a(null, countText,
                        x + boxSize - tw - 1.0f * s, y + boxSize - 6.2f * s,
                        fontSize, ColorUtil.withAlpha(0xFFF3F5FA, Math.round(235.0f * fade)));
            }
        }
        DrawBatcher.flushPending();
    }

    public void clear() {
        activeClusters.clear();
        losCache.clear();
        lastNanos = 0L;
        if (allocator != null) {
            allocator.close();
            allocator = null;
        }
    }

    private static float clampCeiling(ClientLevel level, double x, double y, double z, float desired) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int bx = Mth.floor(x);
        int bz = Mth.floor(z);
        int startY = Mth.floor(y + 0.15);
        int endY = Mth.floor(y + desired + 0.35);
        for (int cy = startY + 1; cy <= endY; cy++) {
            pos.set(bx, cy, bz);
            if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
                return Math.max(0.45f, (float) (cy - y - 0.24));
            }
        }
        return desired;
    }

    private boolean hasLineOfSight(Minecraft mc, int id, double tx, double ty, double tz) {
        long nowMs = System.currentTimeMillis();
        long cached = losCache.getOrDefault(id, 0L);
        if (nowMs < (cached >>> 1)) {
            return (cached & 1L) != 0L;
        }
        Vec3 eye = mc.player.getEyePosition();
        Vec3 target = new Vec3(tx, ty, tz);
        double distSq = eye.distanceToSqr(target);
        BlockHitResult hit = mc.level.clip(new ClipContext(
                eye, target, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        boolean visible = hit.getType() == HitResult.Type.MISS
                || hit.getLocation().distanceToSqr(eye) >= distSq - 0.30;
        long expires = nowMs + 90L + (id & 0xF) * 3L;
        losCache.put(id, (expires << 1) | (visible ? 1L : 0L));
        return visible;
    }

    private static final class PillarCluster {
        final int anchorId;
        final int seedIdx;
        final ItemStack stack;
        final String hoverName;
        final int color;
        double sumX;
        double sumY;
        double sumZ;
        double x;
        double y;
        double z;
        int entities;
        int totalCount;
        int maxAge;
        float height;
        float dist;
        float fade;
        double iconY;

        PillarCluster(int entityId, ItemStack stack, String hoverName, int color, double x, double y, double z, int age) {
            this.anchorId = entityId;
            this.seedIdx = entityId & 63;
            this.stack = stack.copyWithCount(1);
            this.hoverName = hoverName;
            this.color = color;
            this.sumX = x;
            this.sumY = y;
            this.sumZ = z;
            this.x = x;
            this.y = y;
            this.z = z;
            this.entities = 1;
            this.totalCount = stack.getCount();
            this.maxAge = age;
        }

        boolean matches(double ox, double oy, double oz, Item item, int otherColor, String otherName) {
            if (this.color != otherColor || !stack.is(item) || !this.hoverName.equals(otherName)) {
                return false;
            }
            double dx = this.x - ox;
            double dz = this.z - oz;
            return dx * dx + dz * dz <= 0.38 * 0.38 && Math.abs(this.y - oy) <= 0.55;
        }

        void merge(double ox, double oy, double oz, int count, int age) {
            this.entities++;
            this.sumX += ox;
            this.sumY += oy;
            this.sumZ += oz;
            this.x = this.sumX / this.entities;
            this.y = this.sumY / this.entities;
            this.z = this.sumZ / this.entities;
            this.totalCount += count;
            if (age > this.maxAge) this.maxAge = age;
        }
    }
}
