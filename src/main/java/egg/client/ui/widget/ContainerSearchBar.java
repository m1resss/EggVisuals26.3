package egg.client.ui.widget;

import egg.client.ui.theme.Theme;
import egg.client.util.ColorUtil;
import java.text.Normalizer;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

public final class ContainerSearchBar {
    private static final int HEIGHT = 17;
    private static final int COUNTER_WIDTH = 19;
    private final EditBox field;
    private final ItemStack[] cachedItems;
    private final String[] searchableNames;
    private final boolean[] matches;
    private final int x;
    private final int y;
    private final int width;
    private final boolean outsideCounter;
    private String[] terms = new String[0];
    private int count;

    public ContainerSearchBar(Font font, int slots, int screenWidth, int guiX, int guiY, int guiWidth, String query) {
        boolean side = guiY < HEIGHT + 5 && screenWidth - guiX - guiWidth >= 46;
        width = side ? Math.min(112, screenWidth - guiX - guiWidth - 9) : Math.min(guiWidth, 150);
        outsideCounter = width < 74;
        x = side ? guiX + guiWidth + 5 : guiX + (guiWidth - width) / 2;
        y = side ? Math.max(3, guiY + 4) : Math.max(2, guiY - HEIGHT - 4);
        int fieldWidth = width - 12 - (outsideCounter ? 0 : COUNTER_WIDTH);
        field = new EditBox(font, x + 6, y + 5, fieldWidth, 10, Component.literal("Поиск предметов"));
        field.setBordered(false);
        field.setTextShadow(false);
        field.setMaxLength(100);
        field.setHint(Component.literal(side ? "Поиск…" : "Поиск…  Ctrl+F").withColor(0xA4A7B3));
        field.setResponder(value -> {
            String normalized = normalize(value).strip();
            terms = normalized.isEmpty() ? new String[0] : normalized.split("(?U)\\s+");
        });
        field.setValue(query);
        cachedItems = new ItemStack[slots];
        searchableNames = new String[slots];
        matches = new boolean[slots];
    }

    public EditBox field() {
        return field;
    }

    public boolean contains(double mouseX, double mouseY) {
        return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + HEIGHT;
    }

    public void update(AbstractContainerMenu handler) {
        count = 0;
        if (terms.length == 0) return;
        for (int i = 0; i < matches.length; i++) {
            Slot slot = handler.slots.get(i);
            ItemStack stack = slot.getItem();
            matches[i] = slot.isActive() && !stack.isEmpty() && matches(i, stack);
            if (matches[i]) count++;
        }
    }

    private boolean matches(int index, ItemStack stack) {
        if (cachedItems[index] == null || !ItemStack.isSameItemSameComponents(cachedItems[index], stack)) {
            cachedItems[index] = stack.copy();
            StringBuilder text = new StringBuilder(stack.getHoverName().getString());
            var lore = stack.get(DataComponents.LORE);
            if (lore != null) {
                for (Component line : lore.lines()) text.append(' ').append(line.getString());
            }
            searchableNames[index] = normalize(text.toString());
        }
        for (String term : terms) {
            if (!searchableNames[index].contains(term)) return false;
        }
        return true;
    }

    public void drawSlot(GuiGraphicsExtractor context, Slot slot) {
        if (terms.length == 0 || slot.index < 0 || slot.index >= matches.length || !matches[slot.index]) return;
        int accent = Theme.getAccent();
        context.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, ColorUtil.withAlpha(accent, 105));
        context.outline(slot.x - 1, slot.y - 1, 18, 18, ColorUtil.withAlpha(accent, 255));
    }

    public void render(GuiGraphicsExtractor context, Font font, int mouseX, int mouseY, float delta) {
        int border = field.isFocused() ? ColorUtil.withAlpha(Theme.getAccent(), 185) : 0xFF42454F;
        context.fill(x, y, x + width, y + HEIGHT, 0xF0191B22);
        context.outline(x, y, width, HEIGHT, border);
        field.extractRenderState(context, mouseX, mouseY, delta);
        if (terms.length == 0) return;
        String result = Integer.toString(count);
        context.text(font, result, x + width - font.width(result) - 6, y + (outsideCounter ? HEIGHT + 3 : 5),
                count > 0 ? 0xFFDDE1F0 : 0xFFE2A5A5, outsideCounter);
    }

    private static String normalize(String text) {
        String plain = ChatFormatting.stripFormatting(text);
        return Normalizer.normalize(plain, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).replace('ё', 'е');
    }
}
