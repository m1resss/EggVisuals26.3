package egg.client.mixin;

import com.mojang.authlib.services.ProfileResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;

@Mixin(Minecraft.class)
public interface MinecraftClientAccessor {
    @Accessor("rightClickDelay")
    void setItemUseCooldown(int cooldown);

    @Accessor("rightClickDelay")
    int getItemUseCooldown();

    @Accessor("user")
    User getSession();

    @Mutable
    @Accessor("user")
    void setSession(User session);

    @Accessor("profileFuture")
    CompletableFuture<ProfileResult> getGameProfileFuture();

    @Mutable
    @Accessor("profileFuture")
    void setGameProfileFuture(CompletableFuture<ProfileResult> gameProfileFuture);
}
