package egg.client.render.shader;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector4f;

import java.util.List;

public final class EntityMaskRenderer {
    private EntityMaskRenderer() {
    }

    public static void renderEntities(TextureTarget target, PoseStack matrices, Camera camera, float tickDelta, List<Entity> entities) {
        if (target == null || target.getColorTextureView() == null || target.getDepthTextureView() == null
                || entities == null || entities.isEmpty()) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        var dispatcher = client.getEntityRenderDispatcher();
        Vec3 cameraPos = camera.position();
        CameraRenderState cameraState = new CameraRenderState();
        cameraState.pos = cameraPos;
        cameraState.blockPos = BlockPos.containing(cameraPos);
        cameraState.initialized = camera.isInitialized();
        cameraState.orientation = camera.rotation();

        try (var ignored = FullscreenPass.guardState()) {
            RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(
                    target.getColorTexture(), new Vector4f(0.0f), target.getDepthTexture(), 0.0);
            SubmitNodeStorage nodes = new SubmitNodeStorage();
            for (Entity entity : entities) {
                var state = dispatcher.getRenderer(entity).createRenderState(entity, tickDelta);
                state.nameTag = null;
                state.outlineColor = 0;
                state.displayFireAnimation = false;
                state.shadowPieces.clear();
                Vec3 offset = ProjectionUtil.getInterpolatedPos(entity, tickDelta).subtract(cameraPos);
                dispatcher.submit(state, cameraState, offset.x, offset.y, offset.z, matrices, nodes);
            }
            FeaturePass.drawModelMask(client, nodes, target);
        }
    }
}
