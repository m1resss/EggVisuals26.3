package egg.client.mixin;

import egg.client.module.ModuleManager;
import egg.client.module.misc.Globals;
import egg.client.render.animation.HudAnimations;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerTabOverlay.class)
public abstract class PlayerListHudMixin {
    @Shadow
    private boolean visible;

    @Unique
    private boolean egg$transformed;

    @Inject(method = "getNameForDisplay", at = @At("RETURN"), cancellable = true)
    private void egg$addEggToPlayerName(PlayerInfo entry, CallbackInfoReturnable<Component> cir) {
        Globals globals = ModuleManager.getInstance().getModule(Globals.class);
        if (globals != null && globals.isEnabled() && globals.isInTab() && Globals.isEggUser(entry)) {
            Component original = cir.getReturnValue();
            if (original != null) {
                String cleanName = (entry.getProfile() != null) ? entry.getProfile().name() : null;
                cir.setReturnValue(globals.formatPlayerName(original, cleanName));
            }
        }
    }

    @Inject(method = "setVisible", at = @At("HEAD"))
    private void egg$trackVisibility(boolean flag, CallbackInfo callbackInfo) {
        if (this.visible != flag) {
            HudAnimations.INSTANCE.setTabListVisible(flag);
        }
    }

    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void egg$pushTabAnimation(GuiGraphicsExtractor drawContext, int scaledWidth, Scoreboard scoreboard, Objective scoreboardObjective, CallbackInfo callbackInfo) {
        this.egg$transformed = HudAnimations.INSTANCE.beginTabListTransform(drawContext, scaledWidth);
    }

    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void egg$popTabAnimation(GuiGraphicsExtractor drawContext, int scaledWidth, Scoreboard scoreboard, Objective scoreboardObjective, CallbackInfo callbackInfo) {
        if (this.egg$transformed) {
            this.egg$transformed = false;
            HudAnimations.INSTANCE.endTabListTransform(drawContext);
        }
    }
}
