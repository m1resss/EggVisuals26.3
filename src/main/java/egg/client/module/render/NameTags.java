package egg.client.module.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.misc.Globals;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.SliderSetting;
import egg.client.render.msdf.Draw2DProcessor;
import egg.client.render.msdf.Font;
import egg.client.render.msdf.Fonts;
import egg.client.render.msdf.pipeline.DrawBatcher;
import egg.client.util.ColorUtil;
import egg.client.util.EntityUtil;
import egg.client.util.FriendManager;
import egg.client.util.ProjectUtil;
import org.joml.Matrix3x2f;
import org.joml.Vector2f;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.AbstractClientPlayer;
import egg.client.render.WorldMeshBuffer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public class NameTags extends Module {
    private static NameTags instance;

    private static final Identifier EGG_LOGO = Identifier.fromNamespaceAndPath("egg", "textures/egg_logo.png");

    private final BooleanSetting showHealth = new BooleanSetting("Здоровье", true, "Числовое значение здоровья игрока");
    private final BooleanSetting showPing = new BooleanSetting("Пинг", true, "Индикатор задержки игрока");
    private final BooleanSetting showArmor = new BooleanSetting("Броня и руки", true, "Экипированные предметы над ником");
    private final BooleanSetting showSelf = new BooleanSetting("Себя от 3-го лица", false, "Отображать бейдж над своим персонажем");
    private final SliderSetting bgAlpha = new SliderSetting("Непрозрачность", 85.0, 20.0, 100.0, 5.0, "Плотность подложки (%)");

    private final BooleanSetting showItems = new BooleanSetting("Предметы", true, "Отображать названия и количество выброшенных предметов");
    private final BooleanSetting lootBeam = new BooleanSetting("Лучи над ценным лутом", true, "Вертикальные лучи света над ценными предметами");
    private final BooleanSetting onlyValuable = new BooleanSetting("Только ценные", false, "Отображать неймтеги только для ценного лута");
    private final BooleanSetting itemIcons = new BooleanSetting("Иконка предмета", true, "Мини-иконка предмета в плашке");

    private static class PlayerTagState {
        float smoothX = 0.0f;
        float smoothY = 0.0f;
        boolean smoothInit = false;
        long lastSeenTime = 0L;
    }

    private final Map<UUID, PlayerTagState> stateMap = new ConcurrentHashMap<>();
    private static final Map<Integer, Long> VISIBILITY_CACHE = new ConcurrentHashMap<>();
    private final Matrix3x2f tagMat = new Matrix3x2f();
    private final Vector2f scratchScreenPos = new Vector2f();
    private final Vector2f scratchItemPos = new Vector2f();
    private final List<ItemStack> scratchArmorList = new ArrayList<>(6);
    private long lastFrameNanos = 0L;

    public NameTags() {
        super("NameTags", "Отображает имя, здоровье и экипировку над игроками и предметами", Category.ESP);
        instance = this;

        this.lootBeam.setVisible(this.showItems::get);
        this.onlyValuable.setVisible(this.showItems::get);
        this.itemIcons.setVisible(this.showItems::get);

        addSettings(
                showHealth, showPing, showArmor, showSelf, bgAlpha,
                showItems, lootBeam, onlyValuable, itemIcons
        );
    }

    public static NameTags getInstance() {
        return instance;
    }

    public float getOverheadHeight(Player player, float dist) {
        float distScale = (float) Mth.clamp(1.0 - (dist - 6.0) * 0.016, 0.68, 1.22);
        float tagScale = 0.75f * distScale;
        float h = 15.0f;
        if (showArmor.get() && player != null && (!player.getMainHandItem().isEmpty()
                || !player.getOffhandItem().isEmpty()
                || !player.getItemBySlot(EquipmentSlot.HEAD).isEmpty()
                || !player.getItemBySlot(EquipmentSlot.CHEST).isEmpty()
                || !player.getItemBySlot(EquipmentSlot.LEGS).isEmpty()
                || !player.getItemBySlot(EquipmentSlot.FEET).isEmpty())) {
            h += 16.0f;
        }
        return h * tagScale + 4.0f;
    }

    @Override
    public void onDisable() {
        super.onDisable();
        this.stateMap.clear();
        this.lastFrameNanos = 0L;
        VISIBILITY_CACHE.clear();
    }

    public static boolean isPlayerVisible(Minecraft mc, Player player) {
        if (mc == null || mc.level == null || mc.player == null || player == null) return false;
        if (EntityUtil.isInvisible(player)) {
            return false;
        }

        int id = player.getId();
        long now = System.currentTimeMillis();
        long cached = VISIBILITY_CACHE.getOrDefault(id, 0L);
        if (now < (cached >>> 1)) {
            return (cached & 1L) != 0L;
        }

        Vec3 eye = mc.player.getEyePosition();

        Vec3 targetEye = player.getEyePosition();
        double rayDistSq1 = eye.distanceToSqr(targetEye);
        BlockHitResult hit1 = mc.level.clip(new ClipContext(
                eye, targetEye, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player
        ));
        boolean visible = false;
        if (hit1.getType() == HitResult.Type.MISS || hit1.getLocation().distanceToSqr(eye) >= rayDistSq1 - 0.15) {
            visible = true;
        } else {
            Vec3 targetCenter = player.getBoundingBox().getCenter();
            double rayDistSq2 = eye.distanceToSqr(targetCenter);
            BlockHitResult hit2 = mc.level.clip(new ClipContext(
                    eye, targetCenter, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player
            ));
            if (hit2.getType() == HitResult.Type.MISS || hit2.getLocation().distanceToSqr(eye) >= rayDistSq2 - 0.15) {
                visible = true;
            } else {
                Vec3 targetFeet = new Vec3(player.getX(), player.getY() + 0.25, player.getZ());
                double rayDistSq3 = eye.distanceToSqr(targetFeet);
                BlockHitResult hit3 = mc.level.clip(new ClipContext(
                        eye, targetFeet, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player
                ));
                visible = hit3.getType() == HitResult.Type.MISS || hit3.getLocation().distanceToSqr(eye) >= rayDistSq3 - 0.15;
            }
        }

        long expires = now + 90L + (id & 0xF) * 3L;
        VISIBILITY_CACHE.put(id, (expires << 1) | (visible ? 1L : 0L));
        return visible;
    }

    public static boolean isItemVisible(Minecraft mc, ItemEntity item) {
        if (mc == null || mc.level == null || mc.player == null || item == null) return false;
        int id = item.getId();
        long now = System.currentTimeMillis();
        long cached = VISIBILITY_CACHE.getOrDefault(id, 0L);
        if (now < (cached >>> 1)) {
            return (cached & 1L) != 0L;
        }

        Vec3 eye = mc.player.getEyePosition();
        Vec3 itemTop = new Vec3(item.getX(), item.getY() + item.getBbHeight() * 0.9 + 0.05, item.getZ());
        double distSqTop = eye.distanceToSqr(itemTop);
        BlockHitResult hitTop = mc.level.clip(new ClipContext(
                eye, itemTop, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player
        ));
        boolean visible = false;
        if (hitTop.getType() == HitResult.Type.MISS || hitTop.getLocation().distanceToSqr(eye) >= distSqTop - 0.20) {
            visible = true;
        } else {
            Vec3 itemCenter = item.getBoundingBox().getCenter();
            double distSqCenter = eye.distanceToSqr(itemCenter);
            BlockHitResult hitCenter = mc.level.clip(new ClipContext(
                    eye, itemCenter, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player
            ));
            visible = hitCenter.getType() == HitResult.Type.MISS || hitCenter.getLocation().distanceToSqr(eye) >= distSqCenter - 0.20;
        }

        long expires = now + 90L + (id & 0xF) * 3L;
        VISIBILITY_CACHE.put(id, (expires << 1) | (visible ? 1L : 0L));
        return visible;
    }

    public static boolean isValuable(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return false;
        Item item = stack.getItem();
        if (item == Items.TOTEM_OF_UNDYING
                || item == Items.ENCHANTED_GOLDEN_APPLE
                || item == Items.GOLDEN_APPLE
                || item == Items.ELYTRA
                || item == Items.MACE
                || item == Items.HEAVY_CORE
                || item == Items.END_CRYSTAL
                || item == Items.RESPAWN_ANCHOR
                || item == Items.ENDER_PEARL
                || item == Items.EXPERIENCE_BOTTLE
                || item == Items.GOLDEN_CARROT
                || item == Items.SPLASH_POTION
                || item == Items.LINGERING_POTION
                || item == Items.DRAGON_EGG
                || item == Items.DRAGON_HEAD
                || item == Items.PLAYER_HEAD) {
            return true;
        }
        Identifier id = BuiltInRegistries.ITEM.getKey(item);
        if (id != null) {
            String path = id.getPath();
            if (path.startsWith("netherite_") || path.startsWith("diamond_") || path.contains("shulker_box")) {
                return true;
            }
        }
        return stack.hasFoil() || stack.getRarity() == Rarity.EPIC || stack.getRarity() == Rarity.RARE;
    }

    public static int getLootColor(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 0xFFE2E8F0;
        Item item = stack.getItem();
        if (item == Items.TOTEM_OF_UNDYING
                || item == Items.ENCHANTED_GOLDEN_APPLE
                || item == Items.ELYTRA
                || item == Items.MACE
                || item == Items.HEAVY_CORE) {
            return 0xFFFFD700;
        }
        Identifier id = BuiltInRegistries.ITEM.getKey(item);
        String path = id != null ? id.getPath() : "";
        if (path.startsWith("netherite_")) {
            return 0xFFFFD700;
        }
        if (item == Items.GOLDEN_APPLE
                || item == Items.END_CRYSTAL
                || item == Items.RESPAWN_ANCHOR
                || item == Items.DRAGON_EGG
                || item == Items.DRAGON_HEAD
                || item == Items.PLAYER_HEAD
                || path.contains("shulker_box")
                || stack.getRarity() == Rarity.EPIC) {
            return 0xFFE040FB;
        }
        if (item == Items.ENDER_PEARL
                || item == Items.EXPERIENCE_BOTTLE
                || item == Items.SPLASH_POTION
                || item == Items.LINGERING_POTION
                || path.startsWith("diamond_")
                || stack.getRarity() == Rarity.RARE) {
            return 0xFF00E5FF;
        }
        if (item == Items.GOLDEN_CARROT
                || path.startsWith("emerald_")
                || stack.hasFoil()
                || stack.getRarity() == Rarity.UNCOMMON) {
            return 0xFF4ADE80;
        }
        return 0xFFE2E8F0;
    }

    public void render2D(GuiGraphicsExtractor context, DeltaTracker tickCounter) {
        if (!isEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

        float tickDelta = tickCounter != null ? tickCounter.getGameTimeDeltaPartialTick(true) : 1.0f;
        long nowNanos = System.nanoTime();
        float dt = (lastFrameNanos == 0L) ? 0.016f : Mth.clamp((nowNanos - lastFrameNanos) / 1_000_000_000.0f, 0.001f, 0.05f);
        lastFrameNanos = nowNanos;
        long nowMs = System.currentTimeMillis();

        boolean inThirdPerson = !mc.options.getCameraType().isFirstPerson();

        for (AbstractClientPlayer player : mc.level.players()) {
            if (player == null || !player.isAlive() || player.isSpectator()) continue;
            if (EntityUtil.isInvisible(player)) continue;

            if (player == mc.player) {
                if (!this.showSelf.get() || !inThirdPerson) continue;
            }

            double distSq = mc.player.distanceToSqr(player);
            if (distSq > 64.0 * 64.0) continue;
            double dist = Math.sqrt(distSq);

            if (player != mc.player && !isPlayerVisible(mc, player)) {
                continue;
            }

            double wx = Mth.lerp(tickDelta, player.xOld, player.getX());
            double wy = Mth.lerp(tickDelta, player.yOld, player.getY()) + player.getBbHeight() + 0.40;
            double wz = Mth.lerp(tickDelta, player.zOld, player.getZ());

            boolean onScreen = ProjectUtil.toScreen(wx, wy, wz, tickDelta, scratchScreenPos);
            if (!onScreen || !ProjectUtil.isOnScreen(scratchScreenPos)) continue;

            PlayerTagState state = stateMap.computeIfAbsent(player.getUUID(), u -> new PlayerTagState());
            state.lastSeenTime = nowMs;

            state.smoothX = scratchScreenPos.x;
            state.smoothY = scratchScreenPos.y;
            state.smoothInit = true;

            renderSingleTag(context, mc, player, state, dist);
        }

        this.stateMap.entrySet().removeIf(e -> nowMs - e.getValue().lastSeenTime > 4000L);
        if (VISIBILITY_CACHE.size() > 300) {
            VISIBILITY_CACHE.entrySet().removeIf(e -> nowMs > (e.getValue() >>> 1));
        }
        DrawBatcher.flushPending();

        if (this.showItems.get()) {
            renderItemTags(context, mc, tickDelta);
        }
    }

    private void renderSingleTag(GuiGraphicsExtractor context, Minecraft mc, Player player, PlayerTagState state, double dist) {
        float maxHp = Math.max(1.0f, player.getMaxHealth());
        float currentHp = Mth.clamp(player.getHealth(), 0.0f, maxHp);
        float absorption = Math.max(0.0f, player.getAbsorptionAmount());

        float distScale = (float) Mth.clamp(1.0 - (dist - 6.0) * 0.016, 0.68, 1.22);
        float tagScale = 0.75f * distScale;

        Font font = Fonts.ROCKSTAR_ROUND_BOLD;
        float fontSize = 11.5f;

        String rawName = player.getScoreboardName();
        if (rawName == null || rawName.isEmpty()) {
            rawName = player.getName().getString();
        }
        if (rawName != null) {
            if (rawName.contains("🍳") || rawName.contains("🥚")) {
                rawName = rawName.replace("🍳", "").replace("🥚", "").trim();
            }
        } else {
            rawName = "Player";
        }
        boolean isFriend = FriendManager.getInstance().isFriend(rawName);

        float nameW = font.a(rawName, fontSize);
        int nameColor = isFriend ? 0xFF38BDF8 : 0xFFFFFFFF;

        Globals globals = Globals.getInstance();
        boolean isEgg = globals != null && globals.isEnabled() && globals.isInNametag() && Globals.isEggUser(player);
        float eggSize = 10.0f;
        float eggGap = 3.5f;
        float eggW = isEgg ? (eggSize + eggGap) : 0.0f;

        int latency = -1;
        var entry = mc.getConnection() != null ? mc.getConnection().getPlayerInfo(player.getUUID()) : null;
        if (entry != null) {
            latency = entry.getLatency();
        }
        String pingText = (this.showPing.get() && latency >= 0) ? (latency + "ms") : null;
        float pingTextOffset = 6.0f;
        float pingW = pingText != null ? pingTextOffset + font.a(pingText, fontSize) : 0.0f;
        int pingDotColor;
        if (latency < 80) pingDotColor = 0xFF4ADE80;
        else if (latency < 160) pingDotColor = 0xFFFACC15;
        else pingDotColor = 0xFFF87171;

        String hpText = null;
        float hpW = 0.0f;
        float hpSuffixSize = fontSize * 6.5f / 9.5f;
        float hpSuffixGap = 0.5f;
        int hpColor = 0xFF22C55E;
        if (this.showHealth.get()) {
            float totalHp = currentHp + absorption;
            hpText = Integer.toString((int) Math.ceil(totalHp));
            hpW = font.a(hpText, fontSize);

            float hpRatio = currentHp / maxHp;
            if (absorption > 0.0f) {
                hpColor = 0xFFF59E0B;
            } else if (hpRatio >= 0.70f) {
                hpColor = 0xFF22C55E;
            } else if (hpRatio >= 0.35f) {
                hpColor = 0xFFFACC15;
            } else {
                hpColor = 0xFFEF4444;
            }
        }

        float padX = 7.0f;
        float gap = 5.0f;
        float contentW = nameW + eggW;
        if (pingText != null) contentW += pingW + gap;
        if (hpText != null) contentW += hpW + hpSuffixGap + Fonts.b.a("hp", hpSuffixSize) + gap;

        float cardW = Math.max(44.0f, contentW + padX * 2.0f);
        float cardH = 15.0f;
        float cardRadius = 4.0f;

        float alphaFactor = this.bgAlpha.getValueFloat() / 100.0f;
        float cardX = -cardW / 2.0f;
        float cardY = -cardH;

        if (this.showArmor.get()) {
            DrawBatcher.flushPending();
            context.pose().pushMatrix();
            context.pose().translate(state.smoothX, state.smoothY);
            context.pose().scale(tagScale, tagScale);
            renderArmorItems(context, mc, player, 0.0f, cardY - 2.0f);
            context.pose().popMatrix();
        }

        Matrix3x2f tagMat = this.tagMat.identity().translate(state.smoothX, state.smoothY).scale(tagScale, tagScale);

        int bgColor = ColorUtil.rgba(14, 16, 22, (int) (220 * alphaFactor));
        Draw2DProcessor.INSTANCE.drawRect(tagMat, cardX, cardY, cardW, cardH, cardRadius, bgColor);

        int sheenCol = ColorUtil.rgba(255, 255, 255, (int) (14 * alphaFactor));
        Draw2DProcessor.INSTANCE.drawGradient(tagMat, cardX, cardY, cardW, cardH * 0.5f, cardRadius, sheenCol, sheenCol, 0, 0);

        float curX = -contentW / 2.0f;
        float centerY = cardY + cardH / 2.0f;
        float textY = font.a(fontSize, centerY);

        if (pingText != null) {
            float dotR = 1.8f;
            float dotX = curX + 2.0f;
            Draw2DProcessor.INSTANCE.drawRect(tagMat, dotX - dotR, centerY - dotR, dotR * 2.0f, dotR * 2.0f, dotR, pingDotColor);
            font.a(tagMat, pingText, curX + pingTextOffset, textY, fontSize, ColorUtil.rgba(203, 213, 225, 235));
            curX += pingW + gap;
        }

        if (isEgg) {
            float eggY = centerY - eggSize / 2.0f;
            Draw2DProcessor.INSTANCE.a(tagMat, EGG_LOGO, curX, eggY, eggSize, eggSize, 0.0f, 0xFFFFFFFF);
            curX += eggW;
        }

        font.a(tagMat, rawName, curX, textY, fontSize, nameColor);
        curX += nameW + gap;

        if (hpText != null) {
            font.a(tagMat, hpText, curX, textY, fontSize, hpColor);
            Fonts.b.a(tagMat, "hp", curX + hpW + hpSuffixGap, Fonts.b.a(hpSuffixSize, centerY),
                    hpSuffixSize, ColorUtil.rgba(156, 163, 175, 210));
        }
    }

    private void renderItemTags(GuiGraphicsExtractor context, Minecraft mc, float tickDelta) {
        AABB searchBox = mc.player.getBoundingBox().inflate(48.0);
        List<ItemEntity> items = mc.level.getEntitiesOfClass(ItemEntity.class, searchBox, e -> e.isAlive() && !e.getItem().isEmpty());
        if (items.isEmpty()) return;

        Font font = Fonts.b;
        float fontSize = 10.0f;
        float detailsSize = 8.5f;
        float alphaFactor = this.bgAlpha.getValueFloat() / 100.0f;
        int bgColor = ColorUtil.rgba(14, 16, 22, (int) (210 * alphaFactor));

        for (ItemEntity item : items) {
            ItemStack stack = item.getItem();
            boolean valuable = isValuable(stack);
            if (this.onlyValuable.get() && !valuable) continue;

            double distSq = mc.player.distanceToSqr(item);
            if (distSq > 48.0 * 48.0) continue;
            double dist = Math.sqrt(distSq);

            if (!isItemVisible(mc, item)) continue;

            double wx = Mth.lerp(tickDelta, item.xOld, item.getX());
            double wy = Mth.lerp(tickDelta, item.yOld, item.getY()) + item.getBbHeight() + 0.35;
            double wz = Mth.lerp(tickDelta, item.zOld, item.getZ());

            boolean onScreen = ProjectUtil.toScreen(wx, wy, wz, tickDelta, scratchItemPos);
            if (!onScreen || !ProjectUtil.isOnScreen(scratchItemPos)) continue;

            String name = stack.getHoverName().getString();
            int count = stack.getCount();
            String countText = count > 1 ? "×" + count : "";

            float distScale = (float) Mth.clamp(1.0 - (dist - 4.0) * 0.02, 0.65, 1.15);
            float tagScale = 0.70f * distScale;

            boolean drawIcon = this.itemIcons.get();
            float iconSize = 10.0f;
            float iconGap = 2.5f;

            float nameW = font.a(name, fontSize);
            float countW = countText.isEmpty() ? 0.0f : 3.0f + font.a(countText, detailsSize);

            float padX = 4.5f;
            float contentW = nameW + countW + (drawIcon ? iconSize + iconGap : 0.0f);
            float cardW = contentW + padX * 2.0f;
            float cardH = 13.0f;
            float cardX = -cardW / 2.0f;
            float cardY = -cardH;

            Matrix3x2f tagMat = this.tagMat.identity().translate(scratchItemPos.x, scratchItemPos.y).scale(tagScale, tagScale);

            Draw2DProcessor.INSTANCE.drawRect(tagMat, cardX, cardY, cardW, cardH, 3.0f, bgColor);

            float curX = cardX + padX + (drawIcon ? iconSize + iconGap : 0.0f);
            float centerY = cardY + cardH / 2.0f;
            font.drawCentered(tagMat, name, curX + nameW / 2.0f, centerY, fontSize, 0xFFF2F3F6, 0.0f);
            if (!countText.isEmpty()) {
                font.drawCentered(tagMat, countText, curX + nameW + (countW + 3.0f) / 2.0f, centerY,
                        detailsSize, 0xFFB3BAC6, 0.0f);
            }

            if (drawIcon) {
                DrawBatcher.flushPending();
                context.pose().pushMatrix();
                context.pose().translate(scratchItemPos.x, scratchItemPos.y);
                context.pose().scale(tagScale, tagScale);
                context.pose().translate(cardX + padX, cardY + (cardH - iconSize) / 2.0f);
                context.pose().scale(iconSize / 16.0f, iconSize / 16.0f);
                context.item(stack, 0, 0);
                context.pose().popMatrix();
            }
        }

        DrawBatcher.flushPending();
    }

    public void renderWorld3D(PoseStack matrices, Camera camera, float tickDelta, WorldMeshBuffer immediate, Vec3 camPos) {
        if (!isEnabled() || !this.showItems.get() || !this.lootBeam.get()) return;
        ItemESP itemESP = egg.client.module.ModuleManager.getInstance().getModule(ItemESP.class);
        if (itemESP != null && itemESP.arePillarsActive()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

        double maxDistSq = 56.0 * 56.0;
        AABB searchBox = mc.player.getBoundingBox().inflate(56.0);
        List<ItemEntity> items = mc.level.getEntitiesOfClass(ItemEntity.class, searchBox, e -> e.isAlive() && !e.getItem().isEmpty());
        if (items.isEmpty()) return;

        VertexConsumer lightBuf = immediate.getBuffer(RenderTypes.lightning());
        long nowMs = System.currentTimeMillis();
        float spin = (nowMs % 4000L) / 4000.0f * (float) (2.0 * Math.PI);
        float pulse = 0.80f + 0.20f * (float) Math.sin((nowMs % 1600L) / 1600.0 * Math.PI * 2.0);

        BlockPos.MutableBlockPos mut = new BlockPos.MutableBlockPos();

        for (ItemEntity item : items) {
            ItemStack stack = item.getItem();
            if (!isValuable(stack)) continue;

            double distSq = mc.player.distanceToSqr(item);
            if (distSq > maxDistSq) continue;

            double ix = Mth.lerp(tickDelta, item.xOld, item.getX());
            double iy = Mth.lerp(tickDelta, item.yOld, item.getY()) + 0.05;
            double iz = Mth.lerp(tickDelta, item.zOld, item.getZ());

            int color = getLootColor(stack);
            int cr = (color >> 16) & 0xFF;
            int cg = (color >> 8) & 0xFF;
            int cb = color & 0xFF;

            double maxY = iy + 18.0;
            int checkX = Mth.floor(ix);
            int checkZ = Mth.floor(iz);
            int startY = Mth.floor(iy);
            int endY = Mth.floor(iy + 18.0);
            for (int cy = startY + 1; cy <= endY; cy++) {
                mut.set(checkX, cy, checkZ);
                if (mc.level.getBlockState(mut).isSolid()) {
                    maxY = cy;
                    break;
                }
            }
            float beamHeight = (float) Math.max(1.8, maxY - iy);

            renderLootBeam(lightBuf, ix, iy, iz, camPos, beamHeight, cr, cg, cb, spin, pulse);
        }
    }

    private void renderLootBeam(VertexConsumer buf, double bx, double by, double bz, Vec3 camPos,
                                float height, int r, int g, int b, float spin, float pulse) {
        int segs = 8;
        float rCore = 0.08f;
        float rGlow = 0.26f;
        float rRing = 0.50f;

        int aCoreBase = Math.min(255, (int) (220 * pulse));
        int aGlowBase = Math.min(255, (int) (90 * pulse));

        float yBase = (float) (by - camPos.y);
        float yTop = yBase + height;

        for (int i = 0; i < segs; i++) {
            double a0 = spin + (i * 2.0 * Math.PI / segs);
            double a1 = spin + ((i + 1) * 2.0 * Math.PI / segs);

            float c0 = (float) Math.cos(a0);
            float s0 = (float) Math.sin(a0);
            float c1 = (float) Math.cos(a1);
            float s1 = (float) Math.sin(a1);

            float x0_c = (float) (bx + c0 * rCore - camPos.x);
            float z0_c = (float) (bz + s0 * rCore - camPos.z);
            float x1_c = (float) (bx + c1 * rCore - camPos.x);
            float z1_c = (float) (bz + s1 * rCore - camPos.z);

            buf.addVertex(x0_c, yBase, z0_c).setColor(255, 255, 255, aCoreBase);
            buf.addVertex(x1_c, yBase, z1_c).setColor(255, 255, 255, aCoreBase);
            buf.addVertex(x1_c, yTop, z1_c).setColor(r, g, b, 0);
            buf.addVertex(x0_c, yTop, z0_c).setColor(r, g, b, 0);

            float x0_g = (float) (bx + c0 * rGlow - camPos.x);
            float z0_g = (float) (bz + s0 * rGlow - camPos.z);
            float x1_g = (float) (bx + c1 * rGlow - camPos.x);
            float z1_g = (float) (bz + s1 * rGlow - camPos.z);

            buf.addVertex(x0_g, yBase, z0_g).setColor(r, g, b, aGlowBase);
            buf.addVertex(x1_g, yBase, z1_g).setColor(r, g, b, aGlowBase);
            buf.addVertex(x1_g, yTop, z1_g).setColor(r, g, b, 0);
            buf.addVertex(x0_g, yTop, z0_g).setColor(r, g, b, 0);

            float rx0_in = (float) (bx + c0 * (rRing * 0.35f) - camPos.x);
            float rz0_in = (float) (bz + s0 * (rRing * 0.35f) - camPos.z);
            float rx1_in = (float) (bx + c1 * (rRing * 0.35f) - camPos.x);
            float rz1_in = (float) (bz + s1 * (rRing * 0.35f) - camPos.z);
            float rx0_out = (float) (bx + c0 * rRing - camPos.x);
            float rz0_out = (float) (bz + s0 * rRing - camPos.z);
            float rx1_out = (float) (bx + c1 * rRing - camPos.x);
            float rz1_out = (float) (bz + s1 * rRing - camPos.z);
            float ringY = yBase + 0.02f;

            buf.addVertex(rx0_in, ringY, rz0_in).setColor(r, g, b, (int) (160 * pulse));
            buf.addVertex(rx1_in, ringY, rz1_in).setColor(r, g, b, (int) (160 * pulse));
            buf.addVertex(rx1_out, ringY, rz1_out).setColor(r, g, b, 0);
            buf.addVertex(rx0_out, ringY, rz0_out).setColor(r, g, b, 0);
        }
    }

    private void renderArmorItems(GuiGraphicsExtractor context, Minecraft mc, Player player, float centerX, float bottomY) {
        scratchArmorList.clear();

        ItemStack main = player.getMainHandItem();
        if (!main.isEmpty()) scratchArmorList.add(main);

        ItemStack helm = player.getItemBySlot(EquipmentSlot.HEAD);
        if (!helm.isEmpty()) scratchArmorList.add(helm);

        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        if (!chest.isEmpty()) scratchArmorList.add(chest);

        ItemStack legs = player.getItemBySlot(EquipmentSlot.LEGS);
        if (!legs.isEmpty()) scratchArmorList.add(legs);

        ItemStack feet = player.getItemBySlot(EquipmentSlot.FEET);
        if (!feet.isEmpty()) scratchArmorList.add(feet);

        ItemStack off = player.getOffhandItem();
        if (!off.isEmpty()) scratchArmorList.add(off);

        if (scratchArmorList.isEmpty()) return;

        float itemSize = 14.0f;
        float spacing = 2.0f;
        float totalW = scratchArmorList.size() * itemSize + (scratchArmorList.size() - 1) * spacing;
        float startX = centerX - totalW / 2.0f;
        float startY = bottomY - itemSize;

        for (int i = 0; i < scratchArmorList.size(); i++) {
            ItemStack stack = scratchArmorList.get(i);
            int ix = Math.round(startX + i * (itemSize + spacing));
            int iy = Math.round(startY);

            context.pose().pushMatrix();
            context.pose().translate(ix, iy);
            context.pose().scale(itemSize / 16.0f, itemSize / 16.0f);
            context.item(stack, 0, 0);
            if (mc.font != null) {
                context.itemDecorations(mc.font, stack, 0, 0);
            }
            context.pose().popMatrix();
        }
    }
}
