package egg.client.mixin;

import egg.client.cosmetic.SnowLeopardCompanion;
import egg.client.module.ModuleManager;
import egg.client.module.misc.FakePlayer;
import egg.client.module.render.BreakBlock;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import egg.client.module.render.DamageNumbers;
import egg.client.module.render.Hitmarker;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MultiPlayerGameMode.class)
public class ClientPlayerInteractionManagerMixin {

    @Inject(method = "destroyBlock", at = @At("RETURN"))
    private void egg$afterBreak(BlockPos pos, CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValueZ()) return;
        BreakBlock effect = ModuleManager.getInstance().getModule(BreakBlock.class);
        if (effect != null && effect.isEnabled()) effect.onBroken(pos);
    }

    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void onAttackEntity(Player player, Entity target, CallbackInfo ci) {
        egg.client.module.render.Interface iface = ModuleManager.getInstance().getModule(egg.client.module.render.Interface.class);
        if (iface != null && iface.isEnabled()) {
            iface.onCombatHit();
        }
        SnowLeopardCompanion.getInstance().onAttack(player, target);

        Hitmarker hitmarker = ModuleManager.getInstance().getModule(Hitmarker.class);
        if (hitmarker != null && hitmarker.isEnabled()) {
            hitmarker.onAttack(target);
        }

        egg.client.module.combat.HitSounds hitSounds = ModuleManager.getInstance().getModule(egg.client.module.combat.HitSounds.class);
        if (hitSounds != null && hitSounds.isEnabled()) {
            hitSounds.onAttack(target);
        }

        egg.client.module.render.HitParticles hitParticles = ModuleManager.getInstance().getModule(egg.client.module.render.HitParticles.class);
        if (hitParticles != null && hitParticles.isEnabled()) {
            hitParticles.onAttack(player, target);
        }

        egg.client.module.render.HitEffect hitEffect = ModuleManager.getInstance().getModule(egg.client.module.render.HitEffect.class);
        if (hitEffect != null && hitEffect.isEnabled()) {
            hitEffect.onAttack(player, target);
        }

        egg.client.module.render.KillEffect killEffect = ModuleManager.getInstance().getModule(egg.client.module.render.KillEffect.class);
        if (killEffect != null && killEffect.isEnabled()) {
            killEffect.onAttack(target);
        }

        DamageNumbers damageNumbers = ModuleManager.getInstance().getModule(DamageNumbers.class);
        if (damageNumbers != null && damageNumbers.isEnabled()) {
            damageNumbers.onAttack(player, target);
        }

        FakePlayer fakePlayer = ModuleManager.getInstance().getModule(FakePlayer.class);
        if (fakePlayer != null && fakePlayer.isFakeEntity(target)) {
            fakePlayer.handlePlayerAttack(player);
            player.resetAttackStrengthTicker();
            ci.cancel();
        }
    }
}
