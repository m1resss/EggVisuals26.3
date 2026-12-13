package egg.client.render.world;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.Pipelines;
import egg.client.util.ColorUtil;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class FireflyHitParticles implements AutoCloseable {
    private static final Identifier BLOOM = Identifier.fromNamespaceAndPath("egg", "textures/target/bloom.png");
    private static final int LIMIT = 240;

    private final List<Firefly> particles = new ArrayList<>();
    private final Vector3f right = new Vector3f();
    private final Vector3f up = new Vector3f();
    private ClientLevel world;
    private ByteBufferBuilder allocator;

    public enum Motion {
        DRIFT(0.17, 0.55, 1.5),
        BURST(0.70, 0.0, 3.2),
        FALL(0.37, -8.0, 1.2);

        final double speed;
        final double gravity;
        final double drag;

        Motion(double speed, double gravity, double drag) {
            this.speed = speed;
            this.gravity = gravity;
            this.drag = drag;
        }
    }

    public void spawn(ClientLevel currentWorld, Vec3 origin, Motion motion, int count, float speed,
                      float size, float lifetime, int color, Random random) {
        useWorld(currentWorld);
        if (world == null) return;
        for (int i = 0; i < count; i++) {
            double angle = random.nextDouble() * Math.TAU;
            double horizontal = motion.speed * speed * (0.45 + random.nextDouble() * 0.65);
            double vertical = motion.speed * speed * random.nextDouble(-0.15, 0.85);
            Vec3 offset = new Vec3(random.nextDouble(-0.12, 0.12), random.nextDouble(-0.16, 0.16), random.nextDouble(-0.12, 0.12));
            particles.add(new Firefly(origin.add(offset), new Vec3(Math.cos(angle) * horizontal, vertical, Math.sin(angle) * horizontal),
                    motion, size * random.nextFloat(0.56f, 0.93f), lifetime * random.nextFloat(0.78f, 1.2f), color, angle));
        }
        if (particles.size() > LIMIT) particles.subList(0, particles.size() - LIMIT).clear();
    }

    public void render(ClientLevel currentWorld, Camera camera, Vec3 cameraPos, float dt) {
        useWorld(currentWorld);
        if (particles.isEmpty() || !camera.isInitialized()) return;
        right.set(1, 0, 0).rotate(camera.rotation());
        up.set(0, 1, 0).rotate(camera.rotation());
        if (allocator == null) allocator = new ByteBufferBuilder(4096);
        try {
            BufferBuilder mesh = new BufferBuilder(allocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            for (Iterator<Firefly> iterator = particles.iterator(); iterator.hasNext();) {
                Firefly particle = iterator.next();
                particle.age += dt;
                if (particle.age >= particle.life) {
                    iterator.remove();
                    continue;
                }
                move(particle, dt, camera.entity());
                float fade = Math.clamp((particle.life - particle.age) / (particle.life * 0.44f), 0f, 1f);
                float flicker = 0.88f + 0.12f * (float) Math.sin(particle.phase + particle.age * 11f);
                float alpha = fade * flicker;
                Vec3 center = particle.position.subtract(cameraPos);
                int core = ColorUtil.lerp(particle.color, 0xFFFFFFFF, 0.70f);
                quad(mesh, center, particle.size * 3.4f, ColorUtil.withAlpha(particle.color, Math.round(100f * alpha)));
                quad(mesh, center, particle.size, ColorUtil.withAlpha(core, Math.round(250f * alpha)));
            }
            var built = mesh.build();
            if (built != null) MeshDrawUtil.drawLabeledTextured(Pipelines.AURA_BLOOM_DEPTH, built, "egg hit fireflies", BLOOM);
        } finally {
            allocator.discard();
        }
    }

    private void move(Firefly particle, float dt, Entity viewer) {
        Motion motion = particle.motion;
        Vec3 acceleration = new Vec3(0, motion.gravity, 0);
        if (motion == Motion.DRIFT) {
            double phase = particle.phase + particle.age * 4.5;
            acceleration = acceleration.add(Math.cos(phase) * 0.70, Math.sin(phase * 0.9) * 0.25, Math.sin(phase) * 0.70);
        }
        particle.velocity = particle.velocity.add(acceleration.scale(dt)).scale(Math.exp(-motion.drag * dt));
        Vec3 next = particle.position.add(particle.velocity.scale(dt));
        if (motion == Motion.FALL && viewer != null) {
            var hit = world.clip(new ClipContext(particle.position, next, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, viewer));
            if (hit.getType() == HitResult.Type.BLOCK) {
                var side = hit.getDirection();
                Vec3 normal = new Vec3(side.getStepX(), side.getStepY(), side.getStepZ());
                double approach = Math.min(0.0, particle.velocity.dot(normal));
                particle.velocity = particle.velocity.subtract(normal.scale(1.65 * approach)).scale(0.60);
                next = hit.getLocation().add(normal.scale(0.012));
            }
        }
        particle.position = next;
    }

    private void quad(BufferBuilder mesh, Vec3 center, float size, int color) {
        float half = size * 0.5f;
        vertex(mesh, center, -half, -half, 0f, 1f, color);
        vertex(mesh, center, -half, half, 0f, 0f, color);
        vertex(mesh, center, half, half, 1f, 0f, color);
        vertex(mesh, center, half, -half, 1f, 1f, color);
    }

    private void vertex(BufferBuilder mesh, Vec3 center, float x, float y, float u, float v, int color) {
        mesh.addVertex((float) center.x + right.x * x + up.x * y, (float) center.y + right.y * x + up.y * y,
                (float) center.z + right.z * x + up.z * y).setUv(u, v).setColor(color);
    }

    private void useWorld(ClientLevel currentWorld) {
        if (world != currentWorld) {
            particles.clear();
            world = currentWorld;
        }
    }

    @Override
    public void close() {
        particles.clear();
        world = null;
        if (allocator != null) {
            allocator.close();
            allocator = null;
        }
    }

    private static final class Firefly {
        Vec3 position;
        Vec3 velocity;
        float age;
        final Motion motion;
        final float size;
        final float life;
        final int color;
        final double phase;

        Firefly(Vec3 position, Vec3 velocity, Motion motion, float size, float life, int color, double phase) {
            this.position = position;
            this.velocity = velocity;
            this.motion = motion;
            this.size = size;
            this.life = life;
            this.color = color;
            this.phase = phase;
        }
    }
}
