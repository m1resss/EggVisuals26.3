package egg.client.mixin;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(MultiPlayerGameMode.class)
public interface ClientPlayerInteractionManagerAccessor {
    @Accessor("destroyProgress")
    float getCurrentBreakingProgress();

    @Accessor("destroyBlockPos")
    BlockPos getCurrentBreakingPos();

    @Accessor("isDestroying")
    boolean isBreakingBlock();
}
