package egg.client.mixin;

import egg.client.module.misc.ServerAssistant;
import egg.client.render.animation.HudAnimations;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

@Mixin(Screen.class)
public abstract class ScreenMixin {

    @Unique
    private boolean egg$transformed;

    @Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("HEAD"))
    private void egg$beginContainerAnimation(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        this.egg$transformed = HudAnimations.INSTANCE.beginContainerTransform(context, (Screen) (Object) this);
    }

    @Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("RETURN"))
    private void egg$endContainerAnimation(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (this.egg$transformed) {
            this.egg$transformed = false;
            HudAnimations.INSTANCE.endContainerTransform(context);
        }
    }

    @Inject(method = "getTooltipFromItem", at = @At("RETURN"), cancellable = true)
    private static void egg$modifyItemTooltip(Minecraft client, ItemStack stack, CallbackInfoReturnable<List<Component>> cir) {
        List<Component> original = cir.getReturnValue();
        if (original != null && !original.isEmpty()) {
            ServerAssistant sa = ServerAssistant.getInstance();
            if (sa != null && sa.isEnabled()) {
                List<Component> mutable = new ArrayList<>(original);
                sa.modifyTooltip(stack, mutable);
                cir.setReturnValue(mutable);
            }
        }
    }
}
