package egg.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import egg.client.cosmetic.CosmeticsManager;
import egg.client.cosmetic.CosmeticsRenderer;
import egg.client.module.ModuleManager;
import egg.client.module.cosmetic.CosmeticsModule;
import egg.client.module.misc.Globals;
import egg.client.module.misc.Fun;
import egg.client.render.BedrockRunState;
import egg.client.render.WalkAnimationHelper;
import egg.client.render.world.HandFrostRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AvatarRenderer.class)
public abstract class PlayerEntityRendererMixin extends LivingEntityRenderer<AbstractClientPlayer, AvatarRenderState, PlayerModel> {

    public PlayerEntityRendererMixin(EntityRendererProvider.Context ctx, PlayerModel model, float shadowRadius) {
        super(ctx, model, shadowRadius);
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void onInit(EntityRendererProvider.Context context, boolean slim, CallbackInfo ci) {
        this.addLayer(new CosmeticsRenderer((AvatarRenderer) (Object) this));
    }

    @WrapOperation(
            method = "renderHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;Lnet/minecraft/client/model/geom/ModelPart;Z)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModelPart(Lnet/minecraft/client/model/geom/ModelPart;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IILnet/minecraft/client/renderer/texture/UvMapping;)V"
            )
    )
    private void egg$recordArmForFrost(SubmitNodeCollector queue, ModelPart part, PoseStack matrices,
                                         RenderType layer, int light, int overlay, UvMapping sprite, Operation<Void> original) {
        original.call(queue, part, matrices, layer, light, overlay, sprite);
        if (HandFrostRenderer.isCapturingArms()) {
            HandFrostRenderer.recordArm(part, this.getModel(), matrices, layer, light, overlay, sprite);
        }
    }

    @Inject(
            method = "renderHand(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/resources/Identifier;Lnet/minecraft/client/model/geom/ModelPart;Z)V",
            at = @At("TAIL")
    )
    private void onRenderArmTail(PoseStack matrices, SubmitNodeCollector queue, int light, net.minecraft.resources.Identifier skin, net.minecraft.client.model.geom.ModelPart arm, boolean sleeve, CallbackInfo ci) {
        egg.client.cosmetic.watch.WatchRenderer.renderArmWatch((AvatarRenderer) (Object) this, matrices, queue, light, arm, sleeve);
    }

    @Inject(
            method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
            at = @At("RETURN")
    )
    private void onUpdateRenderState(Avatar entity, AvatarRenderState state, float tickDelta, CallbackInfo ci) {
        Fun fun = Fun.getInstance();
        ((BedrockRunState) state).egg$setBedrockRunning(fun != null && fun.isBedrockRun()
                && !state.isCrouching && !state.isVisuallySwimming && !state.isFallFlying && !state.isPassenger
                && egg$isRunning(entity, state));
        WalkAnimationHelper.updateRenderState(entity, state, tickDelta, egg$isRunning(entity, state));

        var nameTags = ModuleManager.getInstance().getModule(egg.client.module.render.NameTags.class);
        if (nameTags != null && nameTags.isEnabled()) {
            state.nameTag = null;
            state.scoreText = null;
        }

        if (entity instanceof net.minecraft.world.entity.player.Player wearer && Globals.wearsCape(wearer)) {
            state.showCape = false;
        }
        Globals globals = ModuleManager.getInstance().getModule(Globals.class);
        if (globals != null && globals.isEnabled() && globals.isInNametag() && ((entity instanceof Entity ent && Globals.isEggUser(ent)) || Globals.isEggUser(state))) {
            String cleanName = (entity != null) ? entity.getScoreboardName() : Globals.extractCleanName(state);
            if (state.nameTag != null) {
                state.nameTag = globals.formatPlayerName(state.nameTag, cleanName);
            } else if (state.scoreText != null) {
                state.scoreText = globals.formatPlayerName(state.scoreText, cleanName);
            }
        }

        CosmeticsModule mod = CosmeticsModule.getInstance();
        if (mod == null || !mod.isEnabled()) return;
        CosmeticsManager.SwordEntry sword = CosmeticsManager.getInstance().getSelectedSwordEntry();
        if (sword == null) return;

        Minecraft mc = Minecraft.getInstance();
        boolean isLocal = false;
        if (mc.player != null) {
            if (entity == mc.player || state.id == mc.player.getId() || state.id <= 0) {
                isLocal = true;
            }
            String myName = mc.player.getScoreboardName();
            if (myName != null && !myName.isEmpty()) {
                if (state.nameTag != null && state.nameTag.getString().contains(myName)) {
                    isLocal = true;
                }
                if (state.scoreText != null && state.scoreText.getString().contains(myName)) {
                    isLocal = true;
                }
            }
        }
        if (!isLocal) return;

        state.rightArmPose = HumanoidModel.ArmPose.ITEM;
        if (state.rightHandItemStack.isEmpty() || !CosmeticsManager.isSword(state.rightHandItemStack)) {
            state.rightHandItemStack = new ItemStack(Items.DIAMOND_SWORD);
        }
        CosmeticsManager.getInstance().applySwordRenderState(state.rightHandItemState, state.rightHandItemStack, entity instanceof LivingEntity le ? le : null, net.minecraft.world.item.ItemDisplayContext.THIRD_PERSON_RIGHT_HAND);
    }

    @Unique
    private static boolean egg$isRunning(Avatar entity, AvatarRenderState state) {
        if (entity.isSprinting()) return true;
        if (entity == Minecraft.getInstance().player) return false;
        double dx = entity.getX() - entity.xo;
        double dz = entity.getZ() - entity.zo;
        double speedSquared = dx * dx + dz * dz;
        return (speedSquared >= 0.245 * 0.245 && speedSquared < 1.0)
                || state.walkAnimationSpeed >= 0.96f;
    }
}
