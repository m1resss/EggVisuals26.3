package egg.client;

import com.mojang.blaze3d.vertex.PoseStack;
import egg.client.compat.PunchyHmi;
import egg.client.cosmetic.SnowLeopardCompanion;
import egg.client.module.ModuleManager;
import egg.client.module.render.BeastHelper;
import egg.client.module.render.HitParticles;
import egg.client.module.render.HitReach;
import egg.client.module.render.KillEffect;
import egg.client.module.render.ItemRadius;
import egg.client.module.render.LethalZone;
import egg.client.module.render.TargetESP;
import egg.client.module.render.TargetHUD;
import egg.client.module.render.Trail;
import egg.client.module.render.JumpCircles;
import egg.client.module.render.Lyrics;
import egg.client.module.render.TotemPop;
import egg.client.module.render.CustomHitbox;
import egg.client.module.render.Trajectories;
import egg.client.module.render.WorldTweaks;
import egg.client.module.render.NameTags;
import egg.client.module.render.BreakBlock;
import egg.client.render.shader.FrameBufferPool;
import egg.client.render.shader.GlStateSnapshot;
import egg.client.render.world.PearlRiftRenderer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import egg.client.render.WorldMeshBuffer;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class EggClient implements ClientModInitializer {
    public static final String MOD_ID = "egg";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
    private static EggClient instance;

    @Override
    public void onInitializeClient() {
        egg.client.compat.LunarFreeType.configure();
        instance = this;
        LOGGER.info("[Egg Visual] Initializing client...");

        ModuleManager.getInstance();
        if (PunchyHmi.isInstalled()) {
            PunchyHmi.register();
            ClientLifecycleEvents.CLIENT_STARTED.register(client -> PunchyHmi.register());
        }
        egg.client.config.ConfigManager.load();
        egg.client.liteapi.LiteApiFeatureControl.getInstance().init();
        egg.client.render.EggStartupAnimation.warmup();

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            ModuleManager.getInstance().onTick(client);
            SnowLeopardCompanion.getInstance().tick(client);
        });

        LOGGER.info("[Egg Visual] Successfully loaded! Press Right Shift to open ClickGUI.");
    }

    public static void renderWorld3DPostClouds(DeltaTracker tickCounter, Camera camera) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null) return;
        if (camera == null) {
            camera = mc.gameRenderer != null ? mc.gameRenderer.mainCamera() : null;
        }
        if (camera == null) return;

        float tickDelta = tickCounter != null ? tickCounter.getGameTimeDeltaPartialTick(false) : 1.0f;
        PoseStack matrices = new PoseStack();
        Vec3 camPos = camera.position();

        GlStateSnapshot snapshot = GlStateSnapshot.capture();
        try (WorldMeshBuffer immediate = new WorldMeshBuffer(mc.gameRenderer.mainRenderTarget())) {
            SnowLeopardCompanion.getInstance().render(matrices, immediate, camPos, tickDelta);

            WorldTweaks wt = ModuleManager.getInstance().getModule(WorldTweaks.class);
            if (wt != null) wt.renderWeather(immediate, camera);

            TotemPop totemPop = ModuleManager.getInstance().getModule(TotemPop.class);
            if (totemPop != null && totemPop.isEnabled()) {
                totemPop.render(immediate, camPos, camera, tickDelta);
            }

            Trajectories traj = ModuleManager.getInstance().getModule(Trajectories.class);
            if (traj != null && traj.isEnabled()) {
                traj.render(immediate, camPos, tickDelta);
            }
            PearlRiftRenderer.getInstance().renderWorld3D(camera, immediate, camPos);
            egg.client.module.render.PearlPredict pearlPredict = ModuleManager.getInstance().getModule(egg.client.module.render.PearlPredict.class);
            if (pearlPredict != null && pearlPredict.isEnabled()) {
                pearlPredict.renderEchoFragments(immediate, camPos);
            }

            CustomHitbox customHitbox = ModuleManager.getInstance().getModule(CustomHitbox.class);
            if (customHitbox != null && customHitbox.isEnabled()) {
                customHitbox.render(immediate, camPos, tickDelta);
            }

            ItemRadius itemRadius = ModuleManager.getInstance().getModule(ItemRadius.class);
            if (itemRadius != null && itemRadius.isEnabled()) {
                itemRadius.render(immediate, camPos);
            }

            HitReach hitReach = ModuleManager.getInstance().getModule(HitReach.class);
            if (hitReach != null && hitReach.isEnabled()) {
                hitReach.renderWorld3D(matrices, camera, tickDelta, immediate, camPos);
            }

            BeastHelper beastHelper = ModuleManager.getInstance().getModule(BeastHelper.class);
            if (beastHelper != null && beastHelper.isEnabled()) {
                beastHelper.render(mc, camera, tickDelta, immediate, camPos);
            }

            LethalZone lethalZone = ModuleManager.getInstance().getModule(LethalZone.class);
            if (lethalZone != null && lethalZone.isEnabled()) {
                lethalZone.renderWorld3D(matrices, camera, tickDelta, immediate, camPos);
            }

            HitParticles hitParticles = ModuleManager.getInstance().getModule(HitParticles.class);
            if (hitParticles != null && hitParticles.isEnabled()) {
                hitParticles.render(immediate, camPos);
            }

            egg.client.module.render.HitEffect hitEffect = ModuleManager.getInstance().getModule(egg.client.module.render.HitEffect.class);
            if (hitEffect != null && hitEffect.isEnabled()) {
                hitEffect.render(immediate, camPos, tickDelta);
            }

            KillEffect killEffect = ModuleManager.getInstance().getModule(KillEffect.class);
            if (killEffect != null && killEffect.isEnabled()) {
                killEffect.render(immediate, camPos);
            }

            immediate.endBatch();

            if (killEffect != null && killEffect.isEnabled()) {
                killEffect.renderWorld3D(matrices, camera, tickDelta, immediate, camPos);
            }

            TargetESP targetESP = ModuleManager.getInstance().getModule(TargetESP.class);
            if (targetESP != null && targetESP.isEnabled()) {
                targetESP.renderWorld3D(matrices, camera, tickDelta, immediate, camPos);
            }

            TargetHUD targetHUD = ModuleManager.getInstance().getModule(TargetHUD.class);
            if (targetHUD != null) targetHUD.renderWorld(camera, tickDelta, immediate);

            egg.client.module.render.ChromeWorld chromeWorld = ModuleManager.getInstance().getModule(egg.client.module.render.ChromeWorld.class);
            if (chromeWorld != null && chromeWorld.isEnabled()) {
                chromeWorld.renderWorld3D(camera, tickDelta, camPos);
            }

            Trail trail = ModuleManager.getInstance().getModule(Trail.class);
            if (trail != null && trail.isEnabled()) {
                trail.render(matrices, camera, tickDelta, immediate, camPos);
            }

            JumpCircles jumpCircles = ModuleManager.getInstance().getModule(JumpCircles.class);
            if (jumpCircles != null && jumpCircles.isEnabled()) {
                jumpCircles.renderWorld3D(matrices, camera, tickDelta, immediate, camPos);
            }

            Lyrics lyrics = ModuleManager.getInstance().getModule(Lyrics.class);
            if (lyrics != null && lyrics.isEnabled() && !mc.gui.hud.isHidden()) {
                lyrics.renderWorld(camera);
            }

            egg.client.module.render.BlockOverlay blockOverlay = ModuleManager.getInstance().getModule(egg.client.module.render.BlockOverlay.class);
            if (blockOverlay != null && blockOverlay.isEnabled()) {
                blockOverlay.renderWorld3D(matrices, camera, tickDelta, immediate, camPos);
            }

            NameTags nameTags = ModuleManager.getInstance().getModule(NameTags.class);
            if (nameTags != null && nameTags.isEnabled()) {
                nameTags.renderWorld3D(matrices, camera, tickDelta, immediate, camPos);
            }

            BreakBlock breakBlock = ModuleManager.getInstance().getModule(BreakBlock.class);
            if (breakBlock != null && breakBlock.isEnabled()) {
                breakBlock.renderWorld3D(matrices, camera, tickDelta, immediate, camPos);
            }

            immediate.endBatch();

            egg.client.module.render.ItemESP itemESP = ModuleManager.getInstance().getModule(egg.client.module.render.ItemESP.class);
            if (itemESP != null && itemESP.isEnabled()) {
                itemESP.renderWorld3D(camera, tickDelta, camPos);
            }
        } finally {
            snapshot.restore();
            FrameBufferPool.endFrame();
        }
    }

    public static EggClient getInstance() {
        return instance;
    }

    public ModuleManager getModuleManager() {
        return ModuleManager.getInstance();
    }
}
