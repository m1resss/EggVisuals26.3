package egg.client.mixin;

import egg.client.ui.HudEditorScreen;
import egg.client.module.ModuleManager;
import egg.client.module.render.Interface;
import egg.client.module.render.PotionHUD;
import egg.client.module.render.PearlPredict;
import egg.client.module.render.ArmorHUD;
import egg.client.module.render.Keybinds;
import egg.client.module.render.Cooldowns;
import egg.client.module.render.EventTracker;
import egg.client.module.render.TargetHUD;
import egg.client.render.GuiOverlays;
import egg.client.render.animation.HudAnimations;
import egg.client.render.hud.HudContextMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChatScreen.class)
public class ChatScreenMixin {

    @Unique
    private long egg$openedAt;
    @Unique
    private boolean egg$shifted;

    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void egg$pushChatOpenAnimation(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (this.egg$openedAt == 0L) {
            this.egg$openedAt = System.currentTimeMillis();
        }
        float offset = HudAnimations.INSTANCE.getChatOpenOffset(this.egg$openedAt);
        if (offset != 0.0F) {
            context.pose().pushMatrix();
            context.pose().translate(0.0F, offset);
            this.egg$shifted = true;
        }
    }

    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void egg$popChatOpenAnimation(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (this.egg$shifted) {
            this.egg$shifted = false;
            context.pose().popMatrix();
        }
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void onRenderChatScreenTail(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        GuiOverlays.beforeGui(context, () -> { egg$renderHudEditor(context, mouseX, mouseY); HudEditorScreen.chatButton(mouseX, mouseY); });
    }

    @Unique
    private void egg$renderHudEditor(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        Interface iface = ModuleManager.getInstance().getModule(Interface.class);
        if (iface != null && iface.isEnabled()) {
            iface.renderChatOverlay(context, mouseX, mouseY);
        }
        PotionHUD potionHUD = ModuleManager.getInstance().getModule(PotionHUD.class);
        if (potionHUD != null && potionHUD.isEnabled()) {
            potionHUD.renderChatOverlay(context, mouseX, mouseY);
        }
        Cooldowns cooldowns = ModuleManager.getInstance().getModule(Cooldowns.class);
        if (cooldowns != null && cooldowns.isEnabled()) {
            cooldowns.renderChatOverlay(context, mouseX, mouseY);
        }
        TargetHUD targetHUD = ModuleManager.getInstance().getModule(TargetHUD.class);
        if (targetHUD != null && targetHUD.isEnabled()) {
            targetHUD.renderChatOverlay(context, mouseX, mouseY);
        }
        ArmorHUD armorHUD = ModuleManager.getInstance().getModule(ArmorHUD.class);
        if (armorHUD != null && armorHUD.isEnabled()) {
            armorHUD.renderChatOverlay(context, mouseX, mouseY);
        }
        Keybinds keybinds = ModuleManager.getInstance().getModule(Keybinds.class);
        if (keybinds != null && keybinds.isEnabled()) {
            keybinds.renderChatOverlay(context, mouseX, mouseY);
        }
        EventTracker tracker = ModuleManager.getInstance().getModule(EventTracker.class);
        if (tracker != null && tracker.isEnabled()) {
            tracker.renderChatOverlay(context, mouseX, mouseY);
        }
        PearlPredict pearlPredict = ModuleManager.getInstance().getModule(PearlPredict.class);
        if (pearlPredict != null && pearlPredict.isEnabled()) {
            pearlPredict.render(context, true, mouseX, mouseY);
        }
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void onChatMouseClicked(MouseButtonEvent click, boolean bl, CallbackInfoReturnable<Boolean> cir) {
        if (HudEditorScreen.open((ChatScreen)(Object)this,click)) {
            cir.setReturnValue(true);
            return;
        }
        if (HudContextMenu.clickActive(click.x(), click.y(), egg.client.util.InputAccess.legacyMouseButton(click.button()))) {
            cir.setReturnValue(true);
            return;
        }

        PearlPredict pearlPredict = ModuleManager.getInstance().getModule(PearlPredict.class);
        if (pearlPredict != null && pearlPredict.isEnabled() && pearlPredict.onChatMouseClicked(click.x(), click.y(), egg.client.util.InputAccess.legacyMouseButton(click.button()))) {
            cir.setReturnValue(true);
            return;
        }
        EventTracker tracker = ModuleManager.getInstance().getModule(EventTracker.class);
        if (tracker != null && tracker.isEnabled()) {
            if (tracker.onChatMouseClicked(click.x(), click.y(), egg.client.util.InputAccess.legacyMouseButton(click.button()))) {
                cir.setReturnValue(true);
                return;
            }
        }
        Keybinds keybinds = ModuleManager.getInstance().getModule(Keybinds.class);
        if (keybinds != null && keybinds.isEnabled()) {
            if (keybinds.onChatMouseClicked(click.x(), click.y(), egg.client.util.InputAccess.legacyMouseButton(click.button()))) {
                cir.setReturnValue(true);
                return;
            }
        }
        ArmorHUD armorHUD = ModuleManager.getInstance().getModule(ArmorHUD.class);
        if (armorHUD != null && armorHUD.isEnabled()) {
            if (armorHUD.onChatMouseClicked(click.x(), click.y(), egg.client.util.InputAccess.legacyMouseButton(click.button()))) {
                cir.setReturnValue(true);
                return;
            }
        }
        TargetHUD targetHUD = ModuleManager.getInstance().getModule(TargetHUD.class);
        if (targetHUD != null && targetHUD.isEnabled()) {
            if (targetHUD.onChatMouseClicked(click.x(), click.y(), egg.client.util.InputAccess.legacyMouseButton(click.button()))) {
                cir.setReturnValue(true);
                return;
            }
        }
        Cooldowns cooldowns = ModuleManager.getInstance().getModule(Cooldowns.class);
        if (cooldowns != null && cooldowns.isEnabled()) {
            if (cooldowns.onChatMouseClicked(click.x(), click.y(), egg.client.util.InputAccess.legacyMouseButton(click.button()))) {
                cir.setReturnValue(true);
                return;
            }
        }
        PotionHUD potionHUD = ModuleManager.getInstance().getModule(PotionHUD.class);
        if (potionHUD != null && potionHUD.isEnabled()) {
            if (potionHUD.onChatMouseClicked(click.x(), click.y(), egg.client.util.InputAccess.legacyMouseButton(click.button()))) {
                cir.setReturnValue(true);
                return;
            }
        }
        Interface iface = ModuleManager.getInstance().getModule(Interface.class);
        if (iface != null && iface.isEnabled()) {
            if (iface.onChatMouseClicked(click.x(), click.y(), egg.client.util.InputAccess.legacyMouseButton(click.button()))) {
                cir.setReturnValue(true);
            }
        }
    }

    @Inject(method = "mouseScrolled", at = @At("HEAD"), cancellable = true)
    private void onChatMouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount, CallbackInfoReturnable<Boolean> cir) {
        EventTracker tracker = ModuleManager.getInstance().getModule(EventTracker.class);
        if (tracker != null && tracker.isEnabled()) {
            if (tracker.onMouseScrolled(mouseX, mouseY, verticalAmount)) {
                cir.setReturnValue(true);
                return;
            }
        }
        Keybinds keybinds = ModuleManager.getInstance().getModule(Keybinds.class);
        if (keybinds != null && keybinds.isEnabled()) {
            if (keybinds.onMouseScrolled(mouseX, mouseY, verticalAmount)) {
                cir.setReturnValue(true);
                return;
            }
        }
        Interface iface = ModuleManager.getInstance().getModule(Interface.class);
        if (iface != null && iface.isEnabled()) {
            if (iface.onMouseScrolled(mouseX, mouseY, verticalAmount)) {
                cir.setReturnValue(true);
                return;
            }
        }
        Cooldowns cooldowns = ModuleManager.getInstance().getModule(Cooldowns.class);
        if (cooldowns != null && cooldowns.isEnabled()) {
            if (cooldowns.onMouseScrolled(mouseX, mouseY, verticalAmount)) {
                cir.setReturnValue(true);
                return;
            }
        }
        PotionHUD potionHUD = ModuleManager.getInstance().getModule(PotionHUD.class);
        if (potionHUD != null && potionHUD.isEnabled()) {
            if (potionHUD.onMouseScrolled(mouseX, mouseY, verticalAmount)) {
                cir.setReturnValue(true);
                return;
            }
        }
        ArmorHUD armorHUD = ModuleManager.getInstance().getModule(ArmorHUD.class);
        if (armorHUD != null && armorHUD.isEnabled()) {
            if (armorHUD.onMouseScrolled(mouseX, mouseY, verticalAmount)) {
                cir.setReturnValue(true);
                return;
            }
        }
        TargetHUD targetHUD = ModuleManager.getInstance().getModule(TargetHUD.class);
        if (targetHUD != null && targetHUD.isEnabled()) {
            if (targetHUD.onMouseScrolled(mouseX, mouseY, verticalAmount)) {
                cir.setReturnValue(true);
            }
        }
    }
}
