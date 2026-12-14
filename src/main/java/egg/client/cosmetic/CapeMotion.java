package egg.client.cosmetic;

/** Damped angular springs along the cloth. Input positions are interpolated world coordinates. */
final class CapeMotion {
    static final int ROWS = 16;
    final float[] bend = new float[ROWS], side = new float[ROWS];
    private final float[] bendSpeed = new float[ROWS], sideSpeed = new float[ROWS];
    private double x, y, z;
    private float lastAge = -1, run, climb, crosswind, phase, braking;

    void advance(float age, double px, double py, double pz, float yaw, boolean crouch, boolean water) {
        float dt = (age-lastAge)*.05f;
        double dx = px-x, dy = py-y, dz = pz-z;
        float rest = crouch ? .39f : .115f;
        if (lastAge < 0 || dt < 0 || dt > .3f || dx*dx + dy*dy + dz*dz > 9) {
            java.util.Arrays.fill(bend, rest);
            java.util.Arrays.fill(bendSpeed, 0);
            java.util.Arrays.fill(side, 0);
            java.util.Arrays.fill(sideSpeed, 0);
            run = climb = crosswind = braking = 0;
            dt = 0;
        } else if (dt == 0) {
            return; // Several drawing passes can share a single game time.
        }
        lastAge = age;
        x = px;
        y = py;
        z = pz;
        if (dt == 0) return;

        double rot = Math.toRadians(yaw);
        double sin = Math.sin(rot), cos = Math.cos(rot);
        float forward = (float)((dz*cos - dx*sin)/dt);
        float lateral = (float)((dx*cos + dz*sin)/dt);
        float speed = Math.clamp((float)Math.hypot(dx,dz)/(5.6f*dt), 0f, 1.3f);
        float wind = speed * (1f - .62f*Math.clamp(-forward/3.5f, 0f, 1f));
        float vertical = Math.clamp((float)(dy/dt)/7.6f, -1.15f, 1f);
        float sideways = Math.clamp(lateral*.075f, -.44f, .44f);
        int steps = (int)Math.ceil(dt * 144);
        float h = dt / steps;
        for (int step = 0; step < steps; step++) {
            run += (wind-run) * (1-(float)Math.exp(-12*h));
            float oldClimb = climb;
            climb += (vertical-climb) * (1-(float)Math.exp(-18*h));
            crosswind += (sideways-crosswind) * (1-(float)Math.exp(-11*h));
            // A landing carries the hem down, then the springs settle it.
            braking *= (float)Math.exp(-13*h);
            if (oldClimb < -.04f) braking += Math.max(0, climb-oldClimb)*.42f;
            phase = (phase + h*(3.1f + 9.8f*run)) % (float)(Math.PI*2);
            float air = water ? .32f : 1;
            float lift = air*(run*.77f + Math.max(0,-climb)*.76f - Math.max(0,climb)*.23f - braking);
            for (int i=0; i<ROWS; i++) {
                float t = (i+1f)/ROWS;
                float ripple = (.012f + .115f*run + .043f*Math.abs(climb))*t*air;
                float goal = rest + lift*(.80f + .25f*t) + ripple*(float)Math.sin(phase - 5.3f*t);
                float drift = air*crosswind*(.45f + .65f*t) + ripple*.36f*(float)Math.cos(phase-4*t);
                float spring = 32 - 17*t;
                integrate(bend, bendSpeed, i, Math.clamp(goal,.045f,1.49f), spring, h, water);
                integrate(side, sideSpeed, i, drift, spring*.88f, h, water);
                if (bend[i] < .035f || bend[i] > 1.56f) {
                    bend[i] = Math.clamp(bend[i], .035f, 1.56f);
                    bendSpeed[i] = 0;
                }
            }
        }
    }

    private static void integrate(float[] axis, float[] rate, int i, float target, float spring, float dt, boolean water) {
        float parent = i == 0 ? target : axis[i-1];
        float child = i == ROWS-1 ? axis[i] : axis[i+1];
        float force = target-axis[i] + 1.15f*(parent-axis[i]) + .36f*(child-axis[i]);
        rate[i] += (spring*spring*force - (water ? 2.45f : 1.55f)*spring*rate[i])*dt;
        axis[i] += rate[i]*dt;
    }

    float fold(float u, float t) {
        float wave = phase - 6*t + 2.8f*u;
        float amplitude = .004f + t*(.007f + .011f*run);
        return (float)Math.cos(u*17 + t*Math.sin(wave)*.8f)*amplitude
                + t*t*u*(float)Math.sin(wave)*(.008f + .05f*run + .03f*Math.abs(climb));
    }
}
