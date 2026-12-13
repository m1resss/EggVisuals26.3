package egg.client.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import egg.client.module.render.WorldTweaks;
import egg.client.render.world.FrostFoliage;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Util;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BlockColors.class)
public abstract class BlockColorsMixin {
    @Unique
    private static final Function<List<BlockTintSource>, List<BlockTintSource>> egg$frostLayers =
            Util.memoize(original -> {
                var layers = new ArrayList<>(original);
                layers.set(0, new FrostTint(layers.getFirst()));
                return List.copyOf(layers);
            });

    @ModifyReturnValue(method = "getTintSources", at = @At("RETURN"))
    private List<BlockTintSource> egg$frostTintSources(List<BlockTintSource> sources, BlockState state) {
        if (sources.isEmpty() || !(state.is(Blocks.BIRCH_LEAVES) || state.is(Blocks.SPRUCE_LEAVES))) return sources;
        return egg$frostLayers.apply(sources);
    }

    private record FrostTint(BlockTintSource original) implements BlockTintSource {
        @Override public int color(BlockState state) {
            return original.color(state);
        }

        @Override public int colorInWorld(BlockState state, BlockAndTintGetter world, BlockPos pos) {
            int color = original.colorInWorld(state, world, pos);
            var tweaks = WorldTweaks.getInstance();
            if (tweaks == null || !tweaks.frozenFoliage()) return color;
            return state.is(Blocks.BIRCH_LEAVES) ? FrostFoliage.tint(color, 13821144, 0.85f)
                    : FrostFoliage.tint(color, 7310458, 0.6f);
        }

        @Override public int colorAsTerrainParticle(BlockState state, BlockAndTintGetter world, BlockPos pos) {
            return original.colorAsTerrainParticle(state, world, pos);
        }

        @Override public Set<Property<?>> relevantProperties() {
            return original.relevantProperties();
        }
    }
}
