package egg.client.module.misc;

import com.mojang.blaze3d.platform.InputConstants;



import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

final class ItemComparison {
    private static final int MAX_CHANGES = 6;
    private static final Pattern LISTING_LABEL = Pattern.compile(
            "^(?:цена(?: за штуку)?|продавец|владелец|покупатель|истекает|время продажи|до конца|выставил(?: игрок)?|оставшееся время|price|seller|expires)\\s*:.*");
    private ItemStack pinned = ItemStack.EMPTY;
    private WeakReference<ClientLevel> world = new WeakReference<>(null);

    static boolean isAltHeld() {
        long window = Minecraft.getInstance().getWindow().handle();
        return InputConstants.isKeyDown(InputConstants.KEY_LALT)
                || InputConstants.isKeyDown(InputConstants.KEY_RALT);
    }

    void pin(Minecraft client, ItemStack stack) {
        world = new WeakReference<>(client.level);
        pinned = stack.copy();
    }

    void clear() {
        pinned = ItemStack.EMPTY;
        world.clear();
    }

    void append(Minecraft client, ItemStack candidate, List<Component> tooltip) {
        if (client.player == null || candidate.isEmpty()) return;
        if (world.get() != client.level) clear();
        ItemStack reference = pinned.isEmpty() ? findEquipped(client, candidate) : pinned;
        tooltip.add(Component.empty());
        if (reference.isEmpty()) {
            tooltip.add(Component.literal("Alt + СКМ — закрепить предмет").withStyle(ChatFormatting.GRAY));
            return;
        }

        tooltip.add(Component.literal(shorten(client, "Сравнение с " + reference.getHoverName().getString())).withStyle(ChatFormatting.GRAY));
        List<String> before = comparisonLines(client, reference);
        List<String> added = new ArrayList<>();
        for (String line : comparisonLines(client, candidate)) {
            if (!before.remove(line)) added.add(line);
        }
        List<Component> changes = new ArrayList<>();
        if (reference.isDamageableItem() && candidate.isDamageableItem()) {
            String from = durability(reference);
            String to = durability(candidate);
            if (!from.equals(to)) changes.add(Component.literal("Прочность " + from + " → " + to).withStyle(ChatFormatting.GRAY));
        }
        for (String line : added) changes.add(Component.literal(shorten(client, "+ " + line)).withStyle(ChatFormatting.GREEN));
        for (String line : before) changes.add(Component.literal(shorten(client, "− " + line)).withStyle(ChatFormatting.RED));
        tooltip.addAll(changes.subList(0, Math.min(MAX_CHANGES, changes.size())));
        if (changes.size() > MAX_CHANGES) {
            tooltip.add(Component.literal("Ещё отличий: " + (changes.size() - MAX_CHANGES)).withStyle(ChatFormatting.GRAY));
        } else if (changes.isEmpty()) {
            tooltip.add(Component.literal("Описание совпадает").withStyle(ChatFormatting.GRAY));
        }
    }

    private static ItemStack findEquipped(Minecraft client, ItemStack candidate) {
        var equipment = candidate.get(DataComponents.EQUIPPABLE);
        if (equipment != null) {
            ItemStack worn = client.player.getItemBySlot(equipment.slot());
            if (!worn.isEmpty() && worn != candidate) return worn;
        }
        for (ItemStack held : List.of(client.player.getMainHandItem(), client.player.getOffhandItem())) {
            if (held != candidate && held.is(candidate.getItem())) return held;
        }
        return ItemStack.EMPTY;
    }

    private static List<String> comparisonLines(Minecraft client, ItemStack stack) {
        List<Component> tooltip = stack.getTooltipLines(Item.TooltipContext.EMPTY, client.player, TooltipFlag.NORMAL);
        List<String> lines = new ArrayList<>();
        for (int i = 1; i < tooltip.size(); i++) {
            String line = tooltip.get(i).getString().strip();
            if (!line.isBlank() && !isListingLine(line)) lines.add(line);
        }
        return lines;
    }

    private static boolean isListingLine(String line) {
        String plain = line.toLowerCase(Locale.ROOT).replace("ценa", "цена").replaceFirst("^[^\\p{L}\\d]+", "");
        return LISTING_LABEL.matcher(plain).matches()
                || plain.startsWith("нажмите, чтобы купить")
                || plain.startsWith("нажмите для покупки")
                || plain.startsWith("лкм — купить")
                || plain.startsWith("товар не актуален");
    }

    private static String durability(ItemStack stack) {
        return (stack.getMaxDamage() - stack.getDamageValue()) + "/" + stack.getMaxDamage();
    }

    private static String shorten(Minecraft client, String text) {
        int maxWidth = Math.min(220, Math.max(50, client.getWindow().getGuiScaledWidth() - 28));
        if (client.font.width(text) <= maxWidth) return text;
        return client.font.plainSubstrByWidth(text, maxWidth - client.font.width("…")) + "…";
    }
}
