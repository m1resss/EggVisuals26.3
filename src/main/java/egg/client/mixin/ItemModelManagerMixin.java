package egg.client.mixin;

import egg.client.cosmetic.CosmeticsManager;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemModelResolver.class)
public class ItemModelManagerMixin {

    @Inject(
            method = "updateForTopItem",
            at = @At("RETURN")
    )
    private void onClearAndUpdate(
            ItemStackRenderState renderState,
            ItemStack stack,
            ItemDisplayContext displayContext,
            Level world,
            ItemOwner heldItemContext,
            int seed,
            CallbackInfo ci
    ) {
        if (CosmeticsManager.isSword(stack)) {
            LivingEntity entity = (heldItemContext instanceof LivingEntity le) ? le : null;
            CosmeticsManager.getInstance().applySwordRenderState(renderState, stack, entity, displayContext);
        }
    }

    @Inject(
            method = "updateForLiving",
            at = @At("RETURN")
    )
    private void onUpdateForLivingEntity(
            ItemStackRenderState renderState,
            ItemStack stack,
            ItemDisplayContext displayContext,
            LivingEntity entity,
            CallbackInfo ci
    ) {
        if (CosmeticsManager.isSword(stack)) {
            CosmeticsManager.getInstance().applySwordRenderState(renderState, stack, entity, displayContext);
        }
    }

    @Inject(
            method = "updateForNonLiving",
            at = @At("RETURN")
    )
    private void onUpdateForNonLivingEntity(
            ItemStackRenderState renderState,
            ItemStack stack,
            ItemDisplayContext displayContext,
            Entity entity,
            CallbackInfo ci
    ) {
        if (CosmeticsManager.isSword(stack)) {
            CosmeticsManager.getInstance().applySwordRenderState(renderState, stack, null, displayContext);
        }
    }
}
