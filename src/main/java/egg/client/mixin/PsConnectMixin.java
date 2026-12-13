package egg.client.mixin;

import egg.client.ui.screen.PsJoinOverlay;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.TransferState;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ConnectScreen.class)
public abstract class PsConnectMixin implements PsJoinOverlay.ConnectionInfo {
    @Shadow private Component status;
    @Unique private ServerData egg$server;

    @Inject(method="connect", at=@At("HEAD"))
    private void egg$remember(Minecraft mc, ServerAddress addr, ServerData data, TransferState transfer, CallbackInfo ci) {
        egg$server = data;
    }

    @Inject(method="init", at=@At("TAIL"))
    private void egg$placeCancel(CallbackInfo ci) {
        ConnectScreen screen = (ConnectScreen)(Object)this;
        float unit = Math.min(screen.width/840f, screen.height/500f);
        int w = Math.max(1,Math.round(115*unit)), h = Math.max(1,Math.round(30*unit));
        for (var child : screen.children()) {
            if (child instanceof Button cancel) {
                cancel.setRectangle(w,h,(screen.width-w)/2,Math.round(screen.height*.82f));
                break;
            }
        }
    }

    public ServerData egg$serverData() { return egg$server; }
    public Component egg$stage() { return status; }
}
