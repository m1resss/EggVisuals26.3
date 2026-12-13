package egg.client.mixin;

import egg.client.render.world.ItemGroundPose;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ItemEntityRenderState.class)
public class ItemEntityRenderStateMixin implements ItemGroundPose.Carrier {
    @Unique
    private ItemGroundPose egg$pose;
    @Unique
    private int egg$rareColor;

    @Override
    public ItemGroundPose egg$getPose() {
        return egg$pose;
    }

    @Override
    public void egg$setPose(ItemGroundPose pose) {
        egg$pose = pose;
    }

    @Override
    public int egg$getRareColor() {
        return egg$rareColor;
    }

    @Override
    public void egg$setRareColor(int color) {
        egg$rareColor = color;
    }
}
