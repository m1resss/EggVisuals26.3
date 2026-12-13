package egg.client.render.world;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.Pipelines;
import egg.client.util.ColorUtil;
import egg.client.util.EntityUtil;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

public final class SwiftsTargetRenderer {
    private static final int TRAIL_STEPS = 44;
    private static final float TRAIL_ARC = 1.94f;
    private final Vector3f right = new Vector3f();
    private final Vector3f up = new Vector3f();
    private final Vector3f center = new Vector3f();
    private final Vector3f head = new Vector3f();
    private final Vector3f forward = new Vector3f();
    private final Vector3f wing = new Vector3f();
    private final Vector3f dorsal = new Vector3f();
    private final Vector3f point = new Vector3f();
    private final Vector3f previous = new Vector3f();
    private final Vector3f normal = new Vector3f();
    private final Vector3f previousNormal = new Vector3f();
    private ByteBufferBuilder allocator;
    private LivingEntity current;
    private long acquired;
    private long lastSeen;
    private long lastFrame;
    private float phase;
    private float radius;
    private float lift;
    private float impact, flight, span;
    private final Vector3f radial = new Vector3f();

    public void clear() {
        current = null;
    }

    private static float smooth(float value) {
        float t = Math.clamp(value, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    public void render(LivingEntity target, Camera camera, float delta, float radiusScale, float speed,
                       int first, int second, boolean hurtColor) {
        long now = System.nanoTime();
        if (target != null && target != current) {
            current = target;
            acquired = lastFrame = now;
            impact = 0;
            flight = speed;
            span = radiusScale;
            // Start the pair on either side of the silhouette.
            right.set(1, 0, 0).rotate(camera.rotation());
            phase = (float) Math.atan2(right.z, right.x);
        }
        if (target != null) lastSeen = now;
        if (current == null) return;
        if (current.isRemoved() || !current.isAlive() || current.level() != Minecraft.getInstance().level
                || EntityUtil.isNakedInvisible(current) || now - lastSeen > 190_000_000L) {
            clear();
            return;
        }

        float age = (now - acquired) * 1.0e-9f;
        float enter = smooth(age / 0.21f);
        float release = 1f - smooth((now - lastSeen) / 190_000_000f);
        float pulse = Mth.sin(Mth.PI * smooth((current.hurtTime - delta) / 10f));
        float dt = Math.min(0.08f, (now - lastFrame) * 1.0e-9f);
        lastFrame = now;
        float ease = 1f - (float)Math.exp(-dt * 10);
        impact += ease * (pulse - impact);
        float hit = impact;
        flight += ease * (speed - flight);
        span += ease * (radiusScale - span);
        phase = (phase + dt * flight * (.88f + .24f * hit)) % Mth.TWO_PI;

        Vec3 feet = current.getPosition(delta).subtract(camera.position());
        float height = current.getBbHeight();
        float torso = height * (0.61f + 0.025f * hit);
        float distance = (float) feet.add(0, torso, 0).length();
        float alpha = enter * release * smooth((distance - 0.65f) / 1.1f);
        if (alpha < 0.005f) return;
        float scale = Math.clamp(height / 1.8f, 0.55f, 1.35f);
        float size = scale * (1f + 0.32f * smooth((distance - 4f) / 10f));
        radius = (current.getBbWidth() * 0.6f + 0.32f * span) * (1.22f - 0.22f * enter - 0.12f * hit);
        lift = height * 0.106f;
        center.set((float) feet.x, (float) feet.y + torso, (float) feet.z);
        right.set(1, 0, 0).rotate(camera.rotation());
        up.set(0, 1, 0).rotate(camera.rotation());

        if (allocator == null) allocator = new ByteBufferBuilder(24576);
        try {
            BufferBuilder mesh = new BufferBuilder(allocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            int flash = hurtColor ? 0xFFFF485C : 0xFFFFFFFF;
            int a = ColorUtil.lerp(first, flash, hit * 0.78f);
            int b = ColorUtil.lerp(second, flash, hit * 0.78f);
            bird(mesh, phase, age, size, alpha, a, b);
            bird(mesh, phase + Mth.PI, age + 0.16f, size, alpha, b, a);
            var data = mesh.build();
            if (data != null) MeshDrawUtil.drawLabeled(Pipelines.TARGET_SWIFTS, data, "egg swift pair");
        } finally {
            allocator.discard();
        }
    }

    private void orbit(Vector3f out, float angle) {
        out.set(center).add(radius * Mth.cos(angle), lift * Mth.sin(angle), radius * Mth.sin(angle));
    }

    private void bird(BufferBuilder mesh, float angle, float age, float size, float alpha, int color, int tail) {
        orbit(head, angle);
        float beat = age * 9.4f + .58f * Mth.sin(age * 2.4f);
        float fork = .084f + .011f * Mth.sin(beat - .9f);
        // Twin wakes unwind from the tail and taper into a single thread.
        for(int side=-1;side<=1;side+=2){
            int lastColor = 0;
            for(int i=0;i<=TRAIL_STEPS;i++){
                float t=i/(float)TRAIL_STEPS;
                float theta=angle-TRAIL_ARC*t;
                orbit(point,theta);
                forward.set(-radius*Mth.sin(theta),lift*Mth.cos(theta),radius*Mth.cos(theta)).normalize();
                float roll=.48f+.25f*Mth.sin(theta)+t*3.5f;
                radial.set(Mth.cos(theta),0,Mth.sin(theta)).rotateAxis(roll,forward.x,forward.y,forward.z);
                dorsal.set(forward).cross(radial);
                point.fma(-.248f*size,forward).fma(side*fork*size*(1-t)*(1-t),radial)
                        .fma(.038f*size*(1-t),dorsal);
                normal.set(forward).cross(point);
                float visibility=smooth(normal.length() / Math.max(.001f,point.length()) * 5);
                if(normal.lengthSquared()<1e-8f) normal.set(up);
                if(i>0 && normal.dot(previousNormal)<0) normal.negate();
                normal.normalize(size*(.048f-.034f*t));
                float opacity=alpha*aimFade(point)*(1-t)*(1-t)*visibility;
                int tint=ColorUtil.withAlphaFloat(ColorUtil.lerp(color,tail,.5f+.46f*side*Mth.cos(t*4)),opacity*.85f);
                if(i>0){
                    edge(mesh,previous,previousNormal,-1,lastColor);
                    edge(mesh,previous,previousNormal,1,lastColor);
                    edge(mesh,point,normal,1,tint);
                    edge(mesh,point,normal,-1,tint);
                }
                if(i==10+side*5 || i==24+side*4)
                    glint(mesh,point,size*(.061f+.026f*Mth.sin(age*4+i)),tint);
                previous.set(point);
                previousNormal.set(normal);
                lastColor=tint;
            }
        }

        alpha *= aimFade(head);
        glint(mesh, head, size * 0.21f, ColorUtil.withAlphaFloat(color, alpha * 0.76f));

        // Follow the slope of the orbit and roll both wings around the direction of flight.
        forward.set(-radius * Mth.sin(angle), lift * Mth.cos(angle), radius * Mth.cos(angle)).normalize();
        wing.set(Mth.cos(angle), 0, Mth.sin(angle)).rotateAxis( .48f + .25f * Mth.sin(angle),
                forward.x, forward.y, forward.z);
        dorsal.set(forward).cross(wing).normalize(size);
        forward.mul(size);
        wing.mul(size);

        int white = ColorUtil.withAlphaFloat(0xFFFFFFFF, alpha);
        int light = ColorUtil.withAlphaFloat(ColorUtil.lerp(color, 0xFFFFFFFF, 0.50f), alpha);
        int shade = ColorUtil.withAlphaFloat(ColorUtil.lerp(tail, 0xFF10122F, 0.53f), alpha);
        int tip = ColorUtil.withAlphaFloat(color, alpha);
        int dark = ColorUtil.withAlphaFloat(0xFF121532, alpha);
        float glide = .18f + .82f * smooth(.5f+.5f*Mth.sin(age*2.15f));
        float elbow = .043f + .065f * glide * Mth.sin(beat);
        float wrist = elbow + .084f * glide * Mth.sin(beat-.74f);

        for (int side = -1; side <= 1; side += 2) {
            // The outer flight feathers flex later than the shoulder.
            for (int i = 0; i < 7; i++) {
                float t = i / 6f;
                float root = 0.03f + t * 0.10f;
                float span = 0.087f + t * 0.246f;
                float sweep = -.107f - .125f * t * t;
                float bend = wrist * (0.36f + 0.64f * t) + 0.034f * glide * Mth.sin(beat - t * 1.6f);
                float rootY = elbow * (0.24f + 0.76f * t);
                float width = .031f - .018f*t;
                int edge = ColorUtil.lerp(shade, tip, 0.18f + t * 0.78f);
                feather(mesh, 0.018f, side * (root - 0.015f), rootY, -1, 0, shade);
                feather(mesh, 0.034f, side * (root + 0.018f), rootY, 1, 0, light);
                feather(mesh, sweep + 0.028f, side * span, bend, 1, 1, edge);
                feather(mesh, sweep, side * (span - width), bend, -1, 1, edge);
            }
            // Pale leading edge and contrasting folded underside.
            vertex(mesh, 0.085f, side * 0.018f, 0.018f, white);
            vertex(mesh, 0.064f, side * 0.132f, elbow + 0.018f, light);
            vertex(mesh, -.204f, side * .333f, wrist, tip);
            vertex(mesh, 0.01f, side * 0.105f, elbow, shade);
            vertex(mesh, 0.085f, side * 0.018f, 0.018f, white);
            vertex(mesh, 0.01f, side * 0.105f, elbow, shade);
            vertex(mesh, -0.06f, side * 0.075f, elbow * 0.36f, tip);
            vertex(mesh, -0.083f, 0, 0, shade);

            feather(mesh, -0.055f, 0, 0, -1, 0, shade);
            feather(mesh, -0.065f, side * 0.032f, 0.01f, 1, 0, tip);
            feather(mesh, -0.248f, side * fork, 0.038f, 1, 1, light);
            feather(mesh, -0.137f, side * 0.009f, 0.016f, -1, 1, shade);

            // Faceted breast, crown, dark eye stripe and beak.
            vertex(mesh, -0.143f, 0, 0.012f, shade);
            vertex(mesh, 0.039f, side * 0.049f, 0, tip);
            vertex(mesh, 0.115f, side * 0.031f, 0.021f, light);
            vertex(mesh, 0.052f, 0, 0.057f, white);
            vertex(mesh, -0.143f, 0, 0.012f, shade);
            vertex(mesh, 0.039f, side * 0.049f, 0, tip);
            vertex(mesh, 0.115f, side * 0.031f, 0.021f, white);
            vertex(mesh, 0.025f, 0, -0.043f, light);
            vertex(mesh, 0.052f, 0, 0.057f, white);
            vertex(mesh, 0.115f, side * 0.031f, 0.021f, light);
            vertex(mesh, 0.174f, 0, 0.009f, white);
            vertex(mesh, 0.121f, 0, 0.042f, tip);
            vertex(mesh, 0.025f, 0, -0.043f, light);
            vertex(mesh, 0.115f, side * 0.031f, 0.021f, white);
            vertex(mesh, 0.174f, 0, 0.009f, white);
            vertex(mesh, 0.117f, 0, -0.008f, shade);
            vertex(mesh, 0.043f, side * 0.049f, 0.013f, shade);
            vertex(mesh, 0.101f, side * 0.037f, 0.033f, dark);
            vertex(mesh, 0.122f, side * 0.032f, 0.021f, dark);
            vertex(mesh, 0.095f, side * 0.042f, 0.012f, dark);
        }
    }

    private float aimFade(Vector3f pos) {
        float x = pos.dot(right);
        float y = pos.dot(up);
        float offAxis = (float) Math.sqrt((x * x + y * y) / Math.clamp(pos.lengthSquared(), 0.001f, 20f));
        return 0.19f + 0.81f * smooth((offAxis - 0.017f) / 0.057f);
    }

    private void vertex(BufferBuilder mesh, float along, float across, float y, int color) {
        point.set(head).fma(along, forward).fma(across, wing).fma(y, dorsal);
        mesh.addVertex(point.x, point.y, point.z).setUv(4f, 0f).setColor(color);
    }

    private void feather(BufferBuilder mesh, float along, float across, float y, float u, float v, int color) {
        point.set(head).fma(along, forward).fma(across, wing).fma(y, dorsal);
        mesh.addVertex(point.x, point.y, point.z).setUv(12f + u, v).setColor(color);
    }

    private static void edge(BufferBuilder mesh, Vector3f pos, Vector3f offset, int side, int color) {
        mesh.addVertex(pos.x + side * offset.x, pos.y + side * offset.y, pos.z + side * offset.z)
                .setUv(0f, side).setColor(color);
    }

    private void glint(BufferBuilder mesh, Vector3f pos, float size, int color) {
        corner(mesh, pos, size, -1, -1, color);
        corner(mesh, pos, size, 1, -1, color);
        corner(mesh, pos, size, 1, 1, color);
        corner(mesh, pos, size, -1, 1, color);
    }

    private void corner(BufferBuilder mesh, Vector3f pos, float size, int x, int y, int color) {
        mesh.addVertex(pos.x + size * (right.x * x + up.x * y),
                pos.y + size * (right.y * x + up.y * y),
                pos.z + size * (right.z * x + up.z * y)).setUv(8f + x, y).setColor(color);
    }
}
