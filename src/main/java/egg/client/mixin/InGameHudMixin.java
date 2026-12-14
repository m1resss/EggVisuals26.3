package egg.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import egg.client.module.ModuleManager;
import egg.client.module.misc.ServerAssistant;
import egg.client.module.render.AppleSkin;
import egg.client.module.render.Cooldowns;
import egg.client.module.render.Crosshair;
import egg.client.module.render.Hotbar;
import egg.client.module.render.NoRender;
import egg.client.render.GuiOverlays;
import egg.client.render.animation.HudAnimations;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public abstract class InGameHudMixin {
    @Shadow protected abstract Player getCameraPlayer();

    @Inject(method = "extractFood", at = @At("TAIL"))
    private void egg$renderSaturation(GuiGraphicsExtractor context, Player player, int foodY, int right, CallbackInfo ci) {
        AppleSkin skin = ModuleManager.getInstance().getModule(AppleSkin.class);
        if (skin != null && skin.isEnabled()) {
            GuiOverlays.beforeGui(context, () -> skin.render(context, player, foodY, right));
        }
    }

    @Inject(method = "extractItemHotbar", at = @At("HEAD"))
    private void egg$renderGlassHotbar(GuiGraphicsExtractor context, DeltaTracker deltaTracker, CallbackInfo ci) {
        Hotbar hotbar = Hotbar.getInstance();
        if (hotbar == null || !hotbar.isEnabled()) return;
        Player player = this.getCameraPlayer();
        if (player == null) return;
        GuiOverlays.beforeGui(context, () -> hotbar.render(context, player));
    }

    @WrapOperation(
            method = "extractItemHotbar",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V"
            )
    )
    private void egg$suppressVanillaHotbarSprites(GuiGraphicsExtractor context, RenderPipeline pipeline, Identifier sprite,
                                                  int x, int y, int width, int height, Operation<Void> original) {
        Hotbar hotbar = Hotbar.getInstance();
        if (hotbar != null && hotbar.isEnabled() && sprite != null) {
            String path = sprite.getPath();
            if ("hud/hotbar".equals(path)
                    || "hud/hotbar_selection".equals(path)
                    || "hud/hotbar_offhand_left".equals(path)
                    || "hud/hotbar_offhand_right".equals(path)) {
                return;
            }
        }
        original.call(context, pipeline, sprite, x, y, width, height);
    }

    @WrapOperation(
            method = "extractItemHotbar",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/Hud;extractSlot(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IILnet/minecraft/client/DeltaTracker;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/item/ItemStack;I)V"
            )
    )
    private void egg$liftSelectedHotbarSlot(Hud instance, GuiGraphicsExtractor context, int x, int y,
                                            DeltaTracker counter, Player player, ItemStack stack, int seed,
                                            Operation<Void> original) {
        Hotbar hotbar = Hotbar.getInstance();
        if (hotbar != null && hotbar.isEnabled()) {
            int rel = x - (context.guiWidth() / 2 - 88);
            if (rel >= 0 && rel % 20 == 0 && (rel / 20) < 9) {
                float lift = hotbar.getSlotLiftPixels(rel / 20);
                if (Math.abs(lift) > 0.05f) {
                    context.pose().pushMatrix();
                    context.pose().translate(0.0f, lift);
                    try {
                        original.call(instance, context, x, y, counter, player, stack, seed);
                    } finally {
                        context.pose().popMatrix();
                    }
                    return;
                }
            }
        }
        original.call(instance, context, x, y, counter, player, stack, seed);
    }

    @Inject(method = "extractSlot", at = @At("TAIL"))
    private void egg$drawHotbarCooldown(GuiGraphicsExtractor context, int x, int y, DeltaTracker counter,
                                       Player player, ItemStack stack, int seed, CallbackInfo ci) {
        GuiOverlays.beforeGui(context, () -> {
            ServerAssistant assistant = ServerAssistant.getInstance();
            if (assistant != null) assistant.drawHotbarBind(context, x, y, player, stack);
            Cooldowns cooldowns = Cooldowns.getInstance();
            if (cooldowns != null) cooldowns.drawHotbarTimer(context, x, y, player, stack);
        });
    }

    @Inject(method = "extractTextureOverlay", at = @At("HEAD"), cancellable = true)
    private void onRenderOverlay(GuiGraphicsExtractor context, Identifier texture, float opacity, CallbackInfo ci) {
        NoRender noRender = ModuleManager.getInstance().getModule(NoRender.class);
        if (noRender != null && noRender.isEnabled()) {
            if (texture != null && texture.getPath().contains("pumpkin") && noRender.getPumpkin().isEnabled()) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "extractVignette", at = @At("HEAD"), cancellable = true)
    private void onRenderVignetteOverlay(GuiGraphicsExtractor context, Entity entity, CallbackInfo ci) {
        NoRender noRender = ModuleManager.getInstance().getModule(NoRender.class);
        if (noRender != null && noRender.isEnabled() && noRender.getVignette().isEnabled()) {
            ci.cancel();
        }
    }

    @Inject(method = "extractCrosshair", at = @At("HEAD"), cancellable = true)
    private void onRenderCrosshair(GuiGraphicsExtractor context, DeltaTracker tickCounter, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.gui.screen() != null) {
            ci.cancel();
            return;
        }
        Crosshair crosshair = ModuleManager.getInstance().getModule(Crosshair.class);
        if (crosshair != null && crosshair.isEnabled()) {
            GuiOverlays.beforeGui(context, () -> crosshair.render(context, tickCounter));
            ci.cancel();
        }
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void egg$renderClosingTabList(GuiGraphicsExtractor context, DeltaTracker tickCounter, CallbackInfo ci) {
        GuiOverlays.beforeGui(context, () -> HudAnimations.INSTANCE.renderClosingTabList(context));
    }
}
