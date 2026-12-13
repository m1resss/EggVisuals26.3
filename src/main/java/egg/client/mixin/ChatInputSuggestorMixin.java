package egg.client.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.suggestion.Suggestions;
import egg.client.command.CommandManager;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.commands.SharedSuggestionProvider;

@Mixin(CommandSuggestions.class)
public abstract class ChatInputSuggestorMixin {

    @Shadow
    @Final
    EditBox input;

    @Shadow
    boolean keepSuggestions;

    @Shadow
    private ParseResults<SharedSuggestionProvider> currentParse;

    @Shadow
    private CompletableFuture<Suggestions> pendingSuggestions;

    @Shadow
    private CommandSuggestions.SuggestionsList suggestions;

    @Shadow
    protected abstract void updateUsageInfo(ParseResults<SharedSuggestionProvider> parse, Suggestions usages);

    @Shadow
    private boolean currentParseIsCommand;

    @Shadow
    private boolean currentParseIsMessage;

    @Inject(method = "updateCommandInfo", at = @At(value = "INVOKE", target = "Lcom/mojang/brigadier/StringReader;canRead()Z", remap = false), cancellable = true)
    public void onRefresh(CallbackInfo callbackInfo, @Local StringReader reader) {
        String prefix = ".";
        if (reader.canRead(prefix.length()) && reader.getString().startsWith(prefix, reader.getCursor())) {
            String text = this.input.getValue();
            int cursor = this.input.getCursorPosition();
            StringReader reading = new StringReader(text);
            reading.setCursor(prefix.length());
            CommandDispatcher<SharedSuggestionProvider> dispatcher = CommandManager.getInstance().getDispatcher();
            Minecraft mc = Minecraft.getInstance();
            SharedSuggestionProvider source = (mc.getConnection() != null) ? mc.getConnection().getSuggestionsProvider() : null;
            if (source == null) return;

            var parse = dispatcher.parse(reading, source);
            this.currentParse = parse;
            this.currentParseIsCommand = true;
            this.currentParseIsMessage = false;
            if (cursor >= prefix.length() && (this.suggestions == null || !this.keepSuggestions)) {
                var future = dispatcher.getCompletionSuggestions(parse, cursor);
                this.pendingSuggestions = future;
                future.thenAccept(usages -> {
                    if (this.pendingSuggestions == future && this.currentParse == parse) {
                        updateUsageInfo(parse, usages);
                    }
                });
            }
            callbackInfo.cancel();
        }
    }
}
