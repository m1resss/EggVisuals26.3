package egg.client.module.misc;

import com.mojang.authlib.GameProfile;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.ModuleManager;
import egg.client.module.render.DamageNumbers;
import egg.client.module.render.HitParticles;
import egg.client.module.render.KillEffect;
import egg.client.module.render.TotemPop;
import egg.client.module.setting.BooleanSetting;
import java.util.Random;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

public class FakePlayer extends Module {
    private static final float MAX_HP = 20.0f;
    private static final float HIT_DAMAGE = 2.0f;
    private static final long HIT_COOLDOWN_MS = 140L;
    private static final long RESPAWN_DELAY_MS = 1200L;

    private static int nextFakeEntityId = -133701;
    private static FakePlayer instance;

    private final BooleanSetting copyArmor = new BooleanSetting("Копировать броню", true,
            "Копировать вашу надетую броню на фейк-игрока");
    private final BooleanSetting copyItems = new BooleanSetting("Копировать оружие", true,
            "Копировать предмет из вашей основной руки");
    private final BooleanSetting infiniteTotems = new BooleanSetting("Бесконечные тотемы", true,
            "При 0 ХП прокает тотем и восстанавливает 20 ХП");
    private final BooleanSetting autoRespawn = new BooleanSetting("Авто-респавн", true,
            "Переспавнить фейк-игрока после смерти, если тотемы выключены")
            .setVisible(() -> !infiniteTotems.isEnabled());
    private final BooleanSetting hitRecoil = new BooleanSetting("Реакция на удар", true,
            "Анимация получения урона и вспышка при каждом ударе");

    private final Random random = new Random();
    private DummyPlayer fakeEntity;
    private ClientLevel spawnedWorld;
    private Vec3 spawnPos = Vec3.ZERO;
    private float spawnYaw;
    private float spawnPitch;
    private long lastHitMs;
    private long pendingRespawnAtMs;
    private int popCount;

    public FakePlayer() {
        super("FakePlayer", "Спавнит манекен игрока для теста критов, звуков, тотемов и киллэффектов", Category.MISC);
        instance = this;
        addSettings(copyArmor, copyItems, infiniteTotems, autoRespawn, hitRecoil);
    }

    public static FakePlayer getInstance() {
        return instance;
    }

    public static boolean isSingleplayerWorld() {
        Minecraft client = Minecraft.getInstance();
        return client != null && client.level != null && client.isLocalServer();
    }

    @Override
    public boolean isBlocked() {
        return super.isBlocked() || !isSingleplayerWorld();
    }

    @Override
    public void setEnabled(boolean enabled) {
        if (enabled && !isSingleplayerWorld()) {
            if (isEnabled()) {
                super.setEnabled(false);
            }
            return;
        }
        super.setEnabled(enabled);
    }

    public boolean isFakeEntity(Entity entity) {
        return isEnabled() && isSingleplayerWorld() && fakeEntity != null && entity == fakeEntity;
    }

    @Override
    public void onEnable() {
        if (!isSingleplayerWorld()) {
            super.setEnabled(false);
            return;
        }
        popCount = 0;
        pendingRespawnAtMs = 0L;
        lastHitMs = 0L;
        spawnFake();
    }

    @Override
    public void onDisable() {
        pendingRespawnAtMs = 0L;
        removeFake();
    }

    @Override
    public void onTick(Minecraft client) {
        if (!isSingleplayerWorld()) {
            removeFake();
            setEnabled(false);
            return;
        }
        if (client == null || client.level == null || client.player == null) {
            fakeEntity = null;
            spawnedWorld = null;
            return;
        }

        if (spawnedWorld != null && spawnedWorld != client.level) {
            fakeEntity = null;
            spawnedWorld = null;
            if (pendingRespawnAtMs == 0L) {
                spawnFake();
            }
        }

        if (pendingRespawnAtMs > 0L) {
            if (System.currentTimeMillis() >= pendingRespawnAtMs) {
                pendingRespawnAtMs = 0L;
                spawnAt(client, spawnPos, spawnYaw, spawnPitch);
            }
            return;
        }

        if (fakeEntity == null || fakeEntity.isRemoved()) {
            spawnFake();
            return;
        }

        syncEquipment(client.player, fakeEntity);
    }

