package egg.client.mixin;

import egg.client.render.BedrockRunState;
import egg.client.render.BendsRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(AvatarRenderState.class)
public class PlayerEntityRenderStateMixin implements BedrockRunState, BendsRenderState {
    @Unique
    private boolean egg$bedrockRunning;
    @Unique
    private float egg$sprintBlend;
    @Unique
    private float egg$airBlend;
    @Unique
    private float egg$verticalVel;
    @Unique
    private float egg$landImpact;
    @Unique
    private float egg$turnStepPhase;
    @Unique
    private float egg$turnStepActivity;
    @Unique
    private float egg$bodyYawDelta;
    @Unique
    private int egg$attackCombo;

    @Override
    public boolean egg$isBedrockRunning() {
        return egg$bedrockRunning;
    }

    @Override
    public void egg$setBedrockRunning(boolean running) {
        egg$bedrockRunning = running;
    }

    @Override
    public float egg$getSprintBlend() {
        return egg$sprintBlend;
    }

    @Override
    public void egg$setSprintBlend(float v) {
        egg$sprintBlend = v;
    }

    @Override
    public float egg$getAirBlend() {
        return egg$airBlend;
    }

    @Override
    public void egg$setAirBlend(float v) {
        egg$airBlend = v;
    }

    @Override
    public float egg$getVerticalVel() {
        return egg$verticalVel;
    }

    @Override
    public void egg$setVerticalVel(float v) {
        egg$verticalVel = v;
    }

    @Override
    public float egg$getLandImpact() {
        return egg$landImpact;
    }

    @Override
    public void egg$setLandImpact(float v) {
        egg$landImpact = v;
    }

    @Override
    public float egg$getTurnStepPhase() {
        return egg$turnStepPhase;
    }

    @Override
    public void egg$setTurnStepPhase(float v) {
        egg$turnStepPhase = v;
    }

    @Override
    public float egg$getTurnStepActivity() {
        return egg$turnStepActivity;
    }

    @Override
    public void egg$setTurnStepActivity(float v) {
        egg$turnStepActivity = v;
    }

    @Override
    public float egg$getBodyYawDelta() {
        return egg$bodyYawDelta;
    }

    @Override
    public void egg$setBodyYawDelta(float v) {
        egg$bodyYawDelta = v;
    }

    @Override
    public int egg$getAttackCombo() {
        return egg$attackCombo;
    }

    @Override
    public void egg$setAttackCombo(int combo) {
        egg$attackCombo = combo;
    }
}
