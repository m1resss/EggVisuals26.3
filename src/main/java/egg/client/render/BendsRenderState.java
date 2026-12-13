package egg.client.render;

public interface BendsRenderState {
    float egg$getSprintBlend();

    void egg$setSprintBlend(float v);

    float egg$getAirBlend();

    void egg$setAirBlend(float v);

    float egg$getVerticalVel();

    void egg$setVerticalVel(float v);

    float egg$getLandImpact();

    void egg$setLandImpact(float v);

    float egg$getTurnStepPhase();

    void egg$setTurnStepPhase(float v);

    float egg$getTurnStepActivity();

    void egg$setTurnStepActivity(float v);

    float egg$getBodyYawDelta();

    void egg$setBodyYawDelta(float v);

    int egg$getAttackCombo();

    void egg$setAttackCombo(int combo);
}
