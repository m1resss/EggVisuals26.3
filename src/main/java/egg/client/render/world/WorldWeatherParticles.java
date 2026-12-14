package egg.client.render.world;

import com.mojang.blaze3d.vertex.VertexConsumer;
import egg.client.module.render.WorldTweaks;
import egg.client.module.render.WorldTweaks.Frame;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import egg.client.render.WorldMeshBuffer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.util.Util;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector4f;

public final class WorldWeatherParticles {
    private static final java.util.function.Function<Identifier, RenderType> WEATHER = Util.memoize(texture ->
            RenderType.create("egg_weather", RenderSetup.builder(RenderPipelines.WEATHER)
                    .withTexture("Sampler0", texture).useLightmap().createRenderSetup()));

    private static final Identifier RAIN = texture("drop");
    private static final Identifier FLAKE = texture("flake");
    private static final Identifier RIPPLE = texture("ripple");
    private static final Identifier PRINT = texture("print");
    private static final SpriteUv FULL_SPRITE = new SpriteUv(0, 0, 1, 1);
    private static final SpriteUv[] FLAKE_SPRITES = {flakeSprite(0, 0), flakeSprite(1, 0), flakeSprite(0, 1), flakeSprite(1, 1)};
    private final WeatherSurface surface = new WeatherSurface();
    private final WeatherSnowMesh snow = new WeatherSnowMesh();

    private final Random random = new Random();
    private final List<Particle> rain = new ArrayList<>();
    private final List<Particle> flakes = new ArrayList<>();
    private final List<Decal> ripples = new ArrayList<>();
    private final List<Decal> prints = new ArrayList<>();
    private final BlockPos.MutableBlockPos lightPos = new BlockPos.MutableBlockPos();
    private final Vector3f right = new Vector3f();
    private final Vector3f facingUp = new Vector3f();
    private final Vector3f horizontal = new Vector3f();
    private final Vector3f vertical = new Vector3f();
    private long lastFrame;
    private double animationTime;
    private final Map<Integer, Step> lastSteps = new HashMap<>();
    private RainLoopSound rainLayerA;
    private RainLoopSound rainLayerB;
    private long rainStartMillis;

    public void reset() {
        snow.close();
        rain.clear();
        flakes.clear();
        ripples.clear();
        prints.clear();
        lastFrame = 0;
        lastSteps.clear();
        stopRain(Minecraft.getInstance());
    }

    private void stopRain(Minecraft client) {
        if (rainLayerA != null) {
            rainLayerA.fadeOutNow();
            client.getSoundManager().stop(rainLayerA);
            rainLayerA = null;
        }
        if (rainLayerB != null) {
            rainLayerB.fadeOutNow();
            client.getSoundManager().stop(rainLayerB);
            rainLayerB = null;
        }
        rainStartMillis = 0L;
    }

    public void tickRainAudio(Minecraft client, float rainfall, long now) {
        Camera camera = client.gameRenderer.mainCamera();
        if (rainfall < 0.05f || camera.getFluidInCamera() != FogType.NONE) {
            if (rainLayerA != null) {
                rainLayerA.setTarget(0.0f, 0.92f);
                if (rainLayerA.isStopped() || (now - rainStartMillis > 700 && !client.getSoundManager().isActive(rainLayerA))) {
                    rainLayerA = null;
                }
            }
            if (rainLayerB != null) {
                rainLayerB.setTarget(0.0f, 0.92f);
                if (rainLayerB.isStopped() || (now - rainStartMillis > 1700 && !client.getSoundManager().isActive(rainLayerB))) {
                    rainLayerB = null;
                }
            }
            if (rainLayerA == null && rainLayerB == null) rainStartMillis = 0L;
            return;
        }
        if (client.isPaused()) return;

        Vec3 eye = camera.position();
        boolean outside = client.level.canSeeSky(BlockPos.containing(eye));
        // Split across 2 staggered overlapping loops so the 2s ogg fade seams completely disappear
        float targetVol = Mth.clamp(rainfall, 0.15f, 1.0f) * (outside ? 0.21f : 0.085f);
        float basePitch = outside ? 1.0f : 0.85f;

        boolean aMissing = rainLayerA == null || rainLayerA.isStopped()
                || (now - rainStartMillis > 700 && !client.getSoundManager().isActive(rainLayerA));
        if (aMissing) {
            rainLayerA = new RainLoopSound(targetVol, basePitch * 0.98f);
            client.getSoundManager().play(rainLayerA);
            rainStartMillis = now;
        } else {
            rainLayerA.setTarget(targetVol, basePitch * 0.98f);
        }

        // Start second staggered layer ~950ms after layer A to mask the loop boundary
        if (now - rainStartMillis >= 950L) {
            boolean bMissing = rainLayerB == null || rainLayerB.isStopped()
                    || (now - rainStartMillis > 1700 && !client.getSoundManager().isActive(rainLayerB));
            if (bMissing) {
                rainLayerB = new RainLoopSound(targetVol, basePitch * 1.02f);
                client.getSoundManager().play(rainLayerB);
            } else {
                rainLayerB.setTarget(targetVol, basePitch * 1.02f);
            }
        } else if (rainLayerB != null) {
            rainLayerB.setTarget(targetVol, basePitch * 1.02f);
        }
    }

