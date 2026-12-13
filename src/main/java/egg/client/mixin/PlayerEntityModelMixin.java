package egg.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import egg.client.module.ModuleManager;
import egg.client.module.misc.Fun;
import egg.client.render.BedrockRunState;
import egg.client.render.WalkAnimationHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerModel.class)
public abstract class PlayerEntityModelMixin extends HumanoidModel<AvatarRenderState> {

    @Shadow @Final public ModelPart leftSleeve;
    @Shadow @Final public ModelPart rightSleeve;

    public PlayerEntityModelMixin(ModelPart root) {
        super(root);
    }

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("RETURN"))
    private void onSetAngles(AvatarRenderState state, CallbackInfo ci) {
        if (!egg.client.module.render.KillEffect.isRenderingShahed(state)
                && !egg.client.module.render.KillEffect.isRenderingCrystalImpale(state)
                && !egg.client.module.render.KillEffect.isRenderingLotus(state)
                && !egg.client.module.render.KillEffect.isRenderingFortnite(state)
                && !egg.client.render.world.TotemSoulRenderer.isRenderingSoul(state)) {
            Fun fun = ModuleManager.getInstance().getModule(Fun.class);
            if (fun != null && fun.isEnabled() && fun.isRaisedArms()) {
                Minecraft mc = Minecraft.getInstance();
                boolean isSelf = (mc.player != null && (state.id == mc.player.getId() || state.id <= 0));
                boolean isAlone = (mc.level != null && mc.level.players().size() <= 1);

                if (!isSelf || isAlone) {
                    float basePitch = -(float) Math.PI;

                    float stride = state.walkAnimationSpeed * BedrockRunState.strideScale(state);
                    float armBob = Mth.cos(state.walkAnimationPos * 0.6662f) * 0.35f * stride;
                    float armSway = Mth.sin(state.walkAnimationPos * 0.6662f) * 0.15f * stride;

                    float idlePitch = Mth.sin(state.ageInTicks * 0.067f) * 0.04f;
                    float idleRoll = Mth.cos(state.ageInTicks * 0.09f) * 0.03f;

                    this.rightArm.xRot = basePitch + armBob + idlePitch;
                    this.leftArm.xRot = basePitch - armBob + idlePitch;

                    this.rightArm.yRot = armSway * 0.5f;
                    this.leftArm.yRot = armSway * 0.5f;

                    this.rightArm.zRot = 0.12f + armSway * 0.2f + idleRoll;
                    this.leftArm.zRot = -0.12f + armSway * 0.2f - idleRoll;

                    if (state.swingAnimation > 0.0f) {
                        float swing = state.swingAnimation;
                        float swingFactor = Mth.sin(swing * (float) Math.PI);
                        if (state.mainArm == HumanoidArm.RIGHT) {
                            this.rightArm.xRot += swingFactor * 1.1f;
                        } else {
                            this.leftArm.xRot += swingFactor * 1.1f;
                        }
                    }

                    this.rightSleeve.resetPose();
                    this.leftSleeve.resetPose();
                    this.rightSleeve.xRot = 0.0f;
                    this.rightSleeve.yRot = 0.0f;
                    this.rightSleeve.zRot = 0.0f;
                    this.leftSleeve.xRot = 0.0f;
                    this.leftSleeve.yRot = 0.0f;
                    this.leftSleeve.zRot = 0.0f;
                }
            }
        }
        WalkAnimationHelper.syncPlayerOverlays((PlayerModel) (Object) this);
    }

    @Inject(method = "translateToHand(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;)V", at = @At("RETURN"))
    private void egg$applyBentArmToItem(AvatarRenderState state, HumanoidArm arm, PoseStack matrices, CallbackInfo ci) {
        WalkAnimationHelper.applyBentArmToItem(this.getArm(arm), matrices);
    }
}
