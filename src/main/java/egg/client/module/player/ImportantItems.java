package egg.client.module.player;

import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import java.util.regex.Pattern;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.ShulkerBoxBlock;

public final class ImportantItems extends Module {
    private static final Pattern SPHERE = Pattern.compile("(?iu)\\b(?:сфер[а-яё]*|spheres?|orbs?)\\b",
            Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern TALISMAN = Pattern.compile("(?iu)\\b(?:талисман[а-яё]*|talismans?)\\b",
            Pattern.UNICODE_CHARACTER_CLASS);
    private static final Pattern DONATE = Pattern.compile(
            "(?iu)(?:трапк[а-яё]*|пласт[а-яё]*|дезориент[а-яё]*|явн[а-яё]*\\s*пыл|огненн[а-яё]*\\s*(?:смерч|заряд)|божь[а-яё]*\\s*аур|стан\\b|светильник\\s*джейк|взрывн[а-яё]*\\s*(?:трапк|штучк|палочк)|заморозк[а-яё]*|ком\\s*снег|отмычк[а-яё]*|бур\\b|бульдозер)",
            Pattern.UNICODE_CHARACTER_CLASS);

    private static ImportantItems instance;

    private final BooleanSetting totems = new BooleanSetting("Тотемы", true, "Подсветка тотемов бессмертия");
    private final BooleanSetting apples = new BooleanSetting("Яблоки", true, "Подсветка золотых и зачарованных яблок");
    private final BooleanSetting potions = new BooleanSetting("Зелья", true, "Подсветка зелий силы и мгновенного исцеления");
    private final BooleanSetting spheres = new BooleanSetting("Сферы", true, "Распознаёт серверные сферы и талисманы по названию и описанию");
    private final BooleanSetting netherite = new BooleanSetting("Незерит и редкое", true, "Незеритовые вещи, элитры, булава, трезубец и шалкеры");
    private final BooleanSetting donateItems = new BooleanSetting("Донат-предметы", true, "Трапки, пласты, дезориентация, явная пыль, стан, божья аура и спец-предметы");

    public ImportantItems() {
        super("Important Items", "Подсвечивает важные предметы в открытом инвентаре", Category.MISC);
        instance = this;
        addSettings(totems, spheres, donateItems, netherite, apples, potions);
    }

    public static ImportantItems getInstance() {
        return instance;
    }

    public void drawSlot(GuiGraphicsExtractor context, Slot slot) {
        if (!isEnabled() || !slot.hasItem()) return;
        int color = accent(slot.getItem());
        if (color == 0) return;
        int x = slot.x;
        int y = slot.y;
        context.fill(x, y, x + 16, y + 16, (color & 0xFFFFFF) | 0x38000000);
        context.fill(x, y, x + 5, y + 1, color);
        context.fill(x, y + 1, x + 1, y + 5, color);
    }

    private int accent(ItemStack stack) {
        return classifyLoot(stack, true);
    }

    public static int classifyLoot(ItemStack stack, boolean respectToggles) {
        if (stack == null || stack.isEmpty()) return 0;

        ImportantItems inst = instance;
        boolean filter = respectToggles && inst != null;
        boolean allowTotems = !filter || inst.totems.get();
        boolean allowSpheres = !filter || inst.spheres.get();
        boolean allowDonate = !filter || inst.donateItems.get();
        boolean allowNetherite = !filter || inst.netherite.get();
        boolean allowApples = !filter || inst.apples.get();
        boolean allowPotions = !filter || inst.potions.get();

        if (allowSpheres) {
            boolean isTalismanName = matchesCustomText(stack, TALISMAN);
            boolean isSphereName = matchesCustomText(stack, SPHERE);
            if (stack.is(Items.TOTEM_OF_UNDYING)) {
                if (isTalismanName) return 0xFFF48CFF;
                if (isSphereName) return 0xFF7CE8FF;
            }
            if (stack.is(Items.PLAYER_HEAD)) {
                var lore = stack.get(DataComponents.LORE);
                var attrs = stack.get(DataComponents.ATTRIBUTE_MODIFIERS);
                boolean hasLore = lore != null && !lore.lines().isEmpty();
                boolean hasAttrs = attrs != null && !attrs.modifiers().isEmpty();
                if (isTalismanName) return 0xFFF48CFF;
                if (isSphereName || hasLore || hasAttrs) return 0xFF7CE8FF;
            }
        }

        if (allowDonate) {
            if (stack.is(Items.NETHER_STAR)) return 0xFFFF647C;
            if ((isPotentialDonateCarrier(stack) && matchesCustomText(stack, DONATE))
                    || matchesCustomText(stack, DONATE)) {
                return 0xFFFF647C;
            }
        }

        if (allowTotems && stack.is(Items.TOTEM_OF_UNDYING)) {
            return 0xFFE8CA72;
        }

        if (allowNetherite) {
            if (isNetheriteItem(stack)) return 0xFFC58BFF;
            if (stack.is(Items.ELYTRA) || stack.is(Items.MACE) || stack.is(Items.HEAVY_CORE) || stack.is(Items.TRIDENT)) {
                return 0xFF72F1B8;
            }
            if (stack.getItem() instanceof BlockItem blockItem && blockItem.getBlock() instanceof ShulkerBoxBlock) {
                return 0xFFFF9E5E;
            }
        }

        if (allowApples) {
            if (stack.is(Items.ENCHANTED_GOLDEN_APPLE)) return 0xFFE5A3FF;
            if (stack.is(Items.GOLDEN_APPLE)) return 0xFFFFC668;
        }

        if (allowPotions && (stack.is(Items.POTION) || stack.is(Items.SPLASH_POTION) || stack.is(Items.LINGERING_POTION))) {
            var contents = stack.get(DataComponents.POTION_CONTENTS);
            if (contents != null) {
                int beneficial = 0;
                for (var effect : contents.getAllEffects()) {
                    if (effect.getEffect().equals(MobEffects.STRENGTH)) return 0xFFFF8778;
                    if (effect.getEffect().equals(MobEffects.INSTANT_HEALTH)) return 0xFFFF8DBA;
                    if (effect.getEffect().value().isBeneficial()) beneficial++;
                }
                if (beneficial >= 2) return 0xFF7EE8FF;
            }
        }

        return 0;
    }

    private static boolean isNetheriteItem(ItemStack stack) {
        Item item = stack.getItem();
        return item == Items.NETHERITE_HELMET
                || item == Items.NETHERITE_CHESTPLATE
                || item == Items.NETHERITE_LEGGINGS
                || item == Items.NETHERITE_BOOTS
                || item == Items.NETHERITE_SWORD
                || item == Items.NETHERITE_AXE
                || item == Items.NETHERITE_PICKAXE
                || item == Items.NETHERITE_SHOVEL
                || item == Items.NETHERITE_HOE
                || item == Items.NETHERITE_SPEAR
                || item == Items.NETHERITE_INGOT
                || item == Items.NETHERITE_BLOCK
                || item == Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE;
    }

    private static boolean isPotentialDonateCarrier(ItemStack stack) {
        Item item = stack.getItem();
        return item == Items.NETHERITE_SCRAP
                || item == Items.DRIED_KELP
                || item == Items.ENDER_EYE
                || item == Items.SUGAR
                || item == Items.FIRE_CHARGE
                || item == Items.PHANTOM_MEMBRANE
                || item == Items.PRISMARINE_SHARD
                || item == Items.CHORUS_FRUIT
                || item == Items.SNOWBALL
                || item == Items.WIND_CHARGE
                || item == Items.BLAZE_ROD
                || item == Items.JACK_O_LANTERN
                || item == Items.TRIPWIRE_HOOK;
    }

    private static boolean matchesCustomText(ItemStack stack, Pattern pattern) {
        var name = stack.get(DataComponents.CUSTOM_NAME);
        if (name != null && pattern.matcher(name.getString()).find()) return true;
        var lore = stack.get(DataComponents.LORE);
        return lore != null && lore.lines().stream().anyMatch(line -> pattern.matcher(line.getString()).find());
    }
}
