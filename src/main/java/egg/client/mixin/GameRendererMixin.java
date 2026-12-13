package egg.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import egg.client.command.waypoint.WaypointManager;

import egg.client.module.ModuleManager;
import egg.client.module.render.KillEffect;
import egg.client.render.shader.FeaturePass;
import egg.client.render.shader.FlameUniformStorage;

import egg.client.module.combat.HitColor;

import egg.client.module.render.*;

import egg.client.render.GuiOverlays;
import egg.client.render.msdf.Draw2DProcessor;
import egg.client.render.msdf.ScissorUtil;
import egg.client.render.msdf.pipeline.DrawBatcher;
import egg.client.render.world.HandFrostRenderer;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.RenderBuffers;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import org.joml.Matrix4f;

import org.spongepowered.asm.mixin.Final;

import org.spongepowered.asm.mixin.Mixin;

import org.spongepowered.asm.mixin.Shadow;

import org.spongepowered.asm.mixin.Unique;

import org.spongepowered.asm.mixin.injection.At;

import org.spongepowered.asm.mixin.injection.Inject;

import org.spongepowered.asm.mixin.injection.ModifyArg;

import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)

public abstract class GameRendererMixin {

    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    @Final
    private RenderBuffers renderBuffers;

    @Shadow
    @Final
    private FeatureRenderDispatcher featureRenderDispatcher;

    @Shadow
    @Final
    private Camera mainCamera;

    @Inject(method = "close", at = @At("HEAD"))
    private void egg$closeModelMaskRenderer(CallbackInfo ci) {
        FeaturePass.closeModelMaskRenderer();
        FlameUniformStorage.close();
        egg.client.render.world.HandVaporRenderer.clearGpu();
    }

    @Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
    private void onTiltViewWhenHurt(net.minecraft.client.renderer.state.level.CameraRenderState camera, PoseStack matrices, CallbackInfo ci) {
        NoRender noRender = ModuleManager.getInstance().getModule(NoRender.class);
        if (noRender != null && noRender.isEnabled() && noRender.getHurtCam().isEnabled()) {
            ci.cancel();
        }
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void onRenderHead(CallbackInfo ci) {
        ScissorUtil.reset();
        egg.client.module.player.ThirdPerson tp = egg.client.module.player.ThirdPerson.getInstance();
        if (tp != null) {
            tp.onFrameSync(this.minecraft);
        }
        HitColor hitColor = ModuleManager.getInstance().getModule(HitColor.class);
        GameRenderer self = (GameRenderer) (Object) this;
        if (hitColor != null) {
            hitColor.updateOverlay(self.overlayTexture());
        }
        BlockOverlay blockOverlay = ModuleManager.getInstance().getModule(BlockOverlay.class);
        if (blockOverlay != null && blockOverlay.isEnabled()) {
            self.setRenderBlockOutline(false);
        } else {
            self.setRenderBlockOutline(true);
        }
    }

    @ModifyArg(
        method = "renderLevel",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"
        )
    )
    private Matrix4f egg$motionBlurProjection(Matrix4f matrix4f) {
        egg.client.render.MotionBlurRenderer.INSTANCE.setProjection(matrix4f);
        return matrix4f;
    }