    public void handlePlayerAttack(Player attacker) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || fakeEntity == null || fakeEntity.isRemoved() || attacker == null) {
            return;
        }
        if (pendingRespawnAtMs > 0L) return;

        long now = System.currentTimeMillis();
        if (now - lastHitMs < HIT_COOLDOWN_MS) {
            return;
        }
        lastHitMs = now;

        boolean strictCrit = HitParticles.isCriticalHit(attacker, fakeEntity);
        boolean jumpHit = !attacker.onGround()
                && (attacker.fallDistance > 0.0f || attacker.getDeltaMovement().y < -0.04)
                && !attacker.onClimbable()
                && !attacker.isInWater()
                && !attacker.isPassenger();
        boolean isCrit = strictCrit || jumpHit;

        playAttackSoundsAndParticles(mc, attacker, isCrit);

        float prevHp = Mth.clamp(fakeEntity.getHealth(), 0.0f, MAX_HP);
        float newHp = Math.max(0.0f, prevHp - HIT_DAMAGE);
        fakeEntity.setHealth(newHp);
        fakeEntity.setAbsorptionAmount(0.0f);

        if (hitRecoil.isEnabled()) {
            fakeEntity.hurtTime = 10;
            fakeEntity.hurtDuration = 10;
            fakeEntity.animateHurt(attacker.getYRot());
        }

        DamageNumbers dmgNumbers = ModuleManager.getInstance().getModule(DamageNumbers.class);
        if (dmgNumbers != null && dmgNumbers.isEnabled()) {
            dmgNumbers.onEntityDamage(fakeEntity);
        }

        if (newHp <= 0.0f) {
            if (infiniteTotems.isEnabled()) {
                triggerInfiniteTotem(mc, dmgNumbers);
            } else {
                triggerFakeDeath(mc);
            }
        }
    }

    private void triggerInfiniteTotem(Minecraft mc, DamageNumbers dmgNumbers) {
        popCount++;
        fakeEntity.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        fakeEntity.setHealth(MAX_HP);
        fakeEntity.setAbsorptionAmount(0.0f);

        if (dmgNumbers != null && dmgNumbers.isEnabled()) {
            dmgNumbers.onEntityDamage(fakeEntity);
        }

        TotemPop totemPop = ModuleManager.getInstance().getModule(TotemPop.class);
        if (totemPop != null && totemPop.isEnabled()) {
            totemPop.onTotemPop(fakeEntity);
        }

        if (totemPop == null || !totemPop.shouldCancelVanilla()) {
            mc.particleEngine.createTrackingEmitter(fakeEntity, ParticleTypes.TOTEM_OF_UNDYING, 30);
        }

        float pitch = 0.94f + random.nextFloat() * 0.12f;
        mc.level.playLocalSound(fakeEntity.getX(), fakeEntity.getY() + 1.0, fakeEntity.getZ(),
                SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.9f, pitch, false);
    }

    private void triggerFakeDeath(Minecraft mc) {
        mc.level.playLocalSound(fakeEntity.getX(), fakeEntity.getY() + 1.0, fakeEntity.getZ(),
                SoundEvents.PLAYER_DEATH, SoundSource.PLAYERS, 0.9f, 0.95f + random.nextFloat() * 0.1f, false);

        KillEffect killEffect = ModuleManager.getInstance().getModule(KillEffect.class);
        if (killEffect != null && killEffect.isEnabled()) {
            killEffect.onEntityDeath(fakeEntity);
        }

        if (autoRespawn.isEnabled()) {
            removeFake();
            pendingRespawnAtMs = System.currentTimeMillis() + RESPAWN_DELAY_MS;
        } else {
            removeFake();
            setEnabled(false);
        }
    }

    private void playAttackSoundsAndParticles(Minecraft mc, Player attacker, boolean isCrit) {
        double x = fakeEntity.getX();
        double y = fakeEntity.getY() + 1.0;
        double z = fakeEntity.getZ();

        if (isCrit) {
            float critPitch = 0.92f + random.nextFloat() * 0.22f;
            float punchPitch = 1.02f + random.nextFloat() * 0.16f;
            mc.level.playLocalSound(x, y, z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0f, critPitch, false);
            mc.level.playLocalSound(x, y, z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.65f, punchPitch, false);

            for (int i = 0; i < 10; i++) {
                double px = x + (random.nextDouble() - 0.5) * 0.6;
                double py = fakeEntity.getY() + 0.6 + random.nextDouble() * 1.1;
                double pz = z + (random.nextDouble() - 0.5) * 0.6;
                mc.level.addParticle(ParticleTypes.CRIT, px, py, pz,
                        (random.nextDouble() - 0.5) * 0.35, 0.15 + random.nextDouble() * 0.25, (random.nextDouble() - 0.5) * 0.35);
            }
        } else {
            float slashPitch = 0.92f + random.nextFloat() * 0.16f;
            mc.level.playLocalSound(x, y, z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.88f, slashPitch, false);

            if (attacker.isSprinting()) {
                mc.level.playLocalSound(x, y, z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS,
                        0.75f, 0.95f + random.nextFloat() * 0.12f, false);
            } else if (attacker.getAttackStrengthScale(0.5f) < 0.65f) {
                mc.level.playLocalSound(x, y, z, SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS,
                        0.65f, 0.95f + random.nextFloat() * 0.12f, false);
            } else {
                mc.level.playLocalSound(x, y, z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS,
                        0.78f, 0.94f + random.nextFloat() * 0.14f, false);
            }

            Vec3 look = attacker.getViewVector(1.0f);
            double sx = x - look.x * 0.25;
            double sy = fakeEntity.getY() + 1.05;
            double sz = z - look.z * 0.25;
            mc.level.addParticle(ParticleTypes.SWEEP_ATTACK, sx, sy, sz, 0.0, 0.0, 0.0);
        }

        mc.level.playLocalSound(x, y, z, SoundEvents.PLAYER_HURT, SoundSource.PLAYERS,
                0.85f, 0.92f + random.nextFloat() * 0.16f, false);
    }

    private void spawnFake() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null) return;
        spawnPos = new Vec3(mc.player.getX(), mc.player.getY(), mc.player.getZ());
        spawnYaw = mc.player.getYRot();
        spawnPitch = mc.player.getXRot();
        spawnAt(mc, spawnPos, spawnYaw, spawnPitch);
    }

    private void spawnAt(Minecraft mc, Vec3 pos, float yaw, float pitch) {
        removeFake();
        if (mc.level == null || mc.player == null) return;

        GameProfile profile = new GameProfile(UUID.randomUUID(), "FakePlayer", mc.player.getGameProfile().properties());
        DummyPlayer dummy = new DummyPlayer(mc.level, profile);
        dummy.setId(nextFakeEntityId--);
        dummy.snapTo(pos.x, pos.y, pos.z, yaw, pitch);
        dummy.setYHeadRot(yaw);
        dummy.setYBodyRot(yaw);
        dummy.setHealth(MAX_HP);
        dummy.setAbsorptionAmount(0.0f);

        syncEquipment(mc.player, dummy);
        mc.level.addEntity(dummy);

        fakeEntity = dummy;
        spawnedWorld = mc.level;
    }

    private void syncEquipment(Player source, DummyPlayer dummy) {
        EquipmentSlot[] armorSlots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (EquipmentSlot slot : armorSlots) {
            ItemStack wanted = copyArmor.isEnabled() ? source.getItemBySlot(slot) : ItemStack.EMPTY;
            if (!ItemStack.matches(dummy.getItemBySlot(slot), wanted)) {
                dummy.setItemSlot(slot, wanted.isEmpty() ? ItemStack.EMPTY : wanted.copy());
            }
        }

        ItemStack mainWanted = copyItems.isEnabled() ? source.getItemBySlot(EquipmentSlot.MAINHAND) : ItemStack.EMPTY;
        if (!ItemStack.matches(dummy.getItemBySlot(EquipmentSlot.MAINHAND), mainWanted)) {
            dummy.setItemSlot(EquipmentSlot.MAINHAND, mainWanted.isEmpty() ? ItemStack.EMPTY : mainWanted.copy());
        }

        ItemStack offWanted = infiniteTotems.isEnabled()
                ? new ItemStack(Items.TOTEM_OF_UNDYING)
                : (copyItems.isEnabled() ? source.getItemBySlot(EquipmentSlot.OFFHAND) : ItemStack.EMPTY);
        if (!ItemStack.matches(dummy.getItemBySlot(EquipmentSlot.OFFHAND), offWanted)) {
            dummy.setItemSlot(EquipmentSlot.OFFHAND, offWanted.isEmpty() ? ItemStack.EMPTY : offWanted.copy());
        }
    }

    private void removeFake() {
        Minecraft mc = Minecraft.getInstance();
        if (fakeEntity != null) {
            if (mc != null && mc.level != null) {
                mc.level.removeEntity(fakeEntity.getId(), Entity.RemovalReason.DISCARDED);
            }
            fakeEntity = null;
        }
        spawnedWorld = null;
    }

    private static final class DummyPlayer extends RemotePlayer {
        private DummyPlayer(ClientLevel world, GameProfile profile) {
            super(world, profile);
        }

        @Override
        public PlayerSkin getSkin() {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.player != null) {
                return mc.player.getSkin();
            }
            return super.getSkin();
        }

        @Override
        public boolean isPushable() {
            return false;
        }
    }
}
