package egg.client.module.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ColorSetting;
import egg.client.module.setting.ModeSetting;
import egg.client.module.setting.SliderSetting;
import egg.client.render.world.AshKillRenderer;
import egg.client.render.world.LotusKillRenderer;
import egg.client.render.world.IceFreezeKillRenderer;
import egg.client.render.world.KillModelPass;
import egg.client.render.world.CrystalImpaleKillRenderer;
import egg.client.render.world.FortniteDroneKillRenderer;
import egg.client.render.world.ShahedKillRenderer;
import egg.client.render.world.WorldEchoRenderer;
import egg.client.ui.theme.Theme;
import egg.client.util.EntityUtil;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.multiplayer.ClientLevel;
import egg.client.render.WorldMeshBuffer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import it.unimi.dsi.fastutil.ints.IntList;

public class KillEffect extends Module {

    private static KillEffect instance;
    private EntityRenderState renderingAscension;

    private static final int[] BUTTERFLY_PALETTE = {
            0xFF00E5FF,
            0xFFBF00FF,
            0xFFFF4081,
            0xFFFFD700,
            0xFF00E676,
            0xFF448AFF,
            0xFFFF9100,
            0xFFE040FB
    };

    private static final String ASCENSION = "Вознесение";
    private static final String ICE = "Лед";
    private static final String ASH = "Пепел";
    private static final String MAMA_BIRD = "Мама птица";
    private static final String LOTUS = "Лотос";
    private static final String SHAHED = "Шахед";
    private static final String CRYSTAL_IMPALE = "Кристалл";
    private static final String FORTNITE = "Фортнайт";
    private static final long ASCENSION_DURATION = 1_650_000_000L;

    private final ModeSetting mode = new ModeSetting("Эффект", "Бабочки", "Тип эффекта при смерти противника",
            "Бабочки", ASCENSION, ICE, ASH, SHAHED, CRYSTAL_IMPALE, FORTNITE, LOTUS, MAMA_BIRD) {
        @Override
        public void set(String value) {
            String normalized = "Лед1".equals(value) || "Лед2".equals(value) ? ICE : ASH.equalsIgnoreCase(value) ? ASH : value;
            super.set(getModes().contains(normalized) ? normalized : "Бабочки");
        }
    };
    private final BooleanSetting onlyTarget = new BooleanSetting("Только цель", true, "Создавать эффект только для атакованных вами врагов");
    private final BooleanSetting onlyPlayers = new BooleanSetting("Только игроки", false, "Создавать эффект только при смерти игроков");
    private final BooleanSetting sound = new BooleanSetting("Звуки", true, "Звуковые эффекты при убийстве");
    private final BooleanSetting worldEcho = new BooleanSetting("World Echo", false, "Глубинная эхо-волна по полу, ступенькам и стенам от места убийства");
    private final BooleanSetting syncColor = new BooleanSetting("Синхр. цвета", false, "Использовать цвет темы клиента для эффекта");
    private final ColorSetting color = new ColorSetting("Цвет", 0xFFFFD700, "Пользовательский цвет эффекта (по умолч. золото)");
    private final ColorSetting shahedFireColor = new ColorSetting("Цвет огня", 0xFFFF6A14, "Цвет огня и искр эффекта");
    private final ColorSetting crystalColor = new ColorSetting("Цвет кристалла", 0xFF5CE1FF, "Цвет пронзающего кристалла и осколков");
    private final ColorSetting fortniteColor = new ColorSetting("Цвет дрона", 0xFF2CEBFF, "Цвет голограммы и луча дрона (по умолч. голубой Fortnite)");

    private final SliderSetting butterflyAmount = new SliderSetting("Бабочки", 48, 15, 120, 1, "Количество вылетающих бабочек");
    private final SliderSetting butterflySize = new SliderSetting("Размер бабочек", 0.22, 0.08, 0.55, 0.01, "Размер крыльев бабочек");
    private final SliderSetting butterflySpeed = new SliderSetting("Скорость взлёта", 3.8, 1.0, 9.0, 0.2, "Начальная скорость разлёта бабочек");
    private final SliderSetting butterflyLifetime = new SliderSetting("Жизнь бабочек", 4.2, 1.5, 8.0, 0.1, "Длительность полёта бабочек (сек)");
    private final BooleanSetting butterflyTrails = new BooleanSetting("Пыльца", true, "Искрящийся шлейф пыльцы за крыльями бабочек");
    private final BooleanSetting butterflyRainbow = new BooleanSetting("Разноцветные", false, "Радужные переливы крыльев каждой бабочки");

    private final List<Ascension> ascensions = new ArrayList<>();
    private final Map<Entity, Long> hiddenOriginals = new IdentityHashMap<>();
    private final egg.client.render.world.MamaBirdRenderer birds = new egg.client.render.world.MamaBirdRenderer();
    private final KillModelPass killModel = new KillModelPass();
    private final IceFreezeKillRenderer iceFreeze = new IceFreezeKillRenderer(killModel);
    private final AshKillRenderer ash = new AshKillRenderer(killModel);
    private final LotusKillRenderer lotus = new LotusKillRenderer(killModel);
    private final ShahedKillRenderer shahed = new ShahedKillRenderer();
    private final CrystalImpaleKillRenderer crystalImpale = new CrystalImpaleKillRenderer();
    private final FortniteDroneKillRenderer fortniteDrone = new FortniteDroneKillRenderer(killModel);
    private final WorldEchoRenderer worldEchoRenderer = new WorldEchoRenderer();
    private final List<ButterflySwarmInstance> butterflySwarms = new ArrayList<>();
    private final Map<Integer, Long> recentAttacks = new ConcurrentHashMap<>();
    private final Map<Integer, TrackedVictim> victimsById = new ConcurrentHashMap<>();

    private final Map<String, TrackedVictim> victimsByName = new ConcurrentHashMap<>();
    private final Set<Integer> deadEntities = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Random random = new Random();
    private long lastFrameNanos = 0L;

    public KillEffect() {
        super("KillEffect", "Воспроизводит визуальный эффект на месте гибели игрока", Category.ESP);
        instance = this;

        butterflyAmount.setVisible(() -> "Бабочки".equals(mode.get()));
        butterflySize.setVisible(() -> "Бабочки".equals(mode.get()));
        butterflySpeed.setVisible(() -> "Бабочки".equals(mode.get()));
        butterflyLifetime.setVisible(() -> "Бабочки".equals(mode.get()));
        butterflyTrails.setVisible(() -> "Бабочки".equals(mode.get()));
        butterflyRainbow.setVisible(() -> "Бабочки".equals(mode.get()));

        syncColor.setVisible(() -> !mode.is(MAMA_BIRD) && !mode.is(SHAHED) && !isMaterialEffect());
        color.setVisible(() -> !mode.is(MAMA_BIRD) && !mode.is(SHAHED) && !mode.is(CRYSTAL_IMPALE) && !mode.is(FORTNITE) && !isMaterialEffect() && !syncColor.isEnabled());
        shahedFireColor.setVisible(() -> mode.is(SHAHED) || mode.is(ASH));
        crystalColor.setVisible(() -> mode.is(CRYSTAL_IMPALE) && !syncColor.isEnabled());
        fortniteColor.setVisible(() -> mode.is(FORTNITE) && !syncColor.isEnabled());

        addSettings(mode, onlyTarget, onlyPlayers, sound, worldEcho, syncColor, color, shahedFireColor, crystalColor, fortniteColor,
                butterflyAmount, butterflySize, butterflySpeed, butterflyLifetime, butterflyTrails, butterflyRainbow);
    }