    private static final class RainLoopSound extends AbstractTickableSoundInstance {
        private float targetVolume;
        private float targetPitch;

        RainLoopSound(float initialTargetVolume, float initialPitch) {
            super(SoundEvents.WEATHER_RAIN, SoundSource.WEATHER, SoundInstance.createUnseededRandom());
            this.looping = true;
            this.delay = 0;
            this.attenuation = Attenuation.NONE;
            this.relative = true;
            this.x = 0.0;
            this.y = 0.0;
            this.z = 0.0;
            this.volume = 0.01f;
            this.pitch = initialPitch;
            this.targetVolume = initialTargetVolume;
            this.targetPitch = initialPitch;
        }

        void setTarget(float volume, float pitch) {
            this.targetVolume = volume;
            this.targetPitch = pitch;
        }

        void fadeOutNow() {
            this.targetVolume = 0.0f;
            this.stop();
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public void tick() {
            this.volume += (this.targetVolume - this.volume) * 0.18f;
            this.pitch += (this.targetPitch - this.pitch) * 0.15f;
            if (this.targetVolume <= 0.001f && this.volume <= 0.005f) {
                this.volume = 0.0f;
                this.stop();
            }
        }
    }

    public void thunder(Minecraft client, float strength) {
        Vec3 eye = client.gameRenderer.mainCamera().position();
        client.level.playLocalSound(eye.x + 22, eye.y + 18, eye.z - 28, SoundEvents.LIGHTNING_BOLT_THUNDER,
                SoundSource.WEATHER, strength * 0.65f, 0.9f, false);
    }

    public void render(Minecraft client, WorldTweaks tweaks, WorldMeshBuffer buffers, Camera camera) {
        if (camera.getFluidInCamera() != FogType.NONE) return;
        Frame frame = tweaks.frame();
        float groundSnow = frame.frost();

        long now = System.nanoTime();
        float dt = lastFrame == 0 || client.isPaused() ? 0 : Math.min(0.05f, (now - lastFrame) / 1e9f);
        lastFrame = now;
        animationTime += dt;
        Vec3 eye = camera.position();
        surface.update(client.level, eye);
        right.set(1, 0, 0).rotate(camera.rotation());
        facingUp.set(0, 1, 0).rotate(camera.rotation());
        float windX = frame.windX() * 14f;
        float windZ = frame.windZ() * 14f;
        if (groundSnow > 0.005f) {
            snow.draw(surface, eye, groundSnow, tweaks.snowDepth(), frame.reflection() / 0.14f, WorldWeatherEffects.sky(tweaks));
        }
        int tint = tint(frame.precipitationTint());
        boolean customPrecip = tweaks.isCustomPrecipColor();
        boolean rainbowPrecip = tweaks.isRainbowPrecip();

        drawParticles(client, buffers, eye, rain, RAIN, frame.rain(), 560, 28, 17, windX, windZ, tint, customPrecip, rainbowPrecip, dt, true, frame.splash());
        drawParticles(client, buffers, eye, flakes, FLAKE, frame.snow(), 540, 28, 1.4f, windX, windZ, tint, customPrecip, rainbowPrecip, dt, false, 0);
        if (groundSnow > 0.35f) addFootprints(client);
        else lastSteps.clear();
        renderDecals(client, buffers, eye, ripples, RIPPLE, customPrecip ? tint : 0xD4E3F2, dt, 1, 0);
        renderDecals(client, buffers, eye, prints, PRINT, 0x8498AA, dt, groundSnow, tweaks.snowDepth());
    }

