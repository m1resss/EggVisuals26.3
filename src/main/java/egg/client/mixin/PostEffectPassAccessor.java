package egg.client.mixin;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;
import net.minecraft.client.renderer.PostPass;

@Mixin(PostPass.class)
public interface PostEffectPassAccessor {
    @Accessor("customUniforms")
    Map<String, GpuBuffer> egg$getUniformBuffers();
}
