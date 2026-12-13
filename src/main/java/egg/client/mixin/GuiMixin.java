package egg.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import egg.client.command.waypoint.WaypointManager;
import egg.client.module.ModuleManager;
import egg.client.module.render.*;
import egg.client.render.GuiOverlays;
import egg.client.render.animation.HudAnimations;
import egg.client.render.msdf.Draw2DProcessor;
import egg.client.render.msdf.ScissorUtil;
import egg.client.ui.screen.EggTitleScreen;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public abstract class GuiMixin {
    @Shadow private Screen screen;
    @Shadow private boolean clientLevelTeardownInProgress;

    @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
    private Screen egg$replaceTitleScreen(Screen screen) {
        if (screen instanceof TitleScreen) {
            return new EggTitleScreen();
        }
        if (screen == null && Minecraft.getInstance().level == null && !this.clientLevelTeardownInProgress) {
            return new EggTitleScreen();
        }
        return screen;
    }

    @Inject(method = "setScreen", at = @At("HEAD"))
    private void onSetScreen(Screen screen, CallbackInfo ci) {
        HudAnimations.INSTANCE.onScreenChange(this.screen, screen);
    }

    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void egg$beginGuiExtraction(CallbackInfo ci) {
        GuiOverlays.beginExtraction();
    }

    @Inject(
            method = "extractRenderState",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/client/gui/Gui;overlay:Lnet/minecraft/client/gui/screens/Overlay;",
                    ordinal = 0
            )
    )
    private void onRenderHudBeforeOverlays(DeltaTracker tickCounter, boolean tick, boolean renderWorld, CallbackInfo ci, @Local GuiGraphicsExtractor context) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.gui.hud.isHidden() || mc.gui.overlay() != null || (mc.gui.screen() != null && !(mc.gui.screen() instanceof ChatScreen))) {
            return;
        }
        GuiOverlays.beforeGui(context, () -> renderCustomHud(context, tickCounter));
    }

    @Unique
    private void renderCustomHud(GuiGraphicsExtractor context, DeltaTracker tickCounter) {
        ScissorUtil.reset();
        if (Interface.isHudBlurEnabled()) {
            Draw2DProcessor.INSTANCE.captureBlur(Interface.getHudBlurStrength());
        }

        Interface iface = ModuleManager.getInstance().getModule(Interface.class);

        if (iface != null && iface.isEnabled()) {

            iface.render(context, tickCounter);

        }

        PotionHUD potionHUD = ModuleManager.getInstance().getModule(PotionHUD.class);

        if (potionHUD != null && potionHUD.isEnabled()) {

            potionHUD.render(context, tickCounter);

        }

        Cooldowns cooldowns = ModuleManager.getInstance().getModule(Cooldowns.class);

        if (cooldowns != null && cooldowns.isEnabled()) {

            cooldowns.render(context, tickCounter);

        }

        ArmorHUD armorHUD = ModuleManager.getInstance().getModule(ArmorHUD.class);
        if (armorHUD != null && armorHUD.isEnabled()) {
            armorHUD.render(context, tickCounter);
        }

        Keybinds keybinds = ModuleManager.getInstance().getModule(Keybinds.class);
        if (keybinds != null && keybinds.isEnabled()) {
            keybinds.render(context, tickCounter);
        }

        EventTracker tracker = ModuleManager.getInstance().getModule(EventTracker.class);
        if (tracker != null && tracker.isEnabled()) {
            tracker.render(context, tickCounter);
        }

        Hitmarker hitmarker = ModuleManager.getInstance().getModule(Hitmarker.class);

        if (hitmarker != null && hitmarker.isEnabled()) {

            hitmarker.render(context, tickCounter);

        }

        Crosshair crosshair = ModuleManager.getInstance().getModule(Crosshair.class);
        if (crosshair != null && crosshair.isEnabled()) {
            crosshair.renderDamageIndicator(context, tickCounter);
        }

        ViewModel vm = ModuleManager.getInstance().getModule(ViewModel.class);

        if (vm != null && vm.isEnabled()) {

            vm.render(context, tickCounter);

        }

        BreakBlock bb = ModuleManager.getInstance().getModule(BreakBlock.class);

        if (bb != null && bb.isEnabled()) {

            bb.render(context, tickCounter);

        }


        TargetHUD targetHUD = ModuleManager.getInstance().getModule(TargetHUD.class);

        if (targetHUD != null && targetHUD.isEnabled()) {

            targetHUD.render(context, tickCounter);

        }

        ItemESP itemESP = ModuleManager.getInstance().getModule(ItemESP.class);
        if (itemESP != null && itemESP.isEnabled()) {
            itemESP.render2D(context, tickCounter);
        }

        NameTags nameTags = ModuleManager.getInstance().getModule(NameTags.class);
        if (nameTags != null && nameTags.isEnabled()) {
            nameTags.render2D(context, tickCounter);
        }

        egg.client.module.render.Hearts hearts = ModuleManager.getInstance().getModule(egg.client.module.render.Hearts.class);
        if (hearts != null && hearts.isEnabled()) {
            hearts.render2D(context, tickCounter);
        }

        PearlPredict pearlPredict = ModuleManager.getInstance().getModule(PearlPredict.class);
        if (pearlPredict != null && pearlPredict.isEnabled() && Minecraft.getInstance().gui.screen() == null) {
            pearlPredict.render(context, false, 0, 0);
        }

        WaypointManager.getInstance().render(context);

        LethalZone lethalZone = ModuleManager.getInstance().getModule(LethalZone.class);
        if (lethalZone != null && lethalZone.isEnabled()) {
            lethalZone.render2D(context);
        }

        DamageNumbers damageNumbers = ModuleManager.getInstance().getModule(DamageNumbers.class);
        if (damageNumbers != null && damageNumbers.isEnabled()) {
            damageNumbers.render2D(context);
        }
    }

}