    @WrapOperation(method = "renderItemInHand", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/FirstPersonHandsAndItemsRenderer;submitHandsWithItems(FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lnet/minecraft/client/renderer/state/level/FirstPersonHandsAndItemsRenderState;)V"))
    private void egg$captureHands(FirstPersonHandsAndItemsRenderer renderer, float tickProgress, PoseStack matrices,
                                  SubmitNodeCollector queue, net.minecraft.client.renderer.state.level.PlayerRenderState player,
                                  net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState hands,
                                  Operation<Void> original) {
        WorldTweaks tweaks = WorldTweaks.getInstance();
        float frost = tweaks != null ? tweaks.handFrost(tickProgress) : 0f;
        boolean capture = HandFrostRenderer.canApply(minecraft, frost);
        if (capture) HandFrostRenderer.beginHandCapture();
        try {
            original.call(renderer, tickProgress, matrices, queue, player, hands);
        } finally {
            if (capture) HandFrostRenderer.endHandCapture();
        }
    }

    @Inject(method = "renderItemInHand", at = @At("TAIL"))
    private void egg$renderHandFrost(net.minecraft.client.renderer.state.level.CameraRenderState camera,
                                    net.minecraft.client.renderer.state.level.PlayerRenderState player,
                                    com.mojang.renderpearl.api.textures.GpuTextureView depth, CallbackInfo ci) {
        WorldTweaks tweaks = WorldTweaks.getInstance();
        float progress = camera.cameraEntityPartialTicks;
        float frost = tweaks != null ? tweaks.handFrost(progress) : 0f;
        if (HandFrostRenderer.canApply(minecraft, frost)) {
            HandFrostRenderer.applyFrost(minecraft, mainCamera, featureRenderDispatcher, camera.hudFov,
                    frost, tweaks.handWarmth(progress), tweaks.clock());
        }
        egg.client.render.world.HandVaporRenderer.render(minecraft);
    }

    @Inject(
        method = "renderLevel",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;render(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;ZLnet/minecraft/client/renderer/state/level/CameraRenderState;Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;Lorg/joml/Vector4f;ZZ)V", shift = At.Shift.AFTER
        )
    )
    private void egg$motionBlurPass(CallbackInfo callbackInfo) {
        egg.client.render.MotionBlurRenderer.INSTANCE.render((GameRenderer)(Object)this);
    }

    @Inject(method = "renderLevel", at = @At("TAIL"))
    private void egg$naturalMotionBlurAfterRenderWorld(CallbackInfo ci) {
        egg.client.render.world.ScreenDropletsRenderer.render(minecraft);
        egg.client.render.NaturalMotionBlurRenderer.INSTANCE.clearFrameAllocator();
    }

    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V"))
    private void egg$drawExtractedOverlays(CallbackInfo ci) {
        if (minecraft.gui.screen() instanceof egg.client.ui.screen.EggTitleScreen title) {
            var window = minecraft.getWindow();
            int mouseX = (int) (minecraft.mouseHandler.xpos() * window.getGuiScaledWidth() / window.getScreenWidth());
            int mouseY = (int) (minecraft.mouseHandler.ypos() * window.getGuiScaledHeight() / window.getScreenHeight());
            title.renderMenu(mouseX, mouseY);
        } else if (minecraft.gui.screen() instanceof egg.client.ui.screen.PsMultiplayerScreen psMenu) {
            var window = minecraft.getWindow();
            int mouseX = (int) (minecraft.mouseHandler.xpos() * window.getGuiScaledWidth() / window.getScreenWidth());
            int mouseY = (int) (minecraft.mouseHandler.ypos() * window.getGuiScaledHeight() / window.getScreenHeight());
            psMenu.renderMenu(mouseX, mouseY);
        }
        GuiOverlays.renderBeforeGui();
    }

    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V", shift = At.Shift.AFTER))
    private void egg$renderJoining(CallbackInfo ci) {
        egg.client.ui.screen.PsJoinOverlay.render(minecraft);
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void onRenderTail(CallbackInfo ci) {
        FeaturePass.endModelMaskFrame();
        PearlPredict pearl = ModuleManager.getInstance().getModule(PearlPredict.class);
        if (pearl != null) pearl.endEchoFrame();
        FlameUniformStorage.clear();
        KillEffect killEffect = KillEffect.getInstance();
        if (killEffect != null) {
            killEffect.endRenderFrame();
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.gui.screen() instanceof egg.client.ui.ClickGuiScreen gui) {
            gui.renderLate();
        }
        GuiOverlays.renderPending();
        DrawBatcher.flushPending();
        DrawBatcher.setEnabledSilent(false);
        ScissorUtil.reset();
        if (egg.client.render.shader.GlStateSnapshot.isOpenGl()) com.mojang.renderpearl.backend.opengl.GlStateManager._disableScissorTest();
        com.mojang.blaze3d.systems.RenderSystem.disableScissorForRenderTypeDraws();


        egg.client.module.misc.Rollback rollback = ModuleManager.getInstance().getModule(egg.client.module.misc.Rollback.class);
        if (rollback != null) {
            rollback.captureFrame(mc);
            rollback.renderOverlay(mc);
        }
    }

}
