package egg.client.render;

public interface BendablePart {
    void egg$setBend(float angle, float jointY, float centerZ);

    float egg$getBendAngle();

    float egg$getJointY();

    float egg$getJointCenterZ();
}
