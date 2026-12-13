package egg.client.mixin;

import com.mojang.renderpearl.api.pipeline.ShaderType;
import egg.client.render.msdf.pipeline.ShaderStore;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net.minecraft.client.renderer.ShaderManager$Configs")
public class ShaderLoaderMixin {
    @Inject(method = "getShader", at = @At("HEAD"), cancellable = true)
    private void delta$provideEmbeddedSource(Identifier id, ShaderType type, CallbackInfoReturnable<String> cir) {
        String source = ShaderStore.getSource(id, type);
        if (source != null) cir.setReturnValue(source);
    }
}