    private void drawParticles(Minecraft client, WorldMeshBuffer buffers, Vec3 eye,
                               List<Particle> particles, Identifier texture, float amount, int density,
                               int radius, float fallSpeed, float windX, float windZ, int tint,
                               boolean customPrecip, boolean rainbowPrecip,
                               float dt, boolean rainDrop, float splash) {
        if (amount < 0.002f) {
            particles.clear();
            return;
        }
        int count = Math.min(1250, (int) Math.ceil(density * Math.max(0.12f, amount)));
        while (particles.size() < count) particles.add(spawn(eye, radius, true));
        if (particles.size() > count) particles.subList(count, particles.size()).clear();

        VertexConsumer vertices = buffers.getBuffer(WEATHER.apply(texture));
        float windGust = 0.78f + 0.28f * Mth.sin((float) animationTime * 0.52f);
        for (Particle particle : particles) {
            float speed = fallSpeed * (0.62f + particle.phase * 0.65f);
            float sway = rainDrop ? 0 : Mth.sin((float) animationTime * 1.4f + particle.phase * 8);
            particle.x += (windX * windGust + sway * 0.42f) * dt;
            particle.y -= speed * dt;
            particle.z += (windZ * windGust + sway * 0.29f) * dt;
            float x = (float) (particle.x - eye.x);
            float y = (float) (particle.y - eye.y);
            float z = (float) (particle.z - eye.z);
            float squaredDistance = x * x + y * y + z * z;
            int top = surface.height(Mth.floor(particle.x), Mth.floor(particle.z));
            if (y < -radius * 0.6f || squaredDistance > radius * radius * 1.6f || particle.y <= top) {
                if (rainDrop && top != Short.MIN_VALUE && particle.y <= top && squaredDistance < 225
                        && surface.solid(Mth.floor(particle.x), Mth.floor(particle.z))
                        && random.nextFloat() < splash * 0.44f && ripples.size() < 100) {
                    ripples.add(new Decal(particle.x, top + 0.013, particle.z, 0.15f + random.nextFloat() * 0.18f,
                            0, 0.55f, random.nextBoolean()));
                }
                particle.set(spawn(eye, radius, false));
                continue;
            }

            float distance = Mth.sqrt(squaredDistance);
            float fade = WeatherProfile.smooth((distance - 0.3f) / 1.4f)
                    * (1 - WeatherProfile.smooth((distance - radius * 0.65f) / (radius * 0.35f)));
            float opacity = Math.min(1, amount * 2.2f) * fade;
            if (opacity < 0.008f) continue;

            float halfWidth = rainDrop ? 0.021f + particle.phase * 0.011f
                    : 0.042f + particle.phase * 0.052f;
            if (rainDrop) {
                horizontal.set(right).mul(halfWidth);
                vertical.set(-windX * 0.032f, 0.38f + particle.phase * 0.3f, -windZ * 0.032f);
            } else {
                float angle = (float) animationTime * (particle.phase - 0.5f) * 2 + particle.phase * Mth.TWO_PI;
                float cosine = Mth.cos(angle) * halfWidth;
                float sine = Mth.sin(angle) * halfWidth;
                horizontal.set(right).mul(cosine).fma(sine, facingUp);
                vertical.set(facingUp).mul(cosine).fma(-sine, right);
            }
            int light = customPrecip
                    ? net.minecraft.util.LightCoordsUtil.FULL_BRIGHT
                    : light(client, particle.x, particle.y, particle.z);
            int pTint = rainbowPrecip
                    ? (java.awt.Color.HSBtoRGB(((float) animationTime * 0.14f + particle.phase) % 1.0f, 0.72f, 1.0f) & 0x00FFFFFF)
                    : tint;
            SpriteUv sprite = rainDrop ? FULL_SPRITE : FLAKE_SPRITES[particle.sprite];
            quad(vertices, x, y, z, horizontal, vertical, pTint, opacity * (rainDrop ? 0.64f : 0.9f), light, false, sprite);
        }
    }

