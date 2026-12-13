package egg.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import egg.client.render.shader.FeaturePass;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import egg.client.render.WorldMeshBuffer;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public final class ItemRenderHelper {
    private ItemRenderHelper() {}

    public static void renderItem(
            LivingEntity entity,
            ItemStack stack,
            ItemDisplayContext displayContext,
            PoseStack matrices,
            WorldMeshBuffer vertexConsumers,
            int light
    ) {
        if (stack == null || stack.isEmpty()) return;
        renderItems(entity, displayContext, vertexConsumers, light, submit -> submit.accept(stack, matrices));
    }

    public static void renderItems(LivingEntity entity, ItemDisplayContext displayContext,
                                   WorldMeshBuffer vertexConsumers, int light,
                                   Consumer<BiConsumer<ItemStack, PoseStack>> items) {
        Minecraft client = Minecraft.getInstance();
        Level world = entity != null ? entity.level() : client.level;

        SubmitNodeStorage queue = new SubmitNodeStorage();
        items.accept((stack, matrices) -> {
            ItemStackRenderState state = new ItemStackRenderState();
            client.getItemModelResolver().updateForTopItem(state, stack, displayContext, world, entity, 0);
            state.submit(matrices, queue, light, OverlayTexture.NO_OVERLAY, 0);
        });
        vertexConsumers.endBatch();
        FeaturePass.draw(client.gameRenderer.featureRenderDispatcher(), queue, vertexConsumers.target());
    }
}