    public static KillEffect getInstance() {
        return instance;
    }

    private static final class TrackedVictim {
        private final int id;
        private final String name;
        private Vec3 lastPos;
        private double height;
        private double width;
        private long lastAttackTime;
        private EntityRenderState ascensionModel;

        private TrackedVictim(Entity entity) {
            id = entity.getId();
            name = entity.getName().getString();
            update(entity);
        }

        private void update(Entity entity) {
            lastPos = entity.position();
            height = entity.getBbHeight();
            width = entity.getBbWidth();
        }
    }

    public void onAttack(Entity target) {
        if (!isEnabled() || target == null || EntityUtil.isNakedInvisible(target)) return;
        long now = System.currentTimeMillis();
        recentAttacks.put(target.getId(), now);

        TrackedVictim v = victimsById.computeIfAbsent(target.getId(), id -> new TrackedVictim(target));
        v.lastAttackTime = now;
        v.update(target);
        if (ASCENSION.equals(mode.get()) || SHAHED.equals(mode.get()) || CRYSTAL_IMPALE.equals(mode.get()) || FORTNITE.equals(mode.get()) || mode.is(LOTUS) || isMaterialEffect()) v.ascensionModel = captureAscensionModel(target);
        if (v.name != null && !v.name.isEmpty()) {
            victimsByName.put(v.name.toLowerCase(), v);
        }
    }

    public void onEntityDeath(Entity entity) {
        if (!isEnabled() || entity == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || entity == mc.player) return;

        if (onlyPlayers.isEnabled() && !(entity instanceof Player)) {
            return;
        }

        int entityId = entity.getId();
        if (onlyTarget.isEnabled()) {
            Long lastAttack = recentAttacks.get(entityId);
            if (lastAttack == null || (System.currentTimeMillis() - lastAttack) > 6000L) {
                return;
            }
        }

        if (deadEntities.add(entityId)) {
            recentAttacks.remove(entityId);
            victimsById.remove(entityId);
            triggerWorldEcho(entity.position());
            String curMode = mode.get();
            if ("Бабочки".equals(curMode)) {
                spawnButterflySwarm(entity);
            } else if (MAMA_BIRD.equals(curMode)) {
                birds.spawn(mc,entity.position(),sound.isEnabled());
                hiddenOriginals.put(entity,System.nanoTime());
            } else if (LOTUS.equals(curMode)) {
                if (spawnLotus(entity.position(), entity.getBbHeight(), captureAscensionModel(entity))) hiddenOriginals.put(entity, System.nanoTime());
            } else if (ASCENSION.equals(curMode)) {
                EntityRenderState model = captureAscensionModel(entity);
                hiddenOriginals.put(entity, System.nanoTime());
                spawnAscension(entity.getX(), entity.getY(), entity.getZ(), model);
            } else if (SHAHED.equals(curMode)) {
                EntityRenderState model = captureAscensionModel(entity);
                spawnShahed(entity, entity.position(), model);
            } else if (CRYSTAL_IMPALE.equals(curMode)) {
                EntityRenderState model = captureAscensionModel(entity);
                spawnCrystalImpale(entity, entity.position(), entity.getBbHeight(), entity.getBbWidth(), model);
            } else if (isMaterialEffect()) {
                EntityRenderState model = captureAscensionModel(entity);
                spawnMaterialEffect(entity, entity.position(), entity.getBbHeight(), entity.getBbWidth(), model);
            } else if (FORTNITE.equals(curMode)) {
                EntityRenderState model = captureAscensionModel(entity);
                spawnFortniteDrone(entity, entity.position(), entity.getBbHeight(), entity.getBbWidth(), model);
            }
        }
    }

