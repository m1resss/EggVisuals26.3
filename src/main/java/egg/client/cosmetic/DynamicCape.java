package egg.client.cosmetic;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.WeakHashMap;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import org.joml.Vector3f;

final class DynamicCape {
    private static final Identifier PRINT = Identifier.fromNamespaceAndPath("egg", "textures/cosmetics/egg_cape.png");
    private static final WeakHashMap<Player, DynamicCape> CLOTH = new WeakHashMap<>();
    private static final int ROWS = CapeMotion.ROWS, COLS = 10;
    private static final float THICKNESS = .045f;
    private static final int STRIDE = COLS + 1, SIZE = STRIDE * (ROWS + 1);
    private final CapeMotion motion = new CapeMotion();

    static void submit(PoseStack pose, SubmitNodeCollector queue, PlayerModel model, AvatarRenderState state, Player player, int light) {
        DynamicCape cape = CLOTH.computeIfAbsent(player, p -> new DynamicCape());
        cape.motion.advance(state.ageInTicks, state.x, state.y, state.z, player.yBodyRot,
                state.isCrouching, player.isInWater());
        Vector3f[] grid = cape.drape();
        pose.pushPose();
        try {
            model.body.translateAndRotate(pose);
            pose.translate(0, 0, player.getItemBySlot(EquipmentSlot.CHEST).isEmpty() ? .153f : .226f);
            queue.submitCustomGeometry(pose, RenderTypes.entityCutout(PRINT), (entry, buf) -> {
                for (int row = 0; row < ROWS; row++) {
                    for (int col = 0; col < COLS; col++) {
                        int a = row * STRIDE + col, b = a + STRIDE;
                        quad(entry, buf, grid, a, a+1, b+1, b, light, true);
                        quad(entry, buf, grid, SIZE+a, SIZE+b, SIZE+b+1, SIZE+a+1, light, false);
                        if (row == 0) seam(entry, buf, grid, a, a+1, light);
                        if (col == COLS-1) seam(entry, buf, grid, a+1, b+1, light);
                        if (row == ROWS-1) seam(entry, buf, grid, b+1, b, light);
                        if (col == 0) seam(entry, buf, grid, b, a, light);
                    }
                }
            });
        } finally {
            pose.popPose();
        }
    }

    private Vector3f[] drape() {
        Vector3f[] grid = new Vector3f[SIZE*2];
        float x = 0, y = .008f, z = 0;
        for (int row = 0; row <= ROWS; row++) {
            float t = row / (float)ROWS;
            if (row > 0) {
                // Fixed segment length keeps the logo from stretching during strafes.
                float angle = motion.bend[row-1], side = motion.side[row-1];
                float length = Mth.cos(side) / ROWS;
                x += Mth.sin(side) / ROWS;
                y += Mth.cos(angle) * length;
                z += Mth.sin(angle) * length;
            }
            for (int col = 0; col <= COLS; col++) {
                float u = col/(float)COLS - .5f;
                float fold = motion.fold(u, t);
                float angle = motion.bend[Math.max(0, row-1)];
                grid[SIZE + row*STRIDE + col] = new Vector3f(x + u*(.625f+.046f*t),
                        y - fold*Mth.sin(angle), z + fold*Mth.cos(angle));
            }
        }
        // Keep the lining at the shoulder anchor and offset the outside along the drape.
        Vector3f down = new Vector3f(), out = new Vector3f();
        for (int i = 0; i < SIZE; i++) {
            int col = i % STRIDE;
            int j = SIZE + i;
            down.set(grid[i + STRIDE < SIZE ? j + STRIDE : j]).sub(grid[i >= STRIDE ? j - STRIDE : j]);
            out.set(grid[col < COLS ? j+1 : j]).sub(grid[col > 0 ? j-1 : j]).cross(down).normalize(THICKNESS);
            grid[i] = new Vector3f(grid[j]).add(out);
        }
        return grid;
    }

    private static void seam(PoseStack.Pose pose, VertexConsumer buf, Vector3f[] grid, int a, int b, int light) {
        quad(pose, buf, grid, a, SIZE+a, SIZE+b, b, light, false);
    }

    private static void quad(PoseStack.Pose pose, VertexConsumer buf, Vector3f[] grid, int a, int b, int c, int d,
                             int light, boolean print) {
        Vector3f n = new Vector3f(grid[b]).sub(grid[a]).cross(new Vector3f(grid[d]).sub(grid[a])).normalize();
        point(pose, buf, grid, a, n, light, print);
        point(pose, buf, grid, b, n, light, print);
        point(pose, buf, grid, c, n, light, print);
        point(pose, buf, grid, d, n, light, print);
    }

    private static void point(PoseStack.Pose pose, VertexConsumer buf, Vector3f[] grid, int i, Vector3f n,
                              int light, boolean print) {
        Vector3f p = grid[i];
        float u = 1f - (i % STRIDE)/(float)COLS;
        float v = ((i % SIZE) / STRIDE)/(float)ROWS;
        // Remap only the fabric margins. The emblem retains its original UVs.
        if (print) {
            u = Math.clamp(u, .05f, .95f);
            if (v < .1875f) v = .04f + v * (.1475f/.1875f);
            if (v > .6875f) v = .6875f + (v-.6875f)*.456f;
        } else {
            u = .055f + .11f*u;
            v = .04f + .79f*v;
        }
        buf.addVertex(pose,p.x,p.y,p.z).setColor(0xFFFFFFFF).setUv(u,v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,n.x,n.y,n.z);
    }
}
