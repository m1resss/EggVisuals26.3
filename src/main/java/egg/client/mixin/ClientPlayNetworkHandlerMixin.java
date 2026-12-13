package egg.client.mixin;

import egg.client.command.CommandManager;
import egg.client.module.ModuleManager;
import egg.client.module.misc.TickSync;
import egg.client.module.render.Crosshair;
import egg.client.module.render.DamageNumbers;
import egg.client.module.render.Hitmarker;
import egg.client.module.render.KillEffect;
import egg.client.module.render.PearlPredict;
import egg.client.module.render.TotemPop;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ClientboundTickingStatePacket;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class ClientPlayNetworkHandlerMixin {

    @Inject(method = "sendChat", at = @At("HEAD"), cancellable = true)
    private void onSendChatMessage(String content, CallbackInfo ci) {
        if (content != null && content.startsWith(".")) {
            boolean handled = CommandManager.getInstance().execute(content);
            if (handled) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "sendCommand", at = @At("HEAD"), cancellable = true)
    private void onSendChatCommand(String command, CallbackInfo ci) {
        if (command != null && command.startsWith(".")) {
            boolean handled = CommandManager.getInstance().execute(command);
            if (handled) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "handleMoveEntity", at = @At("HEAD"))
    private void onEntity(ClientboundMoveEntityPacket packet, CallbackInfo ci) {
        TickSync mod = ModuleManager.getInstance().getModule(TickSync.class);
        if (mod != null && mod.isEnabled()) {
            mod.onEntityPacket();
        }
    }

    @Inject(method = "handleTickingState", at = @At("HEAD"))
    private void onUpdateTickRate(ClientboundTickingStatePacket packet, CallbackInfo ci) {
        TickSync mod = ModuleManager.getInstance().getModule(TickSync.class);
        if (mod != null && mod.isEnabled()) {
            mod.onUpdateTickRate(packet.tickRate());
        }
    }

    @Inject(method = "handleEntityEvent", at = @At("HEAD"), cancellable = true)
    private void onEntityStatus(ClientboundEntityEventPacket packet, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread()) {
            return;
        }
        if (mc.level != null) {
            Entity entity = packet.getEntity(mc.level);
            if (entity != null) {
                if (packet.getEventId() == 35) {
                    TotemPop totemPop = ModuleManager.getInstance().getModule(TotemPop.class);
                    if (totemPop != null && totemPop.isEnabled()) {
                        totemPop.onTotemPop(entity);
                        if (totemPop.shouldCancelVanilla()) {
                            mc.level.playLocalSound(entity.getX(), entity.getY(), entity.getZ(),
                                    SoundEvents.TOTEM_USE, SoundSource.PLAYERS,
                                    1.0f, 1.0f, false);
                            ci.cancel();
                        }
                    }
                } else if (packet.getEventId() == 2) {
                    Hitmarker hitmarker = ModuleManager.getInstance().getModule(Hitmarker.class);
                    if (hitmarker != null) {
                        hitmarker.onPacket(packet);
                    }
                    egg.client.module.combat.HitSounds hitSounds = ModuleManager.getInstance().getModule(egg.client.module.combat.HitSounds.class);
                    if (hitSounds != null && hitSounds.isEnabled()) {
                        hitSounds.onDamagePacket(entity);
                    }
                    DamageNumbers damageNumbers = ModuleManager.getInstance().getModule(DamageNumbers.class);
                    if (damageNumbers != null && damageNumbers.isEnabled()) {
                        damageNumbers.onEntityDamage(entity);
                    }
                } else if (packet.getEventId() == 3) {
                    KillEffect killEffect = ModuleManager.getInstance().getModule(KillEffect.class);
                    if (killEffect != null && killEffect.isEnabled()) {
                        killEffect.onEntityDeath(entity);
                    }
                }
            }
        }
    }

    @Inject(method = "handleRemoveEntities", at = @At("HEAD"))
    private void onEntitiesDestroy(ClientboundRemoveEntitiesPacket packet, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread()) {
            return;
        }
        KillEffect killEffect = ModuleManager.getInstance().getModule(KillEffect.class);
        if (killEffect != null && killEffect.isEnabled()) {
            killEffect.onEntitiesDestroy(packet.entityIds());
        }
    }

    @Inject(method = "handleDamageEvent", at = @At("TAIL"))
    private void egg$onEntityDamage(ClientboundDamageEventPacket packet, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || !mc.isSameThread() || mc.level == null || mc.player == null) return;
        if (packet.entityId() != mc.player.getId()) return;
        Crosshair crosshair = ModuleManager.getInstance().getModule(Crosshair.class);
        if (crosshair != null && crosshair.isEnabled()) {
            crosshair.onPlayerDamaged(packet);
        }
    }

    @Inject(method = "handleMovePlayer", at = @At("HEAD"))
    private void egg$onPlayerPosition(ClientboundPlayerPositionPacket packet, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || !mc.isSameThread() || mc.level == null || mc.player == null) return;
        PearlPredict pearlPredict = ModuleManager.getInstance().getModule(PearlPredict.class);
        if (pearlPredict != null && pearlPredict.isEnabled()) {
            Vec3 dest = PositionMoveRotation.calculateAbsolute(
                    PositionMoveRotation.of(mc.player), packet.change(), packet.relatives()
            ).position();
            pearlPredict.onPlayerTeleport(mc.player, dest);
        }
    }

    @Inject(method = "handleTeleportEntity", at = @At("HEAD"))
    private void egg$onTeleportEntity(ClientboundTeleportEntityPacket packet, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || !mc.isSameThread() || mc.level == null) return;
        PearlPredict pearlPredict = ModuleManager.getInstance().getModule(PearlPredict.class);
        if (pearlPredict != null && pearlPredict.isEnabled()) {
            Entity entity = mc.level.getEntity(packet.id());
            if (entity instanceof Player player && player != mc.player) {
                Vec3 dest = PositionMoveRotation.calculateAbsolute(
                        PositionMoveRotation.of(player), packet.change(), packet.relatives()
                ).position();
                pearlPredict.onPlayerTeleport(player, dest);
            }
        }
    }

    @Inject(method = "handleEntityPositionSync", at = @At("HEAD"))
    private void egg$onEntityPositionSync(ClientboundEntityPositionSyncPacket packet, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || !mc.isSameThread() || mc.level == null || !packet.hasPosition()) return;
        PearlPredict pearlPredict = ModuleManager.getInstance().getModule(PearlPredict.class);
        if (pearlPredict != null && pearlPredict.isEnabled()) {
            Entity entity = mc.level.getEntity(packet.id());
            if (entity instanceof Player player && player != mc.player) {
                pearlPredict.onPlayerTeleport(player, packet.position().endPosition());
            }
        }
    }
}
