package egg.client.module.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.util.ColorUtil;
import egg.client.util.EntityUtil;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import egg.client.render.WorldMeshBuffer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class BeastHelper extends Module {
    private static final double CUBE_YAW = Math.toRadians(25.0);
    private static final Vec3 CUBE_RIGHT = new Vec3(Math.cos(CUBE_YAW), 0, Math.sin(CUBE_YAW));
    private static final Vec3 CUBE_FORWARD = new Vec3(-Math.sin(CUBE_YAW), 0, Math.cos(CUBE_YAW));

    private final BooleanSetting onlyPlayers = new BooleanSetting("Только игроки", true, "Показывать метку только на игроках");

    public BeastHelper() {
        super("BeastHelper", "Отмечает ближайшую точку удара по цели для кита Бисты", Category.ESP);
        addSettings(onlyPlayers);
    }

    public void render(Minecraft client, Camera camera, float tickDelta, WorldMeshBuffer consumers, Vec3 camPos) {
        if (!camera.isInitialized() || client.gui.hud.isHidden() || client.gui.screen() != null || client.player.isSpectator()) return;

        var player = client.player;
        Vec3 eye = player.getPosition(tickDelta).add(0, player.getEyeY() - player.getY(), 0);
        double reach = player.entityInteractionRange();
        Vec3 point = findPoint(client, eye, player.getViewVector(tickDelta), tickDelta, reach + 3.0);
        if (point == null) return;

        Vec3 towardCamera = camPos.subtract(point);
        double cameraDistance = towardCamera.length();
        if (cameraDistance < 0.1) return;
        Vec3 center = point.subtract(camPos).add(towardCamera.scale(0.018 / cameraDistance));
        double halfSize = Math.clamp(cameraDistance * 0.022, 0.04, 0.13);
        int color = eye.distanceToSqr(point) <= reach * reach ? 0xFF77E79C : 0xFFFFBC61;
        cube(consumers.getBuffer(RenderTypes.debugQuads()), center, halfSize, color);
    }

    private Vec3 findPoint(Minecraft client, Vec3 eye, Vec3 look, float tickDelta, double range) {
        Entity aimedAt = client.hitResult instanceof EntityHitResult hit ? hit.getEntity() : null;
        Vec3 closest = null;
        double maxDistanceSq = range * range;
        double closestDistanceSq = maxDistanceSq;
        AABB search = new AABB(eye, eye).inflate(range + 1);

        for (Entity entity : client.level.getEntities(client.player, search)) {
            if (!(entity instanceof LivingEntity target) || target instanceof ArmorStand || !target.isAlive()
                    || target.isSpectator() || !target.isPickable() || EntityUtil.isNakedInvisible(target)) continue;
            if (onlyPlayers.get() && !(target instanceof Player)) continue;

            AABB hitbox = target.getBoundingBox().move(target.getPosition(tickDelta).subtract(target.position()));
            Vec3 point = closestPoint(hitbox, eye);
            Vec3 offset = point.subtract(eye);
            double distanceSq = offset.lengthSqr();
            boolean aimed = target == aimedAt;
            if (distanceSq < 1e-6 || distanceSq > (aimed ? maxDistanceSq : closestDistanceSq)) continue;
            if (!aimed && look.dot(offset) < Math.sqrt(distanceSq) * 0.8) continue;
            if (client.level.clip(new ClipContext(eye, point, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, client.player)).getType() != HitResult.Type.MISS) continue;
            if (aimed) return point;
            closest = point;
            closestDistanceSq = distanceSq;
        }
        return closest;
    }

    private static Vec3 closestPoint(AABB box, Vec3 eye) {
        return new Vec3(Math.clamp(eye.x, box.minX, box.maxX), Math.clamp(eye.y, box.minY, box.maxY),
                Math.clamp(eye.z, box.minZ, box.maxZ));
    }

    private static void cube(VertexConsumer vertices, Vec3 center, double halfSize, int color) {
        Vec3 right = CUBE_RIGHT.scale(halfSize);
        Vec3 forward = CUBE_FORWARD.scale(halfSize);
        Vec3 bottom = center.add(0, -halfSize, 0);
        Vec3 a = bottom.subtract(right).subtract(forward);
        Vec3 b = bottom.add(right).subtract(forward);
        Vec3 c = bottom.add(right).add(forward);
        Vec3 d = bottom.subtract(right).add(forward);
        double height = halfSize * 2.0;
        Vec3 topA = a.add(0, height, 0);
        Vec3 topB = b.add(0, height, 0);
        Vec3 topC = c.add(0, height, 0);
        Vec3 topD = d.add(0, height, 0);
        int side = ColorUtil.lerp(color, 0xFF11191B, 0.32f);

        face(vertices, a, b, c, d, ColorUtil.lerp(color, 0xFF11191B, 0.46f));
        face(vertices, topA, topD, topC, topB, ColorUtil.lerp(color, 0xFFFFFFFF, 0.28f));
        face(vertices, a, topA, topB, b, color);
        face(vertices, b, topB, topC, c, side);
        face(vertices, c, topC, topD, d, color);
        face(vertices, d, topD, topA, a, side);
    }

    private static void face(VertexConsumer vertices, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color) {
        vertices.addVertex((float) a.x, (float) a.y, (float) a.z).setColor(color);
        vertices.addVertex((float) b.x, (float) b.y, (float) b.z).setColor(color);
        vertices.addVertex((float) c.x, (float) c.y, (float) c.z).setColor(color);
        vertices.addVertex((float) d.x, (float) d.y, (float) d.z).setColor(color);
    }
}
