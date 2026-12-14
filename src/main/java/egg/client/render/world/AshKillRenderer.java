package egg.client.render.world;

import com.mojang.renderpearl.api.buffers.GpuBuffer;

import net.minecraft.client.renderer.DynamicGpuDataStorageMapped;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.Pipelines;
import org.joml.Vector3f;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DynamicGpuDataStorage;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class AshKillRenderer {
    private static final float BURN_TIME = 0.74f;
    private static final float MODEL_END = 1.79f;
    private static final float PILE_READY = 2.26f;
    private static final float HOLD_TIME = 0.72f;
    private static final float FADE_TIME = 0.64f;
    private static final float END_TIME = PILE_READY + HOLD_TIME + FADE_TIME;
    private static final int MAX_EFFECTS = 8;

    private final KillModelPass modelPass;
    private final List<Burn> effects = new ArrayList<>();
    private final Random random = new Random();
    private final Vector3f cameraRight = new Vector3f();
    private final Vector3f cameraUp = new Vector3f();
    private ByteBufferBuilder allocator;
    private DynamicGpuDataStorage<FireUniform> fireUniforms;
    private ClientLevel world;

    public AshKillRenderer(KillModelPass modelPass) {
        this.modelPass = modelPass;
    }

    public boolean spawn(Minecraft client, Vec3 origin, double height, double width, EntityRenderState model, boolean sound, int fireColor) {
        if (client.level == null || client.player == null) return false;
        if (world != client.level) {
            clear();
            world = client.level;
        }

        float h = (float) Math.clamp(height, 0.75, 3);
        float w = (float) Math.clamp(width, 0.40, 1.65);
        Vec3 floor = findFloor(client, origin.x, origin.y + 0.25, origin.z);
        Vec3 pile = floor == null ? null : floor.add(0, 0.013, 0);
        float pileRadius = pile == null ? 0 : supportedRadius(client, floor, w * 1.4f);
        List<Coal> coals = new ArrayList<>(174);
        for (int i = 0; i < 174; i++) coals.add(makeCoal(client, origin, h, w, i >= 36));

        Plume[] plumes = new Plume[16];
        for (int i = 0; i < plumes.length; i++) {
            float y = (i + random.nextFloat()) / plumes.length;
            double angle = i * 2.399963;
            Vec3 from = origin.add(Math.cos(angle)*w*0.27, h*y, Math.sin(angle)*w*0.27);
            plumes[i] = new Plume(from, releaseTime(from, origin, h), 0.81f+random.nextFloat()*0.49f,
                    0.26f+random.nextFloat()*0.28f, random.nextInt(256));
        }

        if (effects.size() >= MAX_EFFECTS) effects.removeFirst();
        effects.add(new Burn(origin, pile, h, pileRadius, model, plumes, coals, fireColor, System.nanoTime()));
        if (sound) {
            world.playLocalSound(origin.x, origin.y, origin.z, SoundEvents.FIRECHARGE_USE,
                    SoundSource.PLAYERS, 0.45f, 1.08f, false);
        }
        return true;
    }

    // Same diagonal as the erosion mask in ash_model.fsh.
    private static float releaseTime(Vec3 from, Vec3 origin, float height) {
        Vec3 q = from.subtract(origin).scale(1.0 / height);
        float order = (float)(0.16 + 0.68*(1-q.y) - 0.36*q.x + 0.18*q.z);
        return BURN_TIME + Mth.clamp(order, 0.02f, 0.98f)*(MODEL_END-BURN_TIME);
    }

    private Coal makeCoal(Minecraft client, Vec3 origin, float h, float w, boolean fine) {
        float heightFraction = random.nextFloat();
        double angle = random.nextDouble() * Math.TAU;
        double reach = w * (0.17 + random.nextDouble() * (fine ? 1.78 : 1.12));
        double dx = Math.cos(angle);
        double dz = Math.sin(angle);
        double x = origin.x + dx * reach;
        double z = origin.z + dz * reach;
        double spread = w * (0.09 + random.nextDouble()*0.38);
        Vec3 from = origin.add(dx*spread, h*heightFraction, dz*spread);
        float birth = releaseTime(from,origin,h) + (random.nextFloat()-0.5f)*0.13f;
        if (fine) {
            boolean spark = random.nextFloat() < 0.31f;
            float life = 0.88f + random.nextFloat()*0.91f;
            float size = spark ? 0.009f+random.nextFloat()*0.010f : 0.015f+random.nextFloat()*0.035f;
            Vec3 to = from.add(life*1.17+dx*reach*0.55, life*(spark ? 1.13 : 0.59), -life*0.58+dz*reach*0.53);
            return new Coal(from,to,false,birth,birth+life,size,angle,0.10f+random.nextFloat()*0.22f,
                    42+random.nextInt(132),random.nextFloat()*6.28f,spark,true);
        }
        Vec3 floor = findFloor(client, x, origin.y + 0.52, z);
        double groundY = floor == null ? origin.y - 2.1 : floor.y + 0.014;
        Vec3 landing = new Vec3(x, groundY, z);
        float landAt = 1.99f + random.nextFloat() * (PILE_READY - 1.99f);
        float size = .016f+random.nextFloat()*.041f;
        int tone = random.nextInt(30);
        return new Coal(from, landing, floor != null, birth, landAt, size, angle, 0.12f + random.nextFloat() * 0.36f,
                tone, random.nextFloat() * 6.28f, random.nextFloat() < .61f,false);
    }

    private static Vec3 findFloor(Minecraft client, double x, double y, double z) {
        Vec3 start = new Vec3(x, y, z);
        var hit = client.level.clip(new ClipContext(start, start.add(0, -24, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, client.player));
        return hit.getType() == HitResult.Type.BLOCK ? hit.getLocation() : null;
    }

    private static float supportedRadius(Minecraft client, Vec3 floor, float radius) {
        for (; radius >= 0.16f; radius *= 0.65f) {
            boolean supported = true;
            for (int i = 0; i < 8; i++) {
                double angle = i * Math.PI / 4;
                Vec3 sample = findFloor(client, floor.x + radius * Math.cos(angle),
                        floor.y + 0.24, floor.z + radius * Math.sin(angle));
                if (sample == null || Math.abs(sample.y - floor.y) > 0.04) {
                    supported = false;
                    break;
                }
            }
            if (supported) return radius;
        }
        return 0;
    }

    public void endFrame() {
        if (fireUniforms != null) {
            fireUniforms.endFrame();
        }
    }

    public void render(Minecraft client, PoseStack matrices, Camera camera, Vec3 camPos, boolean sound) {
        if (world != client.level) {
            clear();
            return;
        }
        long now = System.nanoTime();
        effects.removeIf(effect -> effect.age(now) >= END_TIME);
        if (effects.isEmpty()) return;

        for (Burn effect : effects) {
            float age = effect.age(now);
            if (age < MODEL_END) {
                float front = Mth.lerp(smooth(age / BURN_TIME), -0.15f, 1.08f);
                float erosion = Mth.clamp((age - BURN_TIME) / (MODEL_END - BURN_TIME), 0f, 1f);
                modelPass.render(client, effect.model, effect.origin, effect.height, matrices, camera, camPos,
                        Pipelines.ASH_MODEL, front, erosion, age, smooth(age / 0.06f), effect.fireColor);
            }
            if (age >= BURN_TIME && !effect.cracked) {
                effect.cracked = true;
                if (sound) world.playLocalSound(effect.origin.x, effect.origin.y + effect.height * 0.45, effect.origin.z,
                        SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.38f, 1.33f, false);
            }
        }

        cameraRight.set(1, 0, 0).rotate(camera.rotation());
        cameraUp.set(0, 1, 0).rotate(camera.rotation());
        if (allocator == null) allocator = new ByteBufferBuilder(65536);
        if (fireUniforms == null) fireUniforms = new DynamicGpuDataStorageMapped<>("EggAshFire", 16, GpuBuffer.USAGE_UNIFORM, 16);
        for (Burn effect : effects) {
            try {
                BufferBuilder mesh = new BufferBuilder(allocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
                float age = effect.age(now);
                float fade = 1 - smooth((age - PILE_READY - HOLD_TIME) / FADE_TIME);
                drawSmoke(mesh, effect, age, camPos);
                drawCoal(mesh, effect, age, fade, camPos);
                var built = mesh.build();
                if (built != null) {
                    float fr = ((effect.fireColor >> 16) & 0xFF) / 255.0f;
                    float fg = ((effect.fireColor >> 8) & 0xFF) / 255.0f;
                    float fb = (effect.fireColor & 0xFF) / 255.0f;
                    GpuBufferSlice fireSlice = fireUniforms.writeData(new FireUniform(fr, fg, fb));
                    MeshDrawUtil.drawWithUniform(Pipelines.ASH_EFFECT, built, "Egg ash effect", "AshFireUniforms", fireSlice);
                }
            } finally {
                allocator.discard();
            }
        }
    }

    private void drawCoal(BufferBuilder mesh, Burn effect, float age, float fade, Vec3 camera) {
        float deposit = smooth((age - 1.98f) / (PILE_READY - 1.98f));
        if (effect.pile != null && effect.pileRadius > 0 && deposit > 0) {
            float radius = effect.pileRadius;
            Vec3 p = effect.pile.subtract(camera);
            quad(mesh, p.add(-radius, 0, -radius), p.add(radius, 0, -radius),
                    p.add(radius, 0, radius), p.add(-radius, 0, radius),
                    6, color(Math.round(255*(1-smooth((age-PILE_READY)/1.04f))), 0, 0, 0.88f * deposit * fade));
        }

        int fr = (effect.fireColor >> 16) & 0xFF;
        int fg = (effect.fireColor >> 8) & 0xFF;
        int fb = effect.fireColor & 0xFF;
        for (Coal coal : effect.coals) {
            if (age <= coal.birth) continue;
            float travel = Math.clamp((age - coal.birth) / (coal.landAt - coal.birth), 0, 1);
            boolean landed = travel >= 1;
            if (landed && !coal.ground) continue;
            if (coal.airborne) {
                float opacity = smooth(travel/0.07f)*(1-smooth((travel-0.52f)/0.48f))*fade;
                double spin = coal.angle + travel*(5.2+coal.phase);
                double curl = coal.lift*Math.sin(Math.PI*travel);
                Vec3 flake = coal.from.lerp(coal.landing,travel).add(
                        curl*Math.cos(spin),curl*0.62*Math.sin(spin*1.6),curl*Math.sin(spin)).subtract(camera);
                float size = coal.size*(1-0.46f*travel);
                float tilt = (float)(spin*1.4);
                float roll = 0.19f+0.81f*Math.abs(Mth.sin(tilt+coal.phase));
                int tone = Math.round(coal.tone*(0.66f+0.34f*roll));
                int tint = color(tone+8,tone+5,tone,opacity);
                if (coal.ember) {
                    float heat = (1-smooth(travel))*opacity;
                    billboard(mesh,flake,cameraRight,cameraUp,size*5,size*5,4,color(fr,fg,fb,heat*0.68f));
                    tint = color((fr*2+255)/3,(fg*2+255)/3,(fb*2+255)/3,heat);
                }
                float c = Mth.cos(tilt), s = Mth.sin(tilt);
                Vec3 side = new Vec3(cameraRight).scale(c).add(new Vec3(cameraUp).scale(s)).scale(size*roll);
                Vec3 axis = new Vec3(cameraUp).scale(c).subtract(new Vec3(cameraRight).scale(s)).scale(size*1.45);
                quad(mesh,flake.subtract(side).subtract(axis),flake.add(side).subtract(axis),
                        flake.add(side).add(axis),flake.subtract(side).add(axis),8,tint);
                continue;
            }
            float hot = coal.ember ? (1-smooth((age-coal.birth)/1.94f))*(.63f+.24f*Mth.sin(age*12+coal.phase)) : 0;
            double lift = 4 * coal.lift * travel * (1 - travel);
            Vec3 p = coal.from.lerp(coal.landing, travel).add(0, lift, 0).subtract(camera);
            float alpha = landed ? fade : smooth((age - coal.birth) / 0.052f);
            float size = coal.size * (1 - 0.17f * smooth((travel - 0.80f) / 0.20f));
            drawChip(mesh, p, size, coal.angle + travel * 7.0, coal.phase, coal.tone, hot, alpha, landed, fr, fg, fb);
            if (hot > 0.05f) {
                billboard(mesh, p, cameraRight, cameraUp, size * 2.8f, size * 2.8f, 4,
                        color(fr, fg, fb, hot * 0.61f * alpha));
            }
        }
    }

    private void drawSmoke(BufferBuilder mesh, Burn effect, float age, Vec3 camera) {
        float pulse = 1 - smooth(Math.abs(age-BURN_TIME)/0.24f);
        if (pulse > 0) {
            Vec3 center = effect.origin.add(0,effect.height*0.62,0).subtract(camera);
            billboard(mesh,center,cameraRight,cameraUp,0.76f,0.92f,4,
                    color(effect.fireColor>>16 & 255,effect.fireColor>>8 & 255,effect.fireColor & 255,pulse*0.32f));
        }
        for (Plume plume : effect.plumes) {
            float t = (age-plume.birth)/plume.life;
            if (t <= 0 || t >= 1) continue;
            float opacity = smooth(t/0.21f)*(1-smooth((t-0.22f)/0.78f));
            float size = plume.size*(0.38f+1.36f*t);
            double drift = t*(0.54+t*0.66);
            Vec3 p = plume.from.add(drift, t*0.84, -0.5*drift+0.15*t*Math.sin(plume.seed+t*6)).subtract(camera);
            billboard(mesh,p,cameraRight,cameraUp,size,size*1.22f,2,
                    color(plume.seed,Math.round(t*255),0,opacity*0.46f));
        }
    }

    private static void drawChip(BufferBuilder mesh, Vec3 p, float size, double angle, float phase, int tone,
                                 float heat, float alpha, boolean landed, int fr, int fg, int fb) {
        Vec3 side = new Vec3(Math.cos(angle) * size, 0, Math.sin(angle) * size);
        Vec3 across = new Vec3(-side.z * 0.76, landed ? 0.003 : Math.sin(phase + angle) * size * 0.8, side.x * 0.76);
        Vec3 a = p.subtract(side).subtract(across);
        Vec3 b = p.add(side).subtract(across.scale(0.73));
        Vec3 c = p.add(side.scale(0.76)).add(across);
        Vec3 d = p.subtract(side.scale(0.68)).add(across.scale(0.85));
        Vec3 top = p.add(0, size * (landed ? 0.37 : 0.70), 0);
        int r = 25 + tone;
        int g = 24 + tone;
        int bl = 23 + tone;
        int hotR = Math.round(Mth.lerpInt(0.32f, fr, 255));
        int hotG = Math.round(Mth.lerpInt(0.32f, fg, 255));
        int hotB = Math.round(Mth.lerpInt(0.32f, fb, 255));
        int warmR = Math.round(fr * 0.92f);
        int warmG = Math.round(fg * 0.92f);
        int warmB = Math.round(fb * 0.92f);
        int bright = color(Math.round(Mth.lerpInt(heat, r + 14, hotR)), Math.round(Mth.lerpInt(heat, g + 12, hotG)),
                Math.round(Mth.lerpInt(heat, bl + 9, hotB)), alpha);
        int shaded = color(Math.round(Mth.lerpInt(heat, r, warmR)), Math.round(Mth.lerpInt(heat, g, warmG)),
                Math.round(Mth.lerpInt(heat, bl, warmB)), alpha);
        quad(mesh, a, b, top, top, 0, shaded);
        quad(mesh, b, c, top, top, 0, bright);
        quad(mesh, c, d, top, top, 0, shaded);
        quad(mesh, d, a, top, top, 0, bright);
        if (!landed) quad(mesh, d, c, b, a, 0, shaded);
    }

    private static void billboard(BufferBuilder mesh, Vec3 p, Vector3f right, Vector3f up, float width, float height,
                                  int material, int color) {
        Vec3 a = new Vec3(right.x * width, right.y * width, right.z * width);
        Vec3 b = new Vec3(up.x * height, up.y * height, up.z * height);
        quad(mesh, p.subtract(a).subtract(b), p.add(a).subtract(b), p.add(a).add(b), p.subtract(a).add(b), material, color);
    }

    private static void quad(BufferBuilder mesh, Vec3 a, Vec3 b, Vec3 c, Vec3 d, int material, int color) {
        vertex(mesh, a, material, 0, color);
        vertex(mesh, b, material + 1, 0, color);
        vertex(mesh, c, material + 1, 1, color);
        vertex(mesh, d, material, 1, color);
    }

    private static void vertex(BufferBuilder mesh, Vec3 v, float u, float t, int color) {
        mesh.addVertex((float) v.x, (float) v.y, (float) v.z).setUv(u, t).setColor(color);
    }

    private static int color(int r, int g, int b, float alpha) {
        return (Math.round(Math.clamp(alpha, 0, 1) * 255) << 24) | (r << 16) | (g << 8) | b;
    }

    private static float smooth(float value) {
        float t = Math.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }

    public void clear() {
        effects.clear();
        world = null;
        if (allocator != null) {
            allocator.close();
            allocator = null;
        }
        if (fireUniforms != null) {
            fireUniforms.close();
            fireUniforms = null;
        }
    }

    private record Plume(Vec3 from, float birth, float life, float size, int seed) {}
    private record Coal(Vec3 from, Vec3 landing, boolean ground, float birth, float landAt, float size,
                        double angle, float lift, int tone, float phase, boolean ember, boolean airborne) {}

    private record FireUniform(float r, float g, float b) implements DynamicGpuDataStorage.DynamicGpuData {
        @Override
        public void write(ByteBuffer buffer) {
            buffer.putFloat(r).putFloat(g).putFloat(b).putFloat(1.0f);
        }
    }

    private static final class Burn {
        final Vec3 origin;
        final Vec3 pile;
        final float height;
        final float pileRadius;
        final EntityRenderState model;
        final Plume[] plumes;
        final List<Coal> coals;
        final int fireColor;
        final long started;
        boolean cracked;

        Burn(Vec3 origin, Vec3 pile, float height, float pileRadius, EntityRenderState model,
             Plume[] plumes, List<Coal> coals, int fireColor, long started) {
            this.origin = origin;
            this.pile = pile;
            this.height = height;
            this.pileRadius = pileRadius;
            this.model = model;
            this.plumes = plumes;
            this.coals = coals;
            this.fireColor = fireColor;
            this.started = started;
        }

        float age(long now) {
            return (now - started) / 1_000_000_000f;
        }
    }
}
