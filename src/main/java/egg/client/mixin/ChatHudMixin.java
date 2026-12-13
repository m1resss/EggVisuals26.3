package egg.client.mixin;

import egg.client.module.ModuleManager;
import egg.client.module.player.AutoAccept;
import egg.client.render.animation.HudAnimations;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatComponent.class)
public class ChatHudMixin {

    @Inject(
        method = "extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;updatePose(Ljava/util/function/Consumer;)V", shift = At.Shift.AFTER)
    )
    private void egg$offsetChatLines(ChatComponent.ChatGraphicsAccess backend, int currentTick, int mouseX, ChatComponent.DisplayMode displayMode, CallbackInfo ci) {
        float f = HudAnimations.INSTANCE.getChatMessageOffset();
        if (f != 0.0F) {
            backend.updatePose(matrix3x2f -> matrix3x2f.translate(0.0F, f));
        }
    }

    @Inject(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V", at = @At("HEAD"))
    private void onAddMessage(Component message, net.minecraft.network.chat.MessageSignature signature,
                              net.minecraft.client.multiplayer.chat.GuiMessageSource source,
                              net.minecraft.client.multiplayer.chat.GuiMessageTag tag, CallbackInfo ci) {
        if (message == null) return;
        String text = message.getString();

        if (source != net.minecraft.client.multiplayer.chat.GuiMessageSource.PLAYER) {
            HudAnimations.INSTANCE.onChatMessage();
        }

        AutoAccept accept = ModuleManager.getInstance().getModule(AutoAccept.class);
        if (source != net.minecraft.client.multiplayer.chat.GuiMessageSource.PLAYER && accept != null && accept.isEnabled()) {
            accept.onChatMessage(text);
        }

        egg.client.module.render.KillEffect killEffect = ModuleManager.getInstance().getModule(egg.client.module.render.KillEffect.class);
        if (killEffect != null && killEffect.isEnabled()) {
            killEffect.onChatMessage(text);
        }

        egg.client.module.render.EventTracker tracker = ModuleManager.getInstance().getModule(egg.client.module.render.EventTracker.class);
        if (tracker != null && tracker.isEnabled()) {
            tracker.onChatMessage(text);
        }
    }
}
