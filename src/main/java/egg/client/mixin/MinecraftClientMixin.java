package egg.client.mixin;

import egg.client.module.ModuleManager;
import egg.client.module.misc.TickSync;
import egg.client.render.animation.HudAnimations;
import egg.client.ui.screen.EggTitleScreen;
import egg.client.util.AudioPlayer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public abstract class MinecraftClientMixin {

    @Shadow public ClientLevel level;

    @Inject(method = "getTickTargetMillis", at = @At("HEAD"), cancellable = true)
    private void onGetTargetMillisPerTick(float millis, CallbackInfoReturnable<Float> cir) {
        TickSync mod = ModuleManager.getInstance().getModule(TickSync.class);
        if (mod != null && mod.isEnabled() && mod.getClientTPS() > 20.0f && this.level != null && this.level.tickRateManager().runsNormally()) {
            cir.setReturnValue(1000.0f / mod.getClientTPS());
        }
    }

    @Inject(method = "updateLevelInEngines(Lnet/minecraft/client/multiplayer/ClientLevel;)V", at = @At("HEAD"))
    private void onSetWorld(ClientLevel world, CallbackInfo ci) {
        if (world == null) {
            AudioPlayer.stopAll();
        }
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void onStop(CallbackInfo ci) {
        AudioPlayer.stopAll();
    }
}