    private Particle spawn(Vec3 eye, int radius, boolean anywhere) {
        double x = eye.x + (random.nextDouble() * 2 - 1) * radius;
        double z = eye.z + (random.nextDouble() * 2 - 1) * radius;
        int top = surface.height(Mth.floor(x), Mth.floor(z));
        double minY = Math.max(eye.y - radius * 0.45, top + 0.2);
        double maxY = Math.max(minY + 0.3, eye.y + radius * 0.68);
        double y = anywhere ? Mth.lerp(random.nextDouble(), minY, maxY) : maxY;
        return new Particle(x, y, z, random.nextFloat(), random.nextInt(FLAKE_SPRITES.length));
    }

    private void addFootprints(Minecraft client) {
        var players = client.level.players();
        if (prints.size() > 160) prints.subList(0, prints.size() - 160).clear();
        for (var player : players) {
            BlockPos foot = player.blockPosition();
            int id = player.getId();
            Step previous = lastSteps.get(id);
            if (!player.onGround() || (previous != null && foot.equals(previous.pos()))) continue;
            boolean left = previous == null || !previous.left();
            lastSteps.put(id, new Step(foot, left));
            if (!surface.solid(foot.getX(), foot.getZ()) || surface.height(foot.getX(), foot.getZ()) != foot.getY()) continue;
            float yaw = player.getYRot() * Mth.DEG_TO_RAD;
            float side = left ? -0.14f : 0.14f;
            prints.add(new Decal(player.getX() + Mth.cos(yaw) * side, foot.getY(),
                    player.getZ() + Mth.sin(yaw) * side, 0.13f, yaw, 14, left));
        }
        lastSteps.keySet().removeIf(id -> client.level.getEntity(id) == null);
    }

    private record Step(BlockPos pos, boolean left) {
    }

    private static int tint(Vector4f color) {
        return (int) (color.x * 255) << 16 | (int) (color.y * 255) << 8 | (int) (color.z * 255);
    }

    private void renderDecals(Minecraft client, WorldMeshBuffer buffers, Vec3 eye, List<Decal> decals,
                              Identifier texture, int tint, float dt, float amount, float snowDepth) {
        if (decals.isEmpty()) return;
        VertexConsumer vertices = buffers.getBuffer(WEATHER.apply(texture));
        for (Iterator<Decal> it = decals.iterator(); it.hasNext();) {
            Decal decal = it.next();
            decal.age += dt;
            if (decal.age >= decal.life) {
                it.remove();
                continue;
            }
            float progress = decal.age / decal.life;
            boolean print = texture == PRINT;
            float alpha = (1 - progress * progress) * amount * (print ? 0.52f : 0.7f);
            float size = decal.size * (print ? 1 : 0.3f + progress);
            floorAxes(decal.angle, size, print ? size * 1.5f : size);
            int light = light(client, decal.x, decal.y, decal.z);
            if (print) {
                footprint(vertices, eye, decal, tint, alpha, light, WeatherSnowMesh.thickness(amount, snowDepth));
            } else {
                quad(vertices, (float) (decal.x - eye.x), (float) (decal.y - eye.y), (float) (decal.z - eye.z),
                        horizontal, vertical, tint, alpha, light, decal.mirror, FULL_SPRITE);
            }
        }
    }

    private void floorAxes(float angle, float width, float length) {
        float sine = Mth.sin(angle);
        float cosine = Mth.cos(angle);
        horizontal.set(cosine * width, 0, sine * width);
        vertical.set(sine * length, 0, -cosine * length);
    }

    private int light(Minecraft client, double x, double y, double z) {
        return net.minecraft.util.LightCoordsUtil.getLightCoords(client.level, lightPos.set(Mth.floor(x), Mth.floor(y), Mth.floor(z)));
    }

