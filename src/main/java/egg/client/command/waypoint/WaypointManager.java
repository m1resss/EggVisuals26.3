package egg.client.command.waypoint;

import egg.client.render.msdf.Draw2DProcessor;
import egg.client.render.msdf.Fonts;
import egg.client.render.msdf.pipeline.DrawBatcher;
import egg.client.ui.theme.Theme;
import egg.client.util.ColorUtil;
import egg.client.util.ProjectUtil;
import org.joml.Vector2f;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

public final class WaypointManager {
    private static final WaypointManager INSTANCE = new WaypointManager();
    private static final Identifier WAYPOINT_PIN_TEXTURE = Identifier.fromNamespaceAndPath("egg", "textures/waypoint_pin.png");

    public static WaypointManager getInstance() {
        return INSTANCE;
    }

    public static class Waypoint {
        public final String name;
        public final double x, y, z;
        public final long createdAt;
        public final long expireAtMs;

        public Waypoint(String name, double x, double y, double z) {
            this(name, x, y, z, 0L);
        }

        public Waypoint(String name, double x, double y, double z, long durationMs) {
            this.name = name;
            this.x = x;
            this.y = y;
            this.z = z;
            this.createdAt = System.currentTimeMillis();
            this.expireAtMs = durationMs > 0L ? this.createdAt + durationMs : 0L;
        }

        public boolean isExpired() {
            return expireAtMs > 0L && System.currentTimeMillis() >= expireAtMs;
        }

        public Vec3 getPos() {
            return new Vec3(x, y, z);
        }
    }

    private final Map<String, Waypoint> waypoints = new LinkedHashMap<>();
    private final Vector2f scratchScreen = new Vector2f();

    private WaypointManager() {}

    public synchronized void add(String name, double x, double y, double z) {
        add(name, x, y, z, 0L);
    }

    public synchronized void add(String name, double x, double y, double z, long durationMs) {
        waypoints.put(name.toLowerCase(), new Waypoint(name, x, y, z, durationMs));
    }

    public synchronized boolean remove(String name) {
        return waypoints.remove(name.toLowerCase()) != null;
    }

    public synchronized void clear() {
        waypoints.clear();
    }

    public synchronized Collection<Waypoint> getWaypoints() {
        waypoints.values().removeIf(Waypoint::isExpired);
        return new ArrayList<>(waypoints.values());
    }

    public synchronized boolean contains(String name) {
        waypoints.values().removeIf(Waypoint::isExpired);
        return waypoints.containsKey(name.toLowerCase());
    }

    public void render(GuiGraphicsExtractor context) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || waypoints.isEmpty()) return;

        synchronized (this) {
            waypoints.values().removeIf(Waypoint::isExpired);
        }
        if (waypoints.isEmpty()) return;

        Vec3 playerPos = new Vec3(mc.player.getX(), mc.player.getY(), mc.player.getZ());
        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();

        List<Waypoint> list = new ArrayList<>(getWaypoints());
        list.sort((a, b) -> Double.compare(playerPos.distanceToSqr(b.getPos()), playerPos.distanceToSqr(a.getPos())));

        for (Waypoint wp : list) {
            double targetX = wp.x + (wp.x == Math.floor(wp.x) ? 0.5 : 0.0);
            double targetY = wp.y;
            double targetZ = wp.z + (wp.z == Math.floor(wp.z) ? 0.5 : 0.0);

            boolean onScreen = ProjectUtil.toScreen(targetX, targetY, targetZ, scratchScreen);
            if (!onScreen || scratchScreen.x == Float.MAX_VALUE || scratchScreen.y == Float.MAX_VALUE) continue;
            if (scratchScreen.x < -100.0f || scratchScreen.x > screenW + 100.0f || scratchScreen.y < -100.0f || scratchScreen.y > screenH + 100.0f) {
                continue;
            }

            double dist = playerPos.distanceTo(wp.getPos());
            String distText = dist >= 1000.0 ? String.format(Locale.US, "%.1fkm", dist / 1000.0) : String.format(Locale.US, "%.1fm", dist);

            float scaleFactor = (float) Math.clamp(1.0 - (dist - 10.0) / 200.0 * 0.28, 0.72, 1.05);

            float pinSize = 30.0f * scaleFactor;
            float fontSizeName = 10.5f * scaleFactor;
            float fontSizeDist = 9.0f * scaleFactor;
            float padX = 6.0f * scaleFactor;
            float badgeH = 15.0f * scaleFactor;
            float spacing = 4.5f * scaleFactor;

            float nameW = Fonts.d.a(wp.name, fontSizeName);
            float distW = Fonts.b.a(distText, fontSizeDist);
            float badgeW = padX + nameW + spacing + distW + padX;

            float pinX = scratchScreen.x - pinSize / 2.0f;
            float pinY = scratchScreen.y - pinSize;

            float badgeX = scratchScreen.x - badgeW / 2.0f;
            float badgeY = pinY - badgeH - (3.0f * scaleFactor);

            Draw2DProcessor.INSTANCE.a(null, WAYPOINT_PIN_TEXTURE, pinX, pinY, pinSize, pinSize, 0.0f, 0xFFFFFFFF);

            Draw2DProcessor.INSTANCE.drawGlow(null, badgeX, badgeY, badgeW, badgeH, 4.5f * scaleFactor, ColorUtil.rgba(0, 0, 0, 140), 6.0f * scaleFactor);
            Draw2DProcessor.INSTANCE.drawRect(null, badgeX, badgeY, badgeW, badgeH, 4.5f * scaleFactor, ColorUtil.rgba(14, 15, 22, 225));
            Draw2DProcessor.INSTANCE.drawOutline(null, badgeX, badgeY, badgeW, badgeH, 4.5f * scaleFactor, 0.8f, ColorUtil.withAlphaFloat(Theme.getAccent(), 0.55f));

            float textY = badgeY + (badgeH - Fonts.d.a(fontSizeName)) / 2.0f - 0.5f;
            Fonts.d.a(null, wp.name, badgeX + padX, textY, fontSizeName, 0xFFFFFFFF);
            Fonts.b.a(null, distText, badgeX + padX + nameW + spacing, textY + 0.5f, fontSizeDist, Theme.getAccentHover());
        }

        DrawBatcher.flushPending();
    }
}
