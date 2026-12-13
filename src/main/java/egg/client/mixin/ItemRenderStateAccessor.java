package egg.client.mixin;

import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.item.ItemDisplayContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ItemStackRenderState.class)
public interface ItemRenderStateAccessor {
    @Accessor("displayContext")
    ItemDisplayContext getDisplayContext();

    @Accessor("displayContext")
    void setDisplayContext(ItemDisplayContext displayContext);

    @Accessor("layers")
    ItemStackRenderState.LayerRenderState[] getLayers();

    @Accessor("activeLayerCount")
    int getLayerCount();
}