    private void footprint(VertexConsumer vertices, Vec3 eye, Decal decal, int tint, float opacity, int light, float thickness) {
        double x0 = decal.x - horizontal.x - vertical.x;
        double z0 = decal.z - horizontal.z - vertical.z;
        double x1 = decal.x + horizontal.x - vertical.x;
        double z1 = decal.z + horizontal.z - vertical.z;
        double x2 = decal.x + horizontal.x + vertical.x;
        double z2 = decal.z + horizontal.z + vertical.z;
        double x3 = decal.x - horizontal.x + vertical.x;
        double z3 = decal.z - horizontal.z + vertical.z;
        int baseY = (int) decal.y;
        if (!surface.supportsSnow(x0, z0, baseY) || !surface.supportsSnow(x1, z1, baseY)
                || !surface.supportsSnow(x2, z2, baseY) || !surface.supportsSnow(x3, z3, baseY)) return;

        int color = withOpacity(tint, opacity);
        float left = decal.mirror ? 1 : 0;
        float right = 1 - left;
        footprintVertex(vertices, eye, x0, baseY, z0, thickness, left, 1, color, light);
        footprintVertex(vertices, eye, x1, baseY, z1, thickness, right, 1, color, light);
        footprintVertex(vertices, eye, x2, baseY, z2, thickness, right, 0, color, light);
        footprintVertex(vertices, eye, x3, baseY, z3, thickness, left, 0, color, light);
    }

    private static void footprintVertex(VertexConsumer vertices, Vec3 eye, double x, int y, double z, float thickness,
                                        float u, float v, int color, int light) {
        float relativeY = (float) (y - eye.y) + WeatherSnowMesh.surfaceOffset(x, z, thickness) + 0.006f;
        vertices.addVertex((float) (x - eye.x), relativeY, (float) (z - eye.z)).setUv(u, v).setColor(color).setLight(light);
    }

    private static void quad(VertexConsumer vertices, float x, float y, float z, Vector3f right, Vector3f up,
                             int tint, float opacity, int light, boolean mirror, SpriteUv sprite) {
        int color = withOpacity(tint, opacity);
        float left = mirror ? sprite.maxU : sprite.minU;
        float end = mirror ? sprite.minU : sprite.maxU;
        vertices.addVertex(x - right.x - up.x, y - right.y - up.y, z - right.z - up.z).setUv(left, sprite.maxV).setColor(color).setLight(light);
        vertices.addVertex(x + right.x - up.x, y + right.y - up.y, z + right.z - up.z).setUv(end, sprite.maxV).setColor(color).setLight(light);
        vertices.addVertex(x + right.x + up.x, y + right.y + up.y, z + right.z + up.z).setUv(end, sprite.minV).setColor(color).setLight(light);
        vertices.addVertex(x - right.x + up.x, y - right.y + up.y, z - right.z + up.z).setUv(left, sprite.minV).setColor(color).setLight(light);
    }

    private static int withOpacity(int tint, float opacity) {
        return Mth.clamp(Math.round(opacity * 255), 0, 255) << 24 | tint & 0xFFFFFF;
    }

    private static SpriteUv flakeSprite(int column, int row) {
        float halfTexel = 0.5f / 64;
        float u = column * 0.5f;
        float v = row * 0.5f;
        return new SpriteUv(u + halfTexel, v + halfTexel, u + 0.5f - halfTexel, v + 0.5f - halfTexel);
    }

    private record SpriteUv(float minU, float minV, float maxU, float maxV) {
    }

    private static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath("egg", "textures/world/weather/" + name + ".png");
    }

    private static final class Particle {
        double x;
        double y;
        double z;
        float phase;
        int sprite;

        Particle(double x, double y, double z, float phase, int sprite) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.phase = phase;
            this.sprite = sprite;
        }

        void set(Particle particle) {
            x = particle.x;
            y = particle.y;
            z = particle.z;
            phase = particle.phase;
            sprite = particle.sprite;
        }
    }

    private static final class Decal {
        final double x;
        final double y;
        final double z;
        final float size;
        final float angle;
        final float life;
        final boolean mirror;
        float age;

        Decal(double x, double y, double z, float size, float angle, float life, boolean mirror) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.size = size;
            this.angle = angle;
            this.life = life;
            this.mirror = mirror;
        }
    }
}
