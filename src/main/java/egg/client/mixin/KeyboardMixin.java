package egg.client.mixin;

import com.mojang.blaze3d.platform.InputConstants;

import egg.client.module.ModuleManager;
import egg.client.module.player.ThirdPerson;
import egg.client.module.render.LeftHand;
import egg.client.render.StartupOverlayControl;
import egg.client.ui.ClickGuiScreen;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public class KeyboardMixin {
    @Shadow @Final private Minecraft minecraft;

    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void onKeyInject(long window, int action, KeyEvent keyInput, CallbackInfo ci) {
        if (action == InputConstants.PRESS && window == minecraft.getWindow().handle()
                && minecraft.gui.overlay() instanceof StartupOverlayControl startup && startup.egg$skipStartup()) {
            ci.cancel();
            return;
        }

        if (action == InputConstants.RELEASE) {
            int key = keyInput.key();
            if (minecraft.gui.screen() == null) {
                ModuleManager.getInstance().onKey(key, action);
            } else {
                ThirdPerson tp = ThirdPerson.getInstance();
                if (tp != null && tp.isEnabled() && tp.isHoldMode() && tp.getKey() > 0 && key == tp.getKey()) {
                    tp.setEnabled(false);
                }
                LeftHand lh = LeftHand.getInstance();
                if (lh != null && lh.isEnabled() && lh.isHoldMode() && lh.getKey() > 0 && key == lh.getKey()) {
                    lh.setEnabled(false);
                }
            }
            ThirdPerson tp = ThirdPerson.getInstance();
            if (tp != null && !tp.isBlocked() && tp.getKey() > 0 && key == tp.getKey()
                    && (minecraft.gui.screen() == null || tp.isHoldMode())) {
                ci.cancel();
                return;
            }
        }

        if (action == InputConstants.REPEAT && minecraft.gui.screen() == null) {
            ThirdPerson tp = ThirdPerson.getInstance();
            if (tp != null && !tp.isBlocked() && tp.getKey() > 0 && keyInput.key() == tp.getKey()) {
                ci.cancel();
                return;
            }
        }

        if (action == InputConstants.PRESS) {
            int key = keyInput.key();

            int openGuiKey = egg.client.module.misc.ClientSettings.getOpenKey();
            if (openGuiKey > 0 && key == openGuiKey) {
                if (minecraft.gui.screen() == null) {
                    minecraft.gui.setScreen(ClickGuiScreen.getInstance());
                    ci.cancel();
                    return;
                } else if (minecraft.gui.screen() instanceof ClickGuiScreen gui) {
                    gui.closeWithAnimation();
                    ci.cancel();
                    return;
                }
            }

            if (minecraft.gui.screen() == null) {
                ModuleManager.getInstance().onKey(key, action);
                ThirdPerson tp = ThirdPerson.getInstance();
                if (tp != null && !tp.isBlocked() && tp.getKey() > 0 && key == tp.getKey()) {
                    ci.cancel();
                    return;
                }
            } else if (!(minecraft.gui.screen() instanceof ClickGuiScreen)
                    && !(minecraft.gui.screen() instanceof net.minecraft.client.gui.screens.ChatScreen)
                    && !(minecraft.gui.screen() instanceof egg.client.ui.screen.EggTitleScreen)) {
                egg.client.module.misc.Rollback rollback = ModuleManager.getInstance().getModule(egg.client.module.misc.Rollback.class);
                if (rollback != null) {
                    rollback.handleGlobalKey(key);
                }
            }
        }
    }
}