    public void onEntitiesDestroy(IntList entityIds) {
        if (!isEnabled() || entityIds == null || entityIds.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

        long now = System.currentTimeMillis();
        for (int i = 0; i < entityIds.size(); i++) {
            int id = entityIds.getInt(i);
            if (id == mc.player.getId()) continue;

            Entity entity = mc.level.getEntity(id);
            TrackedVictim v = victimsById.get(id);

            if (onlyTarget.isEnabled()) {
                if (v == null || (now - v.lastAttackTime) > 5500L) {
                    continue;
                }
            } else if (entity != null && onlyPlayers.isEnabled() && !(entity instanceof Player)) {
                continue;
            }

            Vec3 deathPos = null;
            double height = 1.8;
            double width = 0.6;

            if (entity != null) {
                deathPos = new Vec3(entity.getX(), entity.getY(), entity.getZ());
                height = entity.getBbHeight();
                width = entity.getBbWidth();
            } else if (v != null) {
                deathPos = v.lastPos;
                height = v.height;
                width = v.width;
            }

            if (deathPos != null) {
                double distSq = deathPos.distanceToSqr(mc.player.getX(), mc.player.getY(), mc.player.getZ());
                if (distSq <= 256.0) {
                    if (deadEntities.add(id)) {
                        EntityRenderState model = (ASCENSION.equals(mode.get()) || SHAHED.equals(mode.get()) || CRYSTAL_IMPALE.equals(mode.get()) || FORTNITE.equals(mode.get()) || mode.is(LOTUS) || isMaterialEffect()) && entity != null
                                ? captureAscensionModel(entity) : v != null ? v.ascensionModel : null;
                        triggerEffectAt(deathPos.x, deathPos.y, deathPos.z, height, width, model);
                        recentAttacks.remove(id);
                        victimsById.remove(id);
                    }
                }
            }
        }
    }

    public void onChatMessage(String rawText) {
        if (!isEnabled() || rawText == null || rawText.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        String lower = rawText.toLowerCase();
        boolean hasKillKeyword = lower.contains("убил")
                || lower.contains("убита")
                || lower.contains("убит")
                || lower.contains("погиб")
                || lower.contains("казнен")
                || lower.contains("зарубил")
                || lower.contains("пал")
                || lower.contains("смерть")
                || lower.contains("killed")
                || lower.contains("slain")
                || lower.contains("shot")
                || lower.contains("eliminated")
                || lower.contains("was killed by");

        if (!hasKillKeyword) return;

        long now = System.currentTimeMillis();
        for (Map.Entry<String, TrackedVictim> entry : victimsByName.entrySet()) {
            String victimName = entry.getKey();
            if (victimName.length() >= 3 && lower.contains(victimName)) {
                TrackedVictim v = entry.getValue();
                if ((now - v.lastAttackTime) <= 8000L) {
                    if (deadEntities.add(v.id)) {
                        if (v.lastPos != null && v.lastPos.distanceToSqr(mc.player.getX(), mc.player.getY(), mc.player.getZ()) <= 576.0) {
                            Entity victim = mc.level == null ? null : mc.level.getEntity(v.id);
                            if (mode.is(LOTUS)) {
                                triggerWorldEcho(v.lastPos);
                                EntityRenderState model = victim != null ? captureAscensionModel(victim) : v.ascensionModel;
                                if (spawnLotus(v.lastPos, v.height, model) && victim != null) {
                                    hiddenOriginals.put(victim, System.nanoTime());
                                }
                            } else if (isMaterialEffect()) {
                                triggerWorldEcho(v.lastPos);
                                EntityRenderState model = v.ascensionModel;
                                if (model == null && victim != null) model = captureAscensionModel(victim);
                                spawnMaterialEffect(victim, v.lastPos, v.height, v.width, model);
                            } else {
                                triggerEffectAt(v.lastPos.x, v.lastPos.y, v.lastPos.z, v.height, v.width, v.ascensionModel);
                            }
                        }
                        recentAttacks.remove(v.id);
                        victimsById.remove(v.id);
                        break;
                    }
                }
            }
        }
    }

    private void triggerWorldEcho(Vec3 pos) {
        if (worldEcho.isEnabled() && mc.level != null && pos != null) {
            worldEchoRenderer.spawn(mc.level, pos.add(0.0, 0.08, 0.0));
        }
    }

    private int resolveWorldEchoColor() {
        if (syncColor.isEnabled()) return Theme.getAccent();
        String cur = mode.get();
        if (FORTNITE.equals(cur)) return fortniteColor.get();
        if (CRYSTAL_IMPALE.equals(cur)) return crystalColor.get();
        if (SHAHED.equals(cur) || ASH.equals(cur)) return shahedFireColor.get();
        if (ICE.equals(cur)) return 0xFF7CE8FF;
        return color.get();
    }

    private void triggerEffectAt(double bx, double by, double bz, double height, double width,
                                 EntityRenderState model) {
        triggerWorldEcho(new Vec3(bx, by, bz));
        String curMode = mode.get();
        if ("Бабочки".equals(curMode)) {
            spawnButterflySwarmAt(bx, by, bz, height);
        } else if (MAMA_BIRD.equals(curMode)) {
            birds.spawn(mc,new Vec3(bx,by,bz),sound.isEnabled());
        } else if (LOTUS.equals(curMode)) {
            spawnLotus(new Vec3(bx, by, bz), height, model);
        } else if (ASCENSION.equals(curMode)) {
            spawnAscension(bx, by, bz, model);
        } else if (SHAHED.equals(curMode)) {
            spawnShahed(null, new Vec3(bx, by, bz), model);
        } else if (CRYSTAL_IMPALE.equals(curMode)) {
            spawnCrystalImpale(null, new Vec3(bx, by, bz), height, width, model);
        } else if (isMaterialEffect()) {
            spawnMaterialEffect(null, new Vec3(bx, by, bz), height, width, model);
        } else if (FORTNITE.equals(curMode)) {
            spawnFortniteDrone(null, new Vec3(bx, by, bz), height, width, model);
        }
    }

    private void spawnShahed(Entity entity, Vec3 position, EntityRenderState model) {
        if (shahed.spawn(mc, position, model, sound.isEnabled(), shahedFireColor.get()) && entity != null) {
            hiddenOriginals.put(entity, System.nanoTime());
        }
    }

    private boolean spawnLotus(Vec3 position, double height, EntityRenderState model) {
        return lotus.spawn(mc, position, height, model, syncColor.isEnabled() ? Theme.getAccent() : color.get(), sound.isEnabled());
    }

    private void spawnCrystalImpale(Entity entity, Vec3 position, double height, double width, EntityRenderState model) {
        int col = syncColor.isEnabled() ? Theme.getAccent() : crystalColor.get();
        if (crystalImpale.spawn(mc, entity, position, height, width, model, sound.isEnabled(), col) && entity != null) {
            hiddenOriginals.put(entity, System.nanoTime());
        }
    }

    private void spawnFortniteDrone(Entity entity, Vec3 position, double height, double width, EntityRenderState model) {
        int col = syncColor.isEnabled() ? Theme.getAccent() : fortniteColor.get();
        if (fortniteDrone.spawn(mc, position, height, width, model, sound.isEnabled(), col) && entity != null) {
            hiddenOriginals.put(entity, System.nanoTime());
        }
    }

    private boolean isMaterialEffect() {
        return mode.is(ICE) || mode.is(ASH);
    }

    private void spawnMaterialEffect(Entity entity, Vec3 position, double height, double width, EntityRenderState model) {
        boolean spawned = mode.is(ASH)
                ? ash.spawn(mc, position, height, width, model, sound.isEnabled(), shahedFireColor.get())
                : iceFreeze.spawn(mc, position, height, width, model, sound.isEnabled());
        if (spawned && entity != null) {
            hiddenOriginals.put(entity, System.nanoTime());
        }
    }

    public boolean shouldHideOriginal(Entity entity) {
        if (!isEnabled() || (!mode.is(MAMA_BIRD) && !mode.is(LOTUS) && !mode.is(ASCENSION) && !mode.is(SHAHED) && !mode.is(CRYSTAL_IMPALE) && !mode.is(FORTNITE) && !isMaterialEffect())) return false;
        if (!(entity instanceof LivingEntity living) || !living.isDeadOrDying()) return false;
        if (!hiddenOriginals.containsKey(entity)) {
            onEntityDeath(entity);
        }
        return hiddenOriginals.containsKey(entity);
    }

    private EntityRenderState captureAscensionModel(Entity entity) {
        EntityRenderState state = mc.getEntityRenderDispatcher().extractEntity(entity, 1.0f);
        state.nameTag = null;
        state.outlineColor = EntityRenderState.NO_OUTLINE;
        state.shadowPieces.clear();
        state.shadowRadius = 0;
        state.leashStates = null;
        state.displayFireAnimation = false;
        if (state instanceof LivingEntityRenderState living) {
            living.deathTime = 0;
            living.hasRedOverlay = false;
            living.walkAnimationSpeed = 0;
            living.isUpsideDown = false;
            living.isAutoSpinAttack = false;
            living.pose = Pose.STANDING;
            living.bedOrientation = null;
            living.xRot = 0;
        }
        if (state instanceof HumanoidRenderState biped) {
            biped.swimAmount = 0;
            biped.isFallFlying = false;
            biped.isVisuallySwimming = false;
            biped.isCrouching = false;
            biped.isPassenger = false;
        }
        if (state instanceof AvatarRenderState player) {
            player.fallFlyingTimeInTicks = 0;
            player.shouldApplyFlyingYRot = false;
        }
        return state;
    }

    private void spawnAscension(double x, double y, double z, EntityRenderState model) {
        if (mc.level == null || model == null) return;
        if (ascensions.size() >= 8) ascensions.removeFirst();
        ascensions.add(new Ascension(mc.level, new Vec3(x, y, z), System.nanoTime(),
                model,
                syncColor.isEnabled() ? Theme.getAccent() : color.get()));
        if (sound.isEnabled()) {
            mc.level.playLocalSound(x, y, z, SoundEvents.AMETHYST_BLOCK_CHIME,
                    SoundSource.PLAYERS, 0.5f, 1.35f, false);
        }
    }

    public static boolean isRenderingAscension(EntityRenderState state) {
        return instance != null && instance.renderingAscension == state;
    }

    public static boolean isRenderingKillModel(EntityRenderState state) {
        return instance != null && instance.killModel.isRendering(state);
    }

    public static boolean isRenderingShahed(EntityRenderState state) {
        return instance != null && instance.shahed.isRendering(state);
    }

    public static boolean isRenderingCrystalImpale(EntityRenderState state) {
        return instance != null && instance.crystalImpale.isRendering(state);
    }

    public static boolean isRenderingFortnite(EntityRenderState state) {
        return instance != null && instance.fortniteDrone.isRendering(state);
    }

    public static void applyShahedPose(HumanoidRenderState state, HumanoidModel<?> model) {
        if (instance != null) {
            instance.shahed.applyPose(state, model);
        }
    }

    public static void applyCrystalPose(HumanoidRenderState state, HumanoidModel<?> model) {
        if (instance != null) {
            instance.crystalImpale.applyPose(state, model);
        }
    }

    public static void applyFortnitePose(HumanoidRenderState state, HumanoidModel<?> model) {
        if (instance != null) {
            instance.fortniteDrone.applyPose(state, model);
        }
    }

    public static boolean isRenderingLotus(EntityRenderState state) {
        return instance != null && instance.lotus.isRendering(state);
    }

    public static void applyLotusPose(HumanoidRenderState state, HumanoidModel<?> model) {
        if (instance != null) instance.lotus.applyPose(state, model);
    }

    public static boolean isRenderingUpright(EntityRenderState state) {
        return instance != null && (instance.renderingAscension == state || instance.lotus.isRendering(state) || instance.killModel.isRendering(state)
                || instance.shahed.isRendering(state) || instance.crystalImpale.isRendering(state));
    }

    public void queueModels(PoseStack matrices, SubmitNodeCollector queue, CameraRenderState camera) {
        if (!isEnabled()) return;
        lotus.queueFallback(mc, matrices, queue, camera);
        shahed.queueModels(mc, matrices, queue, camera);
        crystalImpale.queueModels(mc, matrices, queue, camera);
        long now = System.nanoTime();
        ascensions.removeIf(effect -> effect.world() != mc.level || now - effect.started() >= ASCENSION_DURATION);
        if (ascensions.isEmpty()) return;

        EntityRenderDispatcher manager = mc.getEntityRenderDispatcher();
        for (Ascension effect : ascensions) {
            float time = Math.clamp((now - effect.started()) / (float) ASCENSION_DURATION, 0, 1);
            Vec3 offset = effect.position().add(0, 0.12 + 6.5 * time * time, 0).subtract(camera.pos);
            float end = Math.clamp((time - 0.78f) / 0.22f, 0, 1);
            float scale = 1 - end * end;
            EntityRenderState model = effect.model();
            matrices.pushPose();
            renderingAscension = model;
            try {
                matrices.translate(offset.x, offset.y, offset.z);
                matrices.scale(scale, scale, scale);
                manager.getRenderer(model).submit(model, matrices, queue, camera);
            } finally {
                renderingAscension = null;
                matrices.popPose();
            }
        }
    }

    private void renderAscensionHalos(WorldMeshBuffer consumers, Vec3 camera, long now) {
        VertexConsumer haloBuffer = consumers.getBuffer(RenderTypes.lightning());
        for (Ascension effect : ascensions) {
            float time = Math.clamp((now - effect.started()) / (float) ASCENSION_DURATION, 0, 1);
            float fade = Math.clamp(time / 0.18f, 0, 1) * Math.clamp((1 - time) / 0.42f, 0, 1);
            Vec3 center = effect.position().add(0, 0.12 + 6.5 * time * time + effect.model().boundingBoxHeight + 0.15, 0).subtract(camera);
            float radius = Math.clamp(effect.model().boundingBoxWidth * 0.55f, 0.18f, 0.6f);
            int tint = effect.color();
            int red = (tint >> 16) & 255;
            int green = (tint >> 8) & 255;
            int blue = tint & 255;
            int alpha = Math.round(155 * fade);
            emitFlatWaveRing(haloBuffer, (float) center.x, (float) center.y, (float) center.z,
                    new Vector3f(1, 0, 0), new Vector3f(0, 0, 1), radius * 0.88f, radius,
                    red, green, blue, alpha, red, green, blue, alpha, 28);
        }
    }

    private record Ascension(ClientLevel world, Vec3 position, long started, EntityRenderState model, int color) {}

    public void spawnButterflySwarm(Entity entity) {
        spawnButterflySwarmAt(entity.getX(), entity.getY(), entity.getZ(), entity.getBbHeight());
    }

    public void spawnButterflySwarmAt(double bx, double by, double bz, double height) {
        Minecraft mc = Minecraft.getInstance();
        int count = Math.clamp((int) butterflyAmount.get(), 10, 150);
        float baseSpeed = (float) butterflySpeed.get();
        float baseSize = (float) butterflySize.get();
        float baseLife = (float) butterflyLifetime.get();
        int baseColor = syncColor.isEnabled() ? Theme.getAccent() : color.get();
        boolean rainbow = butterflyRainbow.isEnabled();
        boolean trails = butterflyTrails.isEnabled();

        if (sound.isEnabled() && mc.level != null) {
            mc.level.playLocalSound(bx, by + height * 0.5, bz,
                    SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS,
                    1.4f, 1.25f, false);
            mc.level.playLocalSound(bx, by + height * 0.5, bz,
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS,
                    1.5f, 1.55f, false);
        }

        butterflySwarms.add(new ButterflySwarmInstance(
                bx, by, bz, height,
                count, baseSpeed, baseSize, baseLife,
                baseColor, rainbow, trails, random
        ));

        while (butterflySwarms.size() > 8) {
            butterflySwarms.remove(0);
        }
    }

    public void render(WorldMeshBuffer immediate, Vec3 camPos) {
        if (!isEnabled()) {
            ascensions.clear();
            hiddenOriginals.clear();
            clearMaterialEffects();
            if (!butterflySwarms.isEmpty()) butterflySwarms.clear();
            recentAttacks.clear();
            victimsById.clear();
            victimsByName.clear();
            deadEntities.clear();
            return;
        }

        Minecraft mc = Minecraft.getInstance();

        if (mc.level != null && mc.player != null) {
            long nowMs = System.currentTimeMillis();

            for (Entity e : mc.level.entitiesForRendering()) {
                if (e == mc.player) continue;
                if (onlyPlayers.isEnabled() && !(e instanceof Player)) continue;
                if (e instanceof LivingEntity living) {
                    if (living.getHealth() <= 0.0f || living.isDeadOrDying()) {
                        onEntityDeath(living);
                    }
                }
            }

            for (Iterator<Map.Entry<Integer, TrackedVictim>> it = victimsById.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<Integer, TrackedVictim> entry = it.next();
                int id = entry.getKey();
                TrackedVictim v = entry.getValue();

                if (nowMs - v.lastAttackTime > 10000L) {
                    it.remove();
                    continue;
                }

                Entity e = mc.level.getEntity(id);
                if (e != null) {
                    Vec3 currentPos = new Vec3(e.getX(), e.getY(), e.getZ());
                    if (v.lastPos != null && !deadEntities.contains(id)) {
                        double distSq = currentPos.distanceToSqr(v.lastPos);
                        long timeSinceAttack = nowMs - v.lastAttackTime;
                        double distToPlayerSq = v.lastPos.distanceToSqr(mc.player.getX(), mc.player.getY(), mc.player.getZ());
                        if (!isMaterialEffect() && distSq > 400.0 && timeSinceAttack <= 3500L && distToPlayerSq <= 144.0) {
                            if (deadEntities.add(id)) {
                                triggerEffectAt(v.lastPos.x, v.lastPos.y, v.lastPos.z, v.height, v.width, v.ascensionModel);
                                recentAttacks.remove(id);
                                it.remove();
                                continue;
                            }
                        }
                    }
                    v.update(e);
                }
            }

            if (deadEntities.size() > 200) {
                deadEntities.clear();
            }
        }

        long now = System.nanoTime();
        if (lastFrameNanos == 0L) {
            lastFrameNanos = now;
            return;
        }
        float dt = (float) ((now - lastFrameNanos) / 1_000_000_000.0);
        lastFrameNanos = now;
        if (dt > 0.05f) dt = 0.05f;

        Vector3f lightDir = new Vector3f(0.35f, 0.90f, 0.25f).normalize();

        hiddenOriginals.entrySet().removeIf(entry -> {
            Entity entity = entry.getKey();
            return entity.isRemoved() || entity.level() != mc.level
                    || (entity.isAlive() && now - entry.getValue() >= ASCENSION_DURATION);
        });
        if (!ascensions.isEmpty()) renderAscensionHalos(immediate, camPos, now);

        if (!butterflySwarms.isEmpty()) {
            VertexConsumer quadBuffer = immediate.getBuffer(RenderTypes.debugQuads());
            VertexConsumer lightBuffer = immediate.getBuffer(RenderTypes.lightning());
            renderButterflySwarms(quadBuffer, lightBuffer, camPos, lightDir, dt, mc);
        }
    }

    public void renderWorld3D(PoseStack matrices, Camera camera, float tickDelta, WorldMeshBuffer immediate, Vec3 camPos) {
        if (!isEnabled()) return;
        if (worldEcho.isEnabled()) {
            worldEchoRenderer.render(mc, camPos, resolveWorldEchoColor());
        } else {
            worldEchoRenderer.clear();
        }
        iceFreeze.render(matrices, camera, tickDelta, immediate, camPos, sound.isEnabled());
        ash.render(mc, matrices, camera, camPos, sound.isEnabled());
        shahed.renderWorld3D(mc, matrices, camera, immediate, camPos);
        crystalImpale.renderWorld3D(mc, matrices, camera, immediate, camPos, sound.isEnabled());
        fortniteDrone.render(mc, matrices, camera, immediate, camPos);
        lotus.render(mc, matrices, camera, immediate, camPos);
        if (mode.is(MAMA_BIRD)) birds.render(mc,camera,camPos,sound.isEnabled());
        else birds.clear(mc);
    }

    public void endRenderFrame() {
        worldEchoRenderer.endFrame();
        killModel.endFrame();
        ash.endFrame();
    }

    private void clearMaterialEffects() {
        iceFreeze.clear();
        ash.clear();
        shahed.clear();
        crystalImpale.clear();
        fortniteDrone.clear();
        lotus.clear();
        birds.clear(mc);
        worldEchoRenderer.clear();
        killModel.clear();
    }

    @Override
    public void onDisable() {
        ascensions.clear();
        hiddenOriginals.clear();
        clearMaterialEffects();
        butterflySwarms.clear();
        recentAttacks.clear();
        victimsById.clear();
        victimsByName.clear();
        deadEntities.clear();
    }

    private void renderButterflySwarms(VertexConsumer quadBuf, VertexConsumer lightBuf,
                                       Vec3 camPos, Vector3f lightDir, float dt, Minecraft mc) {
        butterflySwarms.removeIf(swarm -> !swarm.updateAndRender(quadBuf, lightBuf, camPos, lightDir, dt, mc));
    }

    private static void emitButterflyBody(VertexConsumer quadBuf, VertexConsumer lightBuf,
                                          float cx, float cy, float cz, Matrix4f mat,
                                          float scale, int color, float fade) {
        int bodyAlpha = (int) (240 * fade);
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;

        int darkR = Math.max(15, (int) (r * 0.25f));
        int darkG = Math.max(15, (int) (g * 0.25f));
        int darkB = Math.max(20, (int) (b * 0.25f));

        Vector3f pFront = new Vector3f(0.0f, 0.0f, 0.28f * scale);
        Vector3f pBack = new Vector3f(0.0f, 0.0f, -0.38f * scale);
        Vector3f pLeft = new Vector3f(-0.045f * scale, 0.0f, -0.05f * scale);
        Vector3f pRight = new Vector3f(0.045f * scale, 0.0f, -0.05f * scale);

        mat.transformPosition(pFront);
        mat.transformPosition(pBack);
        mat.transformPosition(pLeft);
        mat.transformPosition(pRight);

        quadBuf.addVertex(cx + pFront.x, cy + pFront.y, cz + pFront.z).setColor(darkR, darkG, darkB, bodyAlpha);
        quadBuf.addVertex(cx + pLeft.x, cy + pLeft.y, cz + pLeft.z).setColor(darkR, darkG, darkB, bodyAlpha);
        quadBuf.addVertex(cx + pBack.x, cy + pBack.y, cz + pBack.z).setColor(darkR, darkG, darkB, bodyAlpha);
        quadBuf.addVertex(cx + pRight.x, cy + pRight.y, cz + pRight.z).setColor(darkR, darkG, darkB, bodyAlpha);

        quadBuf.addVertex(cx + pFront.x, cy + pFront.y, cz + pFront.z).setColor(darkR, darkG, darkB, bodyAlpha);
        quadBuf.addVertex(cx + pRight.x, cy + pRight.y, cz + pRight.z).setColor(darkR, darkG, darkB, bodyAlpha);
        quadBuf.addVertex(cx + pBack.x, cy + pBack.y, cz + pBack.z).setColor(darkR, darkG, darkB, bodyAlpha);
        quadBuf.addVertex(cx + pLeft.x, cy + pLeft.y, cz + pLeft.z).setColor(darkR, darkG, darkB, bodyAlpha);

        int coreAlpha = (int) (180 * fade);
        lightBuf.addVertex(cx + pFront.x, cy + pFront.y, cz + pFront.z).setColor(r, g, b, coreAlpha);
        lightBuf.addVertex(cx + pLeft.x, cy + pLeft.y, cz + pLeft.z).setColor(r, g, b, coreAlpha);
        lightBuf.addVertex(cx + pBack.x, cy + pBack.y, cz + pBack.z).setColor(r, g, b, coreAlpha);
        lightBuf.addVertex(cx + pRight.x, cy + pRight.y, cz + pRight.z).setColor(r, g, b, coreAlpha);
    }

    private static void emitButterflyWings(VertexConsumer quadBuf, VertexConsumer lightBuf,
                                           float cx, float cy, float cz, Matrix4f mat,
                                           float scale, float wingAngle, int color, float fade,
                                           Vector3f lightDir) {
        int r = (color >> 16) & 0xFF;
        int g = (color >> 8) & 0xFF;
        int b = color & 0xFF;

        int innerR = Math.min(255, (int) (r * 0.75f + 85));
        int innerG = Math.min(255, (int) (g * 0.75f + 85));
        int innerB = Math.min(255, (int) (b * 0.75f + 85));

        int tipR = r;
        int tipG = g;
        int tipB = b;

        int edgeR = (int) (r * 0.85f);
        int edgeG = (int) (g * 0.85f);
        int edgeB = (int) (b * 0.85f);

        int qAlpha = (int) (215 * fade);
        int lAlpha = (int) (76 * fade);

        float cosW = (float) Math.cos(wingAngle);
        float sinW = (float) Math.sin(wingAngle);

        // Two lobes with a tapered tail and a pale spot at the apex.
        for(int side=-1;side<=1;side+=2) {
            float x=scale*side;
            boolean left=side<0;
            emitSingleWing(quadBuf,lightBuf,cx,cy,cz,mat,
                    0,.19f*scale,.82f*x,.61f*scale,.93f*x,.16f*scale,0,-.045f*scale,
                    cosW,sinW,left,innerR,innerG,innerB,255,245,255,tipR,tipG,tipB,qAlpha,lAlpha);
            emitSingleWing(quadBuf,lightBuf,cx,cy,cz,mat,
                    0,-.045f*scale,.93f*x,.16f*scale,.66f*x,-.12f*scale,0,-.10f*scale,
                    cosW,sinW,left,innerR,innerG,innerB,tipR,tipG,tipB,edgeR,edgeG,edgeB,qAlpha,lAlpha/2);
            emitSingleWing(quadBuf,lightBuf,cx,cy,cz,mat,
                    0,-.10f*scale,.60f*x,-.13f*scale,.52f*x,-.54f*scale,0,-.29f*scale,
                    cosW,sinW,left,innerR,innerG,innerB,tipR,tipG,tipB,edgeR,edgeG,edgeB,qAlpha,lAlpha/2);
            emitSingleWing(quadBuf,lightBuf,cx,cy,cz,mat,
                    .27f*x,-.42f*scale,.52f*x,-.54f*scale,.43f*x,-.78f*scale,.38f*x,-.55f*scale,
                    cosW,sinW,left,edgeR,edgeG,edgeB,tipR,tipG,tipB,255,238,255,qAlpha,lAlpha/2);
        }
    }

    private static void emitSingleWing(VertexConsumer quadBuf, VertexConsumer lightBuf,
                                       float cx, float cy, float cz, Matrix4f mat,
                                       float x0, float z0,
                                       float x1, float z1,
                                       float x2, float z2,
                                       float x3, float z3,
                                       float cosW, float sinW, boolean isLeft,
                                       int inR, int inG, int inB,
                                       int tipR, int tipG, int tipB,
                                       int edR, int edG, int edB,
                                       int qAlpha, int lAlpha) {
        Vector3f v0 = rotateWingVertex(x0, z0, cosW, sinW, isLeft);
        Vector3f v1 = rotateWingVertex(x1, z1, cosW, sinW, isLeft);
        Vector3f v2 = rotateWingVertex(x2, z2, cosW, sinW, isLeft);
        Vector3f v3 = rotateWingVertex(x3, z3, cosW, sinW, isLeft);

        mat.transformPosition(v0);
        mat.transformPosition(v1);
        mat.transformPosition(v2);
        mat.transformPosition(v3);

        quadBuf.addVertex(cx + v0.x, cy + v0.y, cz + v0.z).setColor(inR, inG, inB, qAlpha);
        quadBuf.addVertex(cx + v1.x, cy + v1.y, cz + v1.z).setColor(tipR, tipG, tipB, qAlpha);
        quadBuf.addVertex(cx + v2.x, cy + v2.y, cz + v2.z).setColor(edR, edG, edB, qAlpha);
        quadBuf.addVertex(cx + v3.x, cy + v3.y, cz + v3.z).setColor(inR, inG, inB, qAlpha);

        quadBuf.addVertex(cx + v3.x, cy + v3.y, cz + v3.z).setColor(inR, inG, inB, qAlpha);
        quadBuf.addVertex(cx + v2.x, cy + v2.y, cz + v2.z).setColor(edR, edG, edB, qAlpha);
        quadBuf.addVertex(cx + v1.x, cy + v1.y, cz + v1.z).setColor(tipR, tipG, tipB, qAlpha);
        quadBuf.addVertex(cx + v0.x, cy + v0.y, cz + v0.z).setColor(inR, inG, inB, qAlpha);

        lightBuf.addVertex(cx + v0.x, cy + v0.y, cz + v0.z).setColor(inR, inG, inB, lAlpha);
        lightBuf.addVertex(cx + v1.x, cy + v1.y, cz + v1.z).setColor(tipR, tipG, tipB, lAlpha);
        lightBuf.addVertex(cx + v2.x, cy + v2.y, cz + v2.z).setColor(edR, edG, edB, lAlpha);
        lightBuf.addVertex(cx + v3.x, cy + v3.y, cz + v3.z).setColor(inR, inG, inB, lAlpha);

        lightBuf.addVertex(cx + v3.x, cy + v3.y, cz + v3.z).setColor(inR, inG, inB, lAlpha);
        lightBuf.addVertex(cx + v2.x, cy + v2.y, cz + v2.z).setColor(edR, edG, edB, lAlpha);
        lightBuf.addVertex(cx + v1.x, cy + v1.y, cz + v1.z).setColor(tipR, tipG, tipB, lAlpha);
        lightBuf.addVertex(cx + v0.x, cy + v0.y, cz + v0.z).setColor(inR, inG, inB, lAlpha);
    }

    private static Vector3f rotateWingVertex(float lx, float lz, float cosW, float sinW, boolean isLeft) {
        float rx = lx * cosW;
        float ry = isLeft ? (-lx * sinW) : (lx * sinW);
        return new Vector3f(rx, ry, lz);
    }

    private static class ButterflySwarmInstance {
        final double originX, originY, originZ;
        final List<Butterfly> butterflies = new ArrayList<>();
        final List<ButterflyTrailParticle> trails = new ArrayList<>();
        final boolean enableTrails;

        ButterflySwarmInstance(double bx, double by, double bz, double height,
                               int count, float baseSpeed, float baseSize, float baseLife,
                               int baseColor, boolean rainbow, boolean enableTrails, Random rnd) {
            this.originX = bx;
            this.originY = by + height * 0.5;
            this.originZ = bz;
            this.enableTrails = enableTrails;

            Vec3 eye=Minecraft.getInstance().gameRenderer.mainCamera().position();
            double forward=Math.atan2(bz-eye.z,bx-eye.x);
            double right=forward+Math.PI*.5;
            for (int i = 0; i < count; i++) {
                int side=(i&1)==0 ? -1 : 1;
                double u=(i/2+.5)/Math.ceil(count*.5);
                double t=u*Math.PI;
                double lobe=.37+.76*Math.abs(Math.sin(t*2.0))+.24*Math.cos(t);
                double span=side*(.04+Math.sin(t)*lobe);
                double rise=Math.cos(t)*lobe*.65;
                double depth=(rnd.nextDouble()-.5)*.17;
                double sx=bx+Math.cos(right)*span+Math.cos(forward)*depth;
                double sz=bz+Math.sin(right)*span+Math.sin(forward)*depth;
                double sy=originY+rise+.12;
                double angle=right+(side<0?Math.PI:0)+(rnd.nextDouble()-.5)*2.1;
                double hSpd=baseSpeed*(.24+.38*rnd.nextDouble());
                double vx=Math.cos(angle)*hSpd;
                double vz=Math.sin(angle)*hSpd;
                double vy=(.97+rnd.nextDouble()*1.65)*(baseSpeed/3.8);
                float bSize=baseSize*(.56f+.43f*rnd.nextFloat());
                float bLife = baseLife * (0.80f + 0.45f * rnd.nextFloat());
                float flapSpd = 16.0f + rnd.nextFloat() * 10.0f;
                float flapPhase = rnd.nextFloat() * 6.28f;
                float wanderOff = rnd.nextFloat() * 100.0f;
                float spiralDir = side;

                int bColor;
                if (rainbow) {
                    bColor = BUTTERFLY_PALETTE[rnd.nextInt(BUTTERFLY_PALETTE.length)];
                } else {
                    float factor = 0.88f + 0.24f * rnd.nextFloat();
                    int r = Math.clamp((int) (((baseColor >> 16) & 0xFF) * factor), 0, 255);
                    int g = Math.clamp((int) (((baseColor >> 8) & 0xFF) * factor), 0, 255);
                    int b = Math.clamp((int) ((baseColor & 0xFF) * factor), 0, 255);
                    bColor = (0xFF << 24) | (r << 16) | (g << 8) | b;
                }

                butterflies.add(new Butterfly(
                        sx, sy, sz, vx, vy, vz,
                        bSize, bLife, flapSpd, flapPhase,
                        wanderOff, spiralDir, bColor, (float)(.44+.32*u), bx, originY, bz
                ));
            }

            if (enableTrails) {
                for (int i = 0; i < 24; i++) {
                    double px = bx + (rnd.nextDouble() - 0.5) * 0.6;
                    double py = by + rnd.nextDouble() * height;
                    double pz = bz + (rnd.nextDouble() - 0.5) * 0.6;
                    double vx = (rnd.nextDouble() - 0.5) * 2.5;
                    double vy = 1.0 + rnd.nextDouble() * 2.5;
                    double vz = (rnd.nextDouble() - 0.5) * 2.5;
                    int sparkCol = rainbow ? BUTTERFLY_PALETTE[rnd.nextInt(BUTTERFLY_PALETTE.length)] : baseColor;
                    trails.add(new ButterflyTrailParticle(px, py, pz, vx, vy, vz, 0.05f + rnd.nextFloat() * 0.06f, 1.2f + rnd.nextFloat() * 0.8f, sparkCol));
                }
            }
        }

        boolean updateAndRender(VertexConsumer quadBuf, VertexConsumer lightBuf,
                                Vec3 camPos, Vector3f lightDir, float dt, Minecraft mc) {
            Iterator<Butterfly> itB = butterflies.iterator();
            while (itB.hasNext()) {
                Butterfly b = itB.next();
                b.age += dt;
                if (b.age >= b.life) {
                    itB.remove();
                    continue;
                }

                b.update(dt, originX, originZ);

                if (enableTrails && b.age>b.release) {
                    b.trailTimer += dt;
                    if (b.trailTimer >= 0.045f) {
                        b.trailTimer = 0.0f;
                        if (trails.size() < 300) {
                            float sSize = b.size * 0.28f;
                            trails.add(new ButterflyTrailParticle(
                                    b.x, b.y, b.z,
                                    b.vx * 0.15 + (Math.random() - 0.5) * 0.3,
                                    b.vy * 0.15 - 0.15,
                                    b.vz * 0.15 + (Math.random() - 0.5) * 0.3,
                                    sSize, 0.75f, b.color
                            ));
                        }
                    }
                }

                b.render(quadBuf, lightBuf, camPos, lightDir);
            }

            Iterator<ButterflyTrailParticle> itT = trails.iterator();
            while (itT.hasNext()) {
                ButterflyTrailParticle t = itT.next();
                t.age += dt;
                if (t.age >= t.life) {
                    itT.remove();
                    continue;
                }
                t.vy -= 0.65 * dt;
                t.x += t.vx * dt;
                t.y += t.vy * dt;
                t.z += t.vz * dt;
                t.render(lightBuf, camPos);
            }

            return !butterflies.isEmpty() || !trails.isEmpty();
        }
    }

    private static class Butterfly {
        double x, y, z;
        double vx, vy, vz;
        float yaw, pitch, roll;
        final float size;
        final float life;
        final float flapSpeed;
        final float flapPhase;
        final float wanderOffset;
        final float spiralDir;
        final int color;
        float age = 0.0f;
        float trailTimer = 0.0f;
        final double wingX,wingY,wingZ,centerY;
        final float release;

        Butterfly(double x, double y, double z,
                  double vx, double vy, double vz,
                  float size, float life,
                  float flapSpeed, float flapPhase,
                  float wanderOffset, float spiralDir, int color, float release, double bx, double by, double bz) {
            this.release=release;
            wingX=x-bx; wingY=y-by; wingZ=z-bz; centerY=by;
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.size = size;
            this.life = life;
            this.flapSpeed = flapSpeed;
            this.flapPhase = flapPhase;
            this.wanderOffset = wanderOffset;
            this.spiralDir = spiralDir;
            this.color = color;
            this.yaw = (float) Math.toDegrees(Math.atan2(vx, vz));
            this.pitch = (float) Math.toDegrees(-Math.atan2(vy, Math.max(0.1, Math.sqrt(vx * vx + vz * vz))));
            this.roll = 0.0f;
        }

        void update(float dt, double originX, double originZ) {
            float flap = (float) Math.sin((age + flapPhase) * flapSpeed);
            if(age<=release){
                float p=Math.min(1,age/.32f);
                float bloom=.08f+.92f*p*p*(3-2*p);
                x=originX+wingX*bloom;
                z=originZ+wingZ*bloom;
                y=centerY+wingY*bloom+.18*age;
                pitch=-57+flap*8;
                roll=spiralDir*12;
                return;
            }
            float lift = flap > 0.0f ? 1.85f : 0.66f;
            vy += (lift - 1.15f) * dt;

            double dx = x - originX;
            double dz = z - originZ;
            double dist = Math.sqrt(dx * dx + dz * dz);
            if (dist > 0.01) {
                double swirl = (.52+1.6*Math.exp(-(age-release)*1.7))*spiralDir;
                vx += (-dz / dist) * swirl * dt;
                vz += (dx / dist) * swirl * dt;
            }

            float wanderTime = age * 2.2f + wanderOffset;
            vx += Math.cos(wanderTime) * 1.6f * dt;
            vz += Math.sin(wanderTime * 1.25f) * 1.6f * dt;

            float drag = (float) Math.exp(-0.75f * dt);
            vx *= drag;
            vz *= drag;

            float liftOff=Math.clamp((age-release)/.16f,0f,1f);
            liftOff=liftOff*liftOff*(3-2*liftOff);
            x += vx * dt * liftOff;
            y += (.18+(vy-.18)*liftOff) * dt;
            z += vz * dt * liftOff;

            double hSpeed = Math.sqrt(vx * vx + vz * vz);
            float targetYaw = (float) Math.toDegrees(Math.atan2(vx, vz));
            float targetPitch = (float) Math.toDegrees(-Math.atan2(vy, Math.max(0.1, hSpeed)));

            yaw = Mth.rotLerp(Math.min(1.0f, dt * 8.0f), yaw, targetYaw);
            pitch = Mth.rotLerp(Math.min(1.0f, dt * 8.0f), pitch, targetPitch);
            roll = Mth.rotLerp(1-(float)Math.exp(-dt*12),roll,flap*12+spiralDir*9);
        }

        void render(VertexConsumer quadBuf, VertexConsumer lightBuf, Vec3 camPos, Vector3f lightDir) {
            float progress = age / life;
            float fade = 1.0f;
            if (age < .21f) {
                fade = Math.min(1f,age/.21f);
            } else if (progress > 0.65f) {
                fade = (1.0f - progress) / 0.35f;
            }
            if (fade <= 0.01f) return;

            float currentScale = size * (.55f+.45f*Math.clamp((age-release+.1f)*3,0,1))*fade;
            float flap = (float) Math.sin((age + flapPhase) * flapSpeed);
            float wingAngle = .32f + flap * .84f;

            Matrix4f mat = new Matrix4f()
                    .rotateY((float) Math.toRadians(yaw))
                    .rotateX((float) Math.toRadians(pitch))
                    .rotateZ((float) Math.toRadians(roll));

            float cx = (float) (x - camPos.x);
            float cy = (float) (y - camPos.y);
            float cz = (float) (z - camPos.z);

            emitButterflyBody(quadBuf, lightBuf, cx, cy, cz, mat, currentScale, color, fade);
            emitButterflyWings(quadBuf, lightBuf, cx, cy, cz, mat, currentScale, wingAngle, color, fade, lightDir);
        }
    }

    private static class ButterflyTrailParticle {
        double x, y, z;
        double vx, vy, vz;
        final float size;
        final float life;
        final int color;
        float age = 0.0f;

        ButterflyTrailParticle(double x, double y, double z,
                               double vx, double vy, double vz,
                               float size, float life, int color) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.size = size;
            this.life = life;
            this.color = color;
        }

        void render(VertexConsumer lightBuf, Vec3 camPos) {
            float progress = age / life;
            float sparkle = (1.0f - progress) * (0.6f + 0.4f * (float) Math.sin(age * 18.0f));
            int alpha = (int) (235 * sparkle);
            if (alpha <= 2) return;

            float px = (float) (x - camPos.x);
            float py = (float) (y - camPos.y);
            float pz = (float) (z - camPos.z);
            float s = size * (0.8f + 0.4f * (1.0f - progress));

            int r = (color >> 16) & 0xFF;
            int g = (color >> 8) & 0xFF;
            int b = color & 0xFF;

            lightBuf.addVertex(px - s, py, pz).setColor(r, g, b, 0);
            lightBuf.addVertex(px, py + s, pz).setColor(255, 255, 255, alpha);
            lightBuf.addVertex(px + s, py, pz).setColor(r, g, b, 0);
            lightBuf.addVertex(px, py - s, pz).setColor(255, 255, 255, alpha);
        }
    }

    private void emitFlatWaveRing(VertexConsumer lightBuf, float px, float py, float pz,
                                  Vector3f u, Vector3f v, float innerR, float outerR,
                                  int inR, int inG, int inB, int inA,
                                  int outR, int outG, int outB, int outA, int segs) {
        for (int i = 0; i < segs; i++) {
            float a0 = (float) (i * 2.0 * Math.PI / segs);
            float a1 = (float) ((i + 1) * 2.0 * Math.PI / segs);

            float c0 = (float) Math.cos(a0); float s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1); float s1 = (float) Math.sin(a1);

            float d0x = u.x * c0 + v.x * s0; float d0y = u.y * c0 + v.y * s0; float d0z = u.z * c0 + v.z * s0;
            float d1x = u.x * c1 + v.x * s1; float d1y = u.y * c1 + v.y * s1; float d1z = u.z * c1 + v.z * s1;

            lightBuf.addVertex(px + d0x * innerR, py + d0y * innerR, pz + d0z * innerR).setColor(inR, inG, inB, inA);
            lightBuf.addVertex(px + d1x * innerR, py + d1y * innerR, pz + d1z * innerR).setColor(inR, inG, inB, inA);
            lightBuf.addVertex(px + d1x * outerR, py + d1y * outerR, pz + d1z * outerR).setColor(outR, outG, outB, outA);
            lightBuf.addVertex(px + d0x * outerR, py + d0y * outerR, pz + d0z * outerR).setColor(outR, outG, outB, outA);
        }
    }

}
