package egg.client.mixin;

import com.mojang.blaze3d.platform.InputConstants;

import egg.client.module.ModuleManager;
import egg.client.render.StartupOverlayControl;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonInfo;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public class MouseMixin {
    @Shadow @Final private Minecraft minecraft;

    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void onMouseButtonInject(long window, MouseButtonInfo mouseInput, int action, CallbackInfo ci) {
        if (action == InputConstants.PRESS && minecraft != null && window == minecraft.getWindow().handle()
                && minecraft.gui.overlay() instanceof StartupOverlayControl startup && startup.egg$skipStartup()) {
            ci.cancel();
            return;
        }

        int button = egg.client.util.InputAccess.legacyMouseButton(mouseInput.button());

        if ((action == InputConstants.PRESS || action == InputConstants.RELEASE) && (button == 0 || button == 1)
                && minecraft != null && minecraft.gui.screen() == null && minecraft.player != null
                && minecraft.player.getMainHandItem().isEmpty()) {
            egg.client.module.render.ChromeWorld cw = ModuleManager.getInstance().getModule(egg.client.module.render.ChromeWorld.class);
            if (cw != null && cw.isEnabled() && cw.onWorldMouseButton(button, action == InputConstants.PRESS)) {
                ci.cancel();
                return;
            }
        }

        if (minecraft != null && minecraft.gui.screen() instanceof InventoryScreen invScreen) {
            float mouseX = (float) minecraft.mouseHandler.xpos() * (float) minecraft.getWindow().getGuiScaledWidth() / (float) minecraft.getWindow().getScreenWidth();
            float mouseY = (float) minecraft.mouseHandler.ypos() * (float) minecraft.getWindow().getGuiScaledHeight() / (float) minecraft.getWindow().getScreenHeight();

            if (action == InputConstants.PRESS) {
                if (egg.client.ui.widget.InventoryScreenOverlay.mouseClicked(invScreen, mouseX, mouseY, button)) {
                    ci.cancel();
                    return;
                }
            }
        }

        if (minecraft != null && minecraft.gui.screen() instanceof ChatScreen) {
            float mouseX = (float) minecraft.mouseHandler.xpos() * (float) minecraft.getWindow().getGuiScaledWidth() / (float) minecraft.getWindow().getScreenWidth();
            float mouseY = (float) minecraft.mouseHandler.ypos() * (float) minecraft.getWindow().getGuiScaledHeight() / (float) minecraft.getWindow().getScreenHeight();

            if (action == InputConstants.RELEASE) {
                egg.client.module.render.PearlPredict pearlPredict = ModuleManager.getInstance().getModule(egg.client.module.render.PearlPredict.class);
                if (pearlPredict != null && pearlPredict.isEnabled()) {
                    pearlPredict.finishDrag(button);
                }

                egg.client.module.render.TargetHUD targetHUD = ModuleManager.getInstance().getModule(egg.client.module.render.TargetHUD.class);
                if (targetHUD != null && targetHUD.isEnabled()) {
                    targetHUD.onChatMouseReleased(mouseX, mouseY, button);
                }

                egg.client.module.render.Cooldowns cooldowns = ModuleManager.getInstance().getModule(egg.client.module.render.Cooldowns.class);
                if (cooldowns != null && cooldowns.isEnabled()) {
                    cooldowns.onChatMouseReleased(mouseX, mouseY, button);
                }

                egg.client.module.render.PotionHUD potionHUD = ModuleManager.getInstance().getModule(egg.client.module.render.PotionHUD.class);
                if (potionHUD != null && potionHUD.isEnabled()) {
                    potionHUD.onChatMouseReleased(mouseX, mouseY, button);
                }

                egg.client.module.render.ArmorHUD armorHUD = ModuleManager.getInstance().getModule(egg.client.module.render.ArmorHUD.class);
                if (armorHUD != null && armorHUD.isEnabled()) {
                    armorHUD.onChatMouseReleased(mouseX, mouseY, button);
                }

                egg.client.module.render.Interface iface = ModuleManager.getInstance().getModule(egg.client.module.render.Interface.class);
                if (iface != null && iface.isEnabled()) {
                    iface.onChatMouseReleased(mouseX, mouseY, button);
                }

                egg.client.module.render.Keybinds keybinds = ModuleManager.getInstance().getModule(egg.client.module.render.Keybinds.class);
                if (keybinds != null && keybinds.isEnabled()) {
                    keybinds.onChatMouseReleased(mouseX, mouseY, button);
                }

                egg.client.module.render.EventTracker tracker = ModuleManager.getInstance().getModule(egg.client.module.render.EventTracker.class);
                if (tracker != null && tracker.isEnabled()) {
                    tracker.onChatMouseReleased(mouseX, mouseY, button);
                }
            }
        }

        egg.client.module.render.ViewModel vm = ModuleManager.getInstance().getModule(egg.client.module.render.ViewModel.class);
        if (vm != null && vm.isEnabled()) {
            if (vm.onClick(button, action)) {
                return;
            }
        }

        if (action == InputConstants.PRESS && minecraft != null) {
            int openGuiKey = egg.client.module.misc.ClientSettings.getOpenKey();
            if (openGuiKey >= 1000 && (1000 + button) == openGuiKey) {
                if (minecraft.gui.screen() == null) {
                    minecraft.gui.setScreen(egg.client.ui.ClickGuiScreen.getInstance());
                    ci.cancel();
                    return;
                } else if (minecraft.gui.screen() instanceof egg.client.ui.ClickGuiScreen gui) {
                    gui.closeWithAnimation();
                    ci.cancel();
                    return;
                }
            }
        }

        if ((action == InputConstants.PRESS || action == InputConstants.RELEASE) && minecraft != null) {
            int mouseKey = 1000 + button;
            if (minecraft.gui.screen() == null) {
                ModuleManager.getInstance().onKey(mouseKey, action);
                egg.client.module.player.ThirdPerson tp = egg.client.module.player.ThirdPerson.getInstance();
                if (button >= 2 && tp != null && !tp.isBlocked() && tp.getKey() == mouseKey) {
                    ci.cancel();
                    return;
                }
            } else if (action == InputConstants.RELEASE) {
                egg.client.module.player.ThirdPerson tp = egg.client.module.player.ThirdPerson.getInstance();
                if (tp != null && tp.isEnabled() && tp.isHoldMode() && tp.getKey() == mouseKey) {
                    tp.setEnabled(false);
                }
            }
        }
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void onMouseScrollInject(long window, double horizontal, double vertical, CallbackInfo ci) {
        egg.client.module.render.ChromeWorld cw = ModuleManager.getInstance().getModule(egg.client.module.render.ChromeWorld.class);
        if (cw != null && cw.onWorldMouseScroll(vertical)) {
            ci.cancel();
            return;
        }

        if (minecraft != null && minecraft.gui.screen() instanceof ChatScreen && minecraft.getWindow() != null) {
            float mouseX = (float) minecraft.mouseHandler.xpos() * (float) minecraft.getWindow().getGuiScaledWidth() / (float) minecraft.getWindow().getScreenWidth();
            float mouseY = (float) minecraft.mouseHandler.ypos() * (float) minecraft.getWindow().getGuiScaledHeight() / (float) minecraft.getWindow().getScreenHeight();

            egg.client.module.render.PearlPredict pearlPredict = ModuleManager.getInstance().getModule(egg.client.module.render.PearlPredict.class);
            if (pearlPredict != null && pearlPredict.isEnabled() && pearlPredict.onMouseScrolled(mouseX, mouseY, vertical)) {
                ci.cancel();
                return;
            }

            egg.client.module.render.Interface iface = ModuleManager.getInstance().getModule(egg.client.module.render.Interface.class);
            if (iface != null && iface.isEnabled()) {
                if (iface.onMouseScrolled(mouseX, mouseY, vertical)) {
                    ci.cancel();
                    return;
                }
            }

            egg.client.module.render.Cooldowns cooldowns = ModuleManager.getInstance().getModule(egg.client.module.render.Cooldowns.class);
            if (cooldowns != null && cooldowns.isEnabled()) {
                if (cooldowns.onMouseScrolled(mouseX, mouseY, vertical)) {
                    ci.cancel();
                    return;
                }
            }

            egg.client.module.render.PotionHUD potionHUD = ModuleManager.getInstance().getModule(egg.client.module.render.PotionHUD.class);
            if (potionHUD != null && potionHUD.isEnabled()) {
                if (potionHUD.onMouseScrolled(mouseX, mouseY, vertical)) {
                    ci.cancel();
                    return;
                }
            }

            egg.client.module.render.ArmorHUD armorHUD = ModuleManager.getInstance().getModule(egg.client.module.render.ArmorHUD.class);
            if (armorHUD != null && armorHUD.isEnabled()) {
                if (armorHUD.onMouseScrolled(mouseX, mouseY, vertical)) {
                    ci.cancel();
                    return;
                }
            }

            egg.client.module.render.Keybinds keybinds = ModuleManager.getInstance().getModule(egg.client.module.render.Keybinds.class);
            if (keybinds != null && keybinds.isEnabled()) {
                if (keybinds.onMouseScrolled(mouseX, mouseY, vertical)) {
                    ci.cancel();
                    return;
                }
            }

            egg.client.module.render.TargetHUD targetHUD = ModuleManager.getInstance().getModule(egg.client.module.render.TargetHUD.class);
            if (targetHUD != null && targetHUD.isEnabled()) {
                if (targetHUD.onMouseScrolled(mouseX, mouseY, vertical)) {
                    ci.cancel();
                    return;
                }
            }
        }

        egg.client.module.render.ViewModel vm = ModuleManager.getInstance().getModule(egg.client.module.render.ViewModel.class);
        if (vm != null && vm.isEnabled()) {
            if (vm.onScroll(vertical)) {
                ci.cancel();
            }
        }
    }
}
