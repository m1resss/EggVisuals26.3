package egg.client.ui.screen;

import com.mojang.blaze3d.platform.InputConstants;
import egg.client.render.msdf.Draw2DProcessor;
import egg.client.render.msdf.pipeline.DrawBatcher;
import egg.client.util.ColorUtil;
import egg.client.util.PsMenuSounds;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.ArrayList;
import egg.client.render.msdf.Font;
import egg.client.render.msdf.Fonts;
import egg.client.render.DynamicGuiTextures;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;

public class PsMultiplayerScreen extends Screen {
    private static final DateTimeFormatter CLOCK_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private static final String[] MORE_ITEMS = {
            "Обновить список",
            "Список серверов",
            "Назад в меню",
            "Фон · Сумерки", "Фон · Орбита", "Фон · Сияние", "Фон · Свои обои",
            "Вернуть общий фон"
    };

    private static final long START_NANOS = System.nanoTime();

    static float clockSeconds() { return (System.nanoTime()-START_NANOS)*1e-9f; }

    private final Screen parent;
    private final PsMenuWallpaper wallpaper = new PsMenuWallpaper();
    private final PsServerStrip serverStrip = new PsServerStrip();

    private int activeTab = 0; // 0 = Игры (Сервера), 1 = Мультимедиа
    private float tabSlideAnim = 0.0f;
    private float gamesTabHover;
    private float mediaTabHover;
    private float backHover;

    private int selectedTile = 0;
    private int selectedMedia = 0;
    private float gameScrollX = 0.0f;
    private float targetGameScrollX = 0.0f;
    private float heroFadeAnim = 1.0f;
    private final float[] mediaSelectAnim = new float[PsMenuWallpaper.NAMES.length];
    private final float[] mediaHoverAnim = new float[PsMenuWallpaper.NAMES.length];

    private float playBtnHover;
    private float moreBtnHover;
    private boolean moreMenuOpen;
    private float moreMenuAnim;
    private final float[] moreItemHover = new float[MORE_ITEMS.length];

    private static final int[] GLOW_PRESETS = {
            PsMenuWallpaper.DEFAULT_GLOW_COLOR,
            0xFF66B8FF,
            0xFFB478FF,
            0xFF5CE6B0,
            0xFFFF6E9C,
            0xFFF2F5FF
    };
    private static final int[] HUE_STOPS = {
            0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF, 0xFFFF0000
    };
    private float colorBtnHover;
    private float colorResetHover;
    private boolean colorPickerOpen;
    private float colorPickerAnim;
    private boolean draggingSv;
    private boolean draggingHue;
    private float pickerH = 0.098f, pickerS = 0.53f, pickerV = 1.0f;
    private float pickerX, pickerY, pickerW, pickerHBox;
    private float svX, svY, svW, svH;
    private float hueX, hueY, hueW, hueH;

    private float fileBtnHover;
    private float weBtnHover;
    private float weRefreshHover;
    private boolean workshopPickerOpen;
    private float workshopPickerAnim;
    private float workshopX, workshopY, workshopW, workshopH;
    private float workshopScroll, workshopTargetScroll, workshopMaxScroll;

    private long lastFrameNanos;
    private float openFadeAnim;
    private float tiltX;
    private float tiltY;

    private final boolean singleplayer;
    private final boolean seamlessSwitch;
    private boolean switchingLibrary;
    private final PsWorldStrip worlds = new PsWorldStrip();
    private String previousWorld;

    private List<PsServerStrip.Tile> tiles() {
        return singleplayer ? worlds.tiles : serverStrip.getTiles();
    }

    private void launch(PsServerStrip.Tile tile) {
        if (singleplayer) PsWorldStrip.launch(this,minecraft,tile);
        else serverStrip.launch(this,minecraft,tile);
    }

    private void showLibrary(boolean solo) {
        if (singleplayer == solo) switchTab(0);
        else {
            PsMenuSounds.playTab();
            switchingLibrary = true;
            minecraft.gui.setScreen(new PsMultiplayerScreen(parent, solo, true, tiltX, tiltY));
        }
    }

    public PsMultiplayerScreen(Screen parent) { this(parent, false, false, 0f, 0f); }

    public PsMultiplayerScreen(Screen parent, boolean singleplayer) {
        this(parent, singleplayer, false, 0f, 0f);
    }

    private PsMultiplayerScreen(Screen parent, boolean singleplayer, boolean seamlessSwitch, float initialTiltX, float initialTiltY) {
        super(Component.literal(singleplayer ? "Одиночная игра" : "Сетевая игра"));
        this.singleplayer = singleplayer;
        this.seamlessSwitch = seamlessSwitch;
        this.parent = parent;
        this.tiltX = initialTiltX;
        this.tiltY = initialTiltY;
    }

    @Override
    protected void init() {
        super.init();
        PsMenuSounds.preloadAsync();
        if (minecraft != null) {
            wallpaper.loadSaved(minecraft);
            PsCustomWallpaper.onScreenOpened();
            selectedMedia = wallpaper.getActiveMode();
            syncPickerFromColor(wallpaper.getGlowColor());
            if(singleplayer) worlds.reload(minecraft);
            else serverStrip.reload(minecraft);
            if (selectedTile >= tiles().size()) {
                selectedTile = 0;
            }
        }
        tabSlideAnim = activeTab;
        gameScrollX = selectedTile*68f;
        heroFadeAnim = 0.0f;
        openFadeAnim = seamlessSwitch ? 1.0f : 0.0f;
        hits.clear();
        for(int i=0;i<tiles().size();i++)tiles().get(i).selectAnim=i==selectedTile?1:0;
        for (int i = 0; i < mediaSelectAnim.length; i++) {
            mediaSelectAnim[i] = (i == selectedMedia) ? 1.0f : 0.0f;
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (minecraft != null) {
            if (!singleplayer) serverStrip.tick(minecraft);
            else {
                boolean waiting = worlds.tiles.isEmpty();
                worlds.tick(minecraft);
                if (waiting && !worlds.tiles.isEmpty()) {
                    selectedTile = 0;
                    for (int i=0;i<worlds.tiles.size();i++) {
                        var world = worlds.tiles.get(i).world;
                        if (world!=null && world.getLevelId().equals(previousWorld)) selectedTile=i;
                    }
                    worlds.tiles.get(selectedTile).selectAnim=1;
                    gameScrollX=68f*selectedTile;
                    heroFadeAnim=0;
                }
            }
        }
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return true;
    }

    @Override
    public void onClose() {
        if (moreMenuOpen) {
            moreMenuOpen = false;
            PsMenuSounds.playBack();
            return;
        }
        if (colorPickerOpen) {
            closeColorPicker();
            PsMenuSounds.playBack();
            return;
        }
        if (workshopPickerOpen) {
            workshopPickerOpen = false;
            PsMenuSounds.playBack();
            return;
        }
        PsMenuSounds.playBack();
        if (minecraft != null) {
            minecraft.gui.setScreen(parent != null ? parent : new EggTitleScreen());
        }
    }

    @Override
    public void removed() {
        super.removed();
        if (!switchingLibrary) {
            PsCustomWallpaper.onScreenClosed();
        }
        if (singleplayer) {
            if (selectedTile < worlds.tiles.size()) {
                var world = worlds.tiles.get(selectedTile).world;
                previousWorld = world==null ? null : world.getLevelId();
            }
            worlds.close(minecraft);
        } else serverStrip.close(minecraft);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
    }

    public void renderMenu(int mouseX, int mouseY) {
        if (minecraft == null || minecraft.getWindow() == null) return;
        PsMenuSounds.keepAmbientAlive(false);

        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f : Mth.clamp((now - lastFrameNanos) * 1.0e-9f, 0.001f, 0.05f);
        lastFrameNanos = now;
        float timeSec = (now - START_NANOS) * 1.0e-9f;

        openFadeAnim = Math.min(1.0f, openFadeAnim + dt * 5.5f);
        float revealAlpha = smooth(openFadeAnim);

        float sw = width;
        float sh = height;

        float normMx = Mth.clamp((mouseX - sw * 0.5f) / Math.max(1.0f, sw * 0.5f), -1.0f, 1.0f);
        float normMy = Mth.clamp((mouseY - sh * 0.5f) / Math.max(1.0f, sh * 0.5f), -1.0f, 1.0f);
        float tiltK = 1.0f - (float) Math.exp(-dt * 5.5f);
        tiltX = Mth.lerp(tiltK, tiltX, normMx);
        tiltY = Mth.lerp(tiltK, tiltY, normMy);


        float fastK = 1.0f - (float) Math.exp(-dt * 14.0f);
        float smoothK = 1.0f - (float) Math.exp(-dt * 10.5f);
        tabSlideAnim = Math.clamp(tabSlideAnim + (activeTab == 1 ? dt : -dt) * 5.5f, 0f, 1f);
        heroFadeAnim = Math.min(1.0f, heroFadeAnim + dt * 5.5f);
        moreMenuAnim = Mth.lerp(fastK, moreMenuAnim, moreMenuOpen ? 1.0f : 0.0f);
        if (!moreMenuOpen && moreMenuAnim < 0.005f) moreMenuAnim = 0.0f;
        boolean showPicker = activeTab == 1 && selectedMedia == 2 && colorPickerOpen;
        colorPickerAnim = Mth.lerp(fastK, colorPickerAnim, showPicker ? 1.0f : 0.0f);
        if (!showPicker && colorPickerAnim < 0.005f) colorPickerAnim = 0.0f;
        boolean showWorkshop = activeTab == 1 && selectedMedia == PsMenuWallpaper.MODE_CUSTOM && workshopPickerOpen;
        workshopPickerAnim = Mth.lerp(fastK, workshopPickerAnim, showWorkshop ? 1.0f : 0.0f);
        if (!showWorkshop && workshopPickerAnim < 0.005f) workshopPickerAnim = 0.0f;



        List<PsServerStrip.Tile> tiles = tiles();
        for (int i = 0; i < tiles.size(); i++) {
            PsServerStrip.Tile tile = tiles.get(i);
            tile.selectAnim = Mth.lerp(smoothK, tile.selectAnim, i == selectedTile ? 1.0f : 0.0f);
        }
        for (int i = 0; i < mediaSelectAnim.length; i++) {
            mediaSelectAnim[i] = Mth.lerp(smoothK, mediaSelectAnim[i], i == selectedMedia ? 1.0f : 0.0f);
        }

        boolean prevBatch = DrawBatcher.isEnabled();
        DrawBatcher.setEnabledSilent(true);
        try {
            String key = activeTab == 0 && selectedTile < tiles.size() ? serverKey(tiles.get(selectedTile)) : "";
            wallpaper.update(key, dt);
            wallpaper.render(minecraft, sw, sh, timeSec, tiltX, tiltY, revealAlpha);

            // 2. Cinematic dark vignette
            Draw2DProcessor draw = Draw2DProcessor.INSTANCE;
            draw.drawGradient(null, 0f, 0f, sw, sh * 0.30f, 0f,
                    ColorUtil.withAlphaFloat(0xFF040710, 0.56f * revealAlpha),
                    ColorUtil.withAlphaFloat(0xFF040710, 0.56f * revealAlpha),
                    0x00040710, 0x00040710);
            draw.drawGradient(null, 0f, sh * 0.36f, sw, sh * 0.64f, 0f,
                    0x00040710, 0x00040710,
                    ColorUtil.withAlphaFloat(0xFF03060D, 0.80f * revealAlpha),
                    ColorUtil.withAlphaFloat(0xFF03060D, 0.60f * revealAlpha));
            draw.drawGradient(null, 0f, 0f, sw * 0.62f, sh, 0f,
                    ColorUtil.withAlphaFloat(0xFF03060D, 0.54f * revealAlpha),
                    0x0003060D,
                    ColorUtil.withAlphaFloat(0xFF03060D, 0.64f * revealAlpha),
                    0x0003060D);

            DrawBatcher.flushPending();
            Draw2DProcessor.INSTANCE.getBlurPipeline().capture(12.0f, 2);

            float unit = scale();
            ui.identity().scale(unit);
            viewWidth = sw / unit;
            viewHeight = sh / unit;
            pointerX = mouseX / unit;
            pointerY = mouseY / unit;
            hits.clear();
            topBar(fastK, revealAlpha);
            float contentAlpha = revealAlpha * smooth(Math.abs(2*tabSlideAnim-1));
            if (tabSlideAnim < .5f && !tiles.isEmpty())
                games(tiles, fastK, smoothK, contentAlpha, timeSec);
            else if (tabSlideAnim < .5f && singleplayer)
                centered(BOOK,"Загрузка миров…",viewWidth/2,viewHeight/2,16,ink(WHITE,contentAlpha));
            else if (tabSlideAnim >= .5f)
                media(fastK, contentAlpha, timeSec);
            if (moreMenuAnim > .005f) more(fastK, revealAlpha * moreMenuAnim);
            if (colorPickerAnim > .005f) glowColorPicker(fastK, revealAlpha * colorPickerAnim);
            if (workshopPickerAnim > .005f) workshopPicker(fastK, revealAlpha * workshopPickerAnim);
            DrawBatcher.flushPending();
        } finally {
            DrawBatcher.setEnabledSilent(prevBatch);
        }
    }

    private static final Font BOOK = Fonts.sfRegular, MEDIUM = Fonts.b;
    private static final int WHITE=0xFFF9FBFF, SILVER=0xFFBBC4D5;
    private static final Identifier GEAR=Identifier.fromNamespaceAndPath("egg","textures/icons/menu_gear.png");
    private final Matrix3x2f ui=new Matrix3x2f();
    private final Draw2DProcessor paint=Draw2DProcessor.INSTANCE;
    private final List<Hit> hits=new ArrayList<>();
    private float viewWidth,viewHeight,pointerX,pointerY;
    private float gearHover;

    private record Hit(float x,float y,float w,float h,Runnable action) {}
    private float scale(){return Math.max(.01f,Math.min(width/840f,height/500f));}
    private float gutter(){return viewWidth*.05f;}
    private float heroX(){return viewWidth*.076f;}
    private float actionY(){return viewHeight*.863f;}
    private boolean hover(float x,float y,float w,float h){return inRect(pointerX,pointerY,x,y,w,h);}
    private void hit(float x,float y,float w,float h,Runnable action){
        hits.add(new Hit(x,y,w,h,action));
    }
    private static int ink(int color,float alpha){
        return ColorUtil.withAlphaFloat(color,Math.clamp(alpha,0f,1f));
    }
    private void text(Font font,String value,float x,float mid,float size,int color){
        font.a(ui,value,x,font.a(size,mid),size,color);
    }
    private void centered(Font font,String value,float cx,float cy,float size,int color){
        text(font,value,cx-font.a(value,size)*.5f,cy,size,color);
    }
    private String fit(Font font,String value,float size,float limit){
        if(font.a(value,size)<=limit)return value;
        int n=value.length();
        while(n>0 && font.a(value.substring(0,n)+"...",size)>limit)n=value.offsetByCodePoints(n,-1);
        return value.substring(0,n)+"...";
    }
    private void glass(float x,float y,float w,float h,float r,float alpha){
        paint.drawRoundedBlur(ui,x,y,w,h,r,alpha);
        paint.drawGradient(ui,x,y,w,h,r,ink(0xFF303544,.61f*alpha),ink(0xFF252A38,.58f*alpha),
                ink(0xFF161A25,.7f*alpha),ink(0xFF10131C,.65f*alpha));
        paint.drawOutline(ui,x,y,w,h,r,.55f,ink(WHITE,.1f*alpha));
    }

    private void topBar(float k,float alpha){
        float x=gutter(), y=32;
        String solo="Одиночная игра", games="Сетевая игра", media="Обои";
        float soloW=MEDIUM.a(solo,16), gamesX=x+soloW+32, gamesW=MEDIUM.a(games,16);
        float mediaX=gamesX+gamesW+32, mediaW=MEDIUM.a(media,16);
        boolean overSolo=hover(x-8,y-15,soloW+16,30);
        float soloFocus=singleplayer ? 1-tabSlideAnim : 0;
        float networkFocus=singleplayer ? 0 : 1-tabSlideAnim;
        paint.drawRect(ui,x-11,y-15,soloW+22,30,15,ink(WHITE,alpha*soloFocus));
        text(MEDIUM,solo,x,y,16,ink(ColorUtil.lerp(WHITE,0xFF131621,soloFocus),alpha*(overSolo?1:.8f+.2f*soloFocus)));
        hit(x-12,y-16,soloW+24,32,()->showLibrary(true));
        gamesTabHover=Mth.lerp(k,gamesTabHover,hover(gamesX-12,y-16,gamesW+24,32)?1:0);
        mediaTabHover=Mth.lerp(k,mediaTabHover,hover(mediaX-12,y-16,mediaW+24,32)?1:0);
        paint.drawRect(ui,gamesX-11,y-15,gamesW+22,30,15,ink(WHITE,alpha*networkFocus));
        paint.drawRect(ui,mediaX-11,y-15,mediaW+22,30,15,ink(WHITE,alpha*tabSlideAnim));
        text(MEDIUM,games,gamesX,y,16,ink(ColorUtil.lerp(WHITE,0xFF131621,networkFocus),alpha*(1-.2f*(1-networkFocus)*(1-gamesTabHover))));
        text(MEDIUM,media,mediaX,y,16,ink(ColorUtil.lerp(WHITE,0xFF131621,tabSlideAnim),alpha*(1-.2f*(1-tabSlideAnim)*(1-mediaTabHover))));
        hit(gamesX-12,y-16,gamesW+24,32,()->showLibrary(false));
        hit(mediaX-12,y-16,mediaW+24,32,()->switchTab(1));
        String clock=LocalTime.now().format(CLOCK_FMT);
        float end=viewWidth-x;
        text(BOOK,clock,end-BOOK.a(clock,16),y,16,ink(WHITE,.94f*alpha));
        float profile=end-83, gear=profile-47, back=gear-72;
        paint.drawRect(ui,profile-12,y-12,24,24,12,ink(0xFF292F40,alpha));
        paint.a(ui,DynamicGuiTextures.getEggMark(),profile-8,y-8,16,16,0,ink(WHITE,alpha));
        paint.drawOutline(ui,profile-12,y-12,24,24,12,.6f,ink(WHITE,.25f*alpha));
        backHover=Mth.lerp(k,backHover,hover(back-7,y-14,56,28)?1:0);
        gearHover=Mth.lerp(k,gearHover,hover(gear-16,y-16,32,32)?1:0);
        paint.drawRect(ui,gear-16,y-16,32,32,16,ink(WHITE,.16f*gearHover*alpha));
        paint.a(ui,GEAR,gear-9,y-9,18,18,0,ink(WHITE,alpha));
        text(BOOK,"Назад",back,y,13,ink(WHITE,(.68f+.32f*backHover)*alpha));
        hit(back-7,y-14,56,28,this::onClose);
        hit(gear-16,y-16,32,32,()->{PsMenuSounds.playConfirm();minecraft.gui.setScreen(new OptionsScreen(this,minecraft.options));});
    }

    private void focus(float x,float y,float w,float h,float radius,float selected,float hover,float alpha){
        paint.drawOutline(ui,x,y,w,h,radius,.65f,ink(WHITE,(.15f+.35f*hover)*alpha));
        if(selected>.01f){
            paint.drawGlow(ui,x-2,y-2,w+4,h+4,radius+2,ink(0xFFA8CBFF,.16f*selected*alpha),9);
            paint.drawOutline(ui,x-2.6f,y-2.6f,w+5.2f,h+5.2f,radius+2.6f,1.05f,ink(WHITE,selected*alpha));
        }
    }

    private void games(List<PsServerStrip.Tile> tiles,float k,float scrollK,float alpha,float time){
        selectedTile=Math.clamp(selectedTile,0,tiles.size()-1);
        PsServerStrip.Tile current=tiles.get(selectedTile);
        boolean library=current.kind==PsServerStrip.Kind.ADD_SERVER;
        float left=heroX(), top=82, gap=12;
        targetGameScrollX=selectedTile*(56+gap);
        gameScrollX=Mth.lerp(scrollK,gameScrollX,targetGameScrollX);
        float x=left-gameScrollX, right=left;
        float fade=smooth(heroFadeAnim)*alpha;
        for(int i=0;i<tiles.size();i++){
            var tile=tiles.get(i);
            float sel=tile.selectAnim, size=Mth.lerp(sel,56,78);
            float y=top+5*(1-sel);
            if(x+size>=0 && x<=viewWidth){
                boolean hot=activeTab==0&&!moreMenuOpen&&hover(x,y,size,size);
                tile.hoverAnim=Mth.lerp(k,tile.hoverAnim,hot?1:0);
                float r=size*.155f;
                if (!tile.hasIcon()) {
                    int tone=ColorUtil.lerp(tile.accentA,0xFF0D1526,.52f);
                    int topColor=ColorUtil.lerp(tile.accentB,0xFF192134,.42f);
                    paint.drawGradient(ui,x,y,size,size,r,ink(topColor,alpha),ink(tone,alpha),
                            ink(tone,alpha),ink(0xFF0D111F,alpha));
                }
                if(tile.kind==PsServerStrip.Kind.CREATE_WORLD){
                    float arm=size*.32f, thick=size*.035f;
                    paint.drawRect(ui,x+(size-arm)/2,y+(size-thick)/2,arm,thick,thick/2,ink(WHITE,alpha));
                    paint.drawRect(ui,x+(size-thick)/2,y+(size-arm)/2,thick,arm,thick/2,ink(WHITE,alpha));
                }else if(tile.kind==PsServerStrip.Kind.ADD_SERVER){
                    float side=size*.191f;
                    for(int j=0;j<4;j++){
                        float px=x+size*(.275f+.259f*(j%2)),py=y+size*(.275f+.259f*(j/2));
                        if(j==3)paint.drawOutline(ui,px,py,side,side,side*.24f,side*.14f,ink(WHITE,alpha));
                        else paint.drawRect(ui,px,py,side,side,side*.24f,ink(WHITE,(1-.12f*j)*alpha));
                    }
                }else if(tile.hasIcon()){
                    paint.a(ui,tile.iconId,x,y,size,size,r,ink(WHITE,alpha));
                }else centered(MEDIUM,tile.monogram,x+size/2,y+size/2,size*.33f,ink(WHITE,alpha));
                float lineAlpha = Math.max(sel,.42f*tile.hoverAnim);
                if (lineAlpha>.01f)
                    paint.drawOutline(ui,x-3,y-3,size+6,size+6,r+3,.95f,ink(WHITE,lineAlpha*alpha));
                if(activeTab==0){
                    int index=i;
                    hit(x,y,size,size,()->{
                        if(selectedTile==index){PsMenuSounds.playConfirm();launch(tile);}
                        else {selectedTile=index;heroFadeAnim=0;PsMenuSounds.playNav();}
                    });
                }
            }
            if(i==selectedTile)right=x+size;
            x+=size+gap;
        }
        String caption=library?"Библиотека серверов":current.title;
        float capX=right+10;
        if(viewWidth-capX-left>92 && tiles.get(selectedTile).selectAnim>.78f)
            text(BOOK,fit(BOOK,caption,13.5f,viewWidth-capX-left),capX,153,13.5f,ink(WHITE,.83f*fade));

        float hx=heroX(), hy=actionY()-159+8*(1-smooth(heroFadeAnim));
        String title=library?"Сетевая игра":current.title;
        String detail=singleplayer||library?current.subtitle:"IP   "+current.server.ip;
        float max=viewWidth*.59f;
        float titleSize=Math.clamp(34*max/Math.max(1,MEDIUM.a(title,34)),24f,34f);
        text(MEDIUM,fit(MEDIUM,title,titleSize,max),hx-1,hy,titleSize,ink(WHITE,fade));
        text(BOOK,fit(BOOK,detail,15,max),hx,hy+35,15,ink(0xFFD4D7E3,.9f*fade));
        if (singleplayer) {
            if (current.lastPlayed != null)
                text(BOOK,current.lastPlayed,hx,hy+67,13,ink(SILVER,fade));
            String play = PsWorldStrip.action(current);
            action(fit(MEDIUM,play,15,145),164,k,alpha,0,()->launch(current));
            return;
        }
        action(library?"Все серверы":"Играть",164,k,alpha,0,()->launch(current));
        status(current,tiles,fade);
    }
    private void hero(String name,String description,String kicker,float alpha){
        float x=heroX(),y=actionY()+9*(1-smooth(heroFadeAnim));
        float max=viewWidth*.54f;
        text(MEDIUM,fit(MEDIUM,kicker,10,max),x+1,y-115,10,ink(0xFFDDE7FA,.82f*alpha));
        float fs=Math.clamp(40*max/Math.max(1,MEDIUM.a(name,40)),25f,40f);
        text(MEDIUM,fit(MEDIUM,name,fs,max),x-1,y-81,fs,ink(WHITE,alpha));
        text(BOOK,fit(BOOK,description,14,max),x,y-35,14,ink(0xFFCED3DE,.93f*alpha));
    }

    private void action(String label,float w,float k,float alpha,int tab,Runnable confirm){
        float x=heroX(),y=actionY(),h=36;
        if(activeTab==tab)playBtnHover=Mth.lerp(k,playBtnHover,!moreMenuOpen&&hover(x,y,w,h)?1:0);
        float offset=1.5f*playBtnHover;
        paint.drawRect(ui,x,y-offset,w,h,18,ink(WHITE,(.9f+.1f*playBtnHover)*alpha));
        paint.drawOutline(ui,x-3,y-3-offset,w+6,h+6,21,1,ink(WHITE,alpha*(.32f+.68f*playBtnHover)));
        centered(MEDIUM,label,x+w/2,y+18-offset,15,ink(0xFF121420,alpha));
        if(activeTab==tab)hit(x,y-offset,w,h,()->{if(tab==0)PsMenuSounds.playConfirm();confirm.run();});
        if(tab!=0)return;
        float moreX=x+w+9;
        moreBtnHover=Mth.lerp(k,moreBtnHover,moreMenuOpen||hover(moreX,y,h,h)?1:0);
        glass(moreX,y,h,h,18,alpha);
        paint.drawRect(ui,moreX,y,h,h,18,ink(WHITE,alpha*moreBtnHover));
        for(int i=-1;i<=1;i++)paint.drawRect(ui,moreX+16.55f+i*5.6f,y+16.55f,2.9f,2.9f,1.45f,
                ink(ColorUtil.lerp(WHITE,0xFF101421,moreBtnHover),alpha));
        if(activeTab==0)hit(moreX,y,h,h,()->{moreMenuOpen=true;PsMenuSounds.playSelect();});
    }

    private void status(PsServerStrip.Tile tile,List<PsServerStrip.Tile> tiles,float alpha){
        ServerData server=tile.server;
        boolean library=server==null;
        boolean online=!library&&server.state()==ServerData.State.SUCCESSFUL;
        boolean pending=!library&&(server.state()==ServerData.State.INITIAL||server.state()==ServerData.State.PINGING);
        String first,second;
        if(library){
            first=String.valueOf(tiles.size()-1);
            second=String.valueOf(tiles.stream().filter(t->t.server!=null&&t.server.state()==ServerData.State.SUCCESSFUL).count());
        }else{
            first=online&&server.players!=null?server.players.online()+" / "+server.players.max():pending?"...":online?"В сети":"Офлайн";
            second=online&&server.ping>=0?server.ping+" мс":"—";
        }
        float mid = actionY()-88+8*(1-smooth(heroFadeAnim));
        float sx = heroX();
        float right = sx+24+MEDIUM.a(first,13)+53+MEDIUM.a(second,13);
        if (!library && !online) {
            String state = pending ? "Проверка связи" : "Нет ответа";
            float x = sx+14;
            paint.drawRect(ui,x-13,mid-2.5f,5,5,2.5f,ink(pending?0xFFBDDCFF:0xFFE7AE9B,alpha));
            text(BOOK,state,x,mid,13,ink(WHITE,.85f*alpha));
            return;
        }
        if (library) {
            String counts = "В сети  " + second + "     /     Всего  " + first;
            text(BOOK,counts,heroX(),mid,13,ink(WHITE,.88f*alpha));
            return;
        }
        paint.drawRect(ui,right-MEDIUM.a(second,13)-38,mid-6,.65f,12,.3f,ink(WHITE,.28f*alpha));
        float pingX = right-MEDIUM.a(second,13);
        text(MEDIUM,second,pingX,mid,13,ink(WHITE,alpha));
        int bars = server.ping < 0 ? 0 : server.ping < 65 ? 4 : server.ping < 130 ? 3 : server.ping < 220 ? 2 : 1;
        for (int j=0;j<4;j++) {
            float h = 3+3*j;
            paint.drawRect(ui,pingX-22+j*4,mid+6-h,2.6f,h,1.3f,
                    ink(j<bars ? (bars>=3 ? 0xFFA8E7D7 : 0xFFFFCF98) : WHITE,alpha*(j<bars ? 1 : .24f)));
        }
        float x = pingX-53-MEDIUM.a(first,13);
        paint.a(ui,net.minecraft.resources.Identifier.fromNamespaceAndPath("egg","textures/icons/menu_multiplayer.png"),
                x-24,mid-8,16,16,0,ink(WHITE,.84f*alpha));
        text(MEDIUM,first,x,mid,13,ink(WHITE,alpha));
    }

    private static String serverKey(PsServerStrip.Tile tile) {
        if (tile.world != null) return "world/"+tile.world.getLevelId();
        return tile.server == null ? "" : tile.server.ip.strip().toLowerCase(java.util.Locale.ROOT);
    }

    private static final int[] SKY={0xFF8462DA,0xFF468DEF,0xFFD69958,0xFF456D9E};
    private void media(float k,float alpha,float time){
        float x=gutter();
        for(int i=0;i<mediaSelectAnim.length;i++){
            int index=i;
            float sel=mediaSelectAnim[i],w=134+36*sel,h=w*.565f,y=64+2*(1-sel);
            mediaHoverAnim[i]=Mth.lerp(k,mediaHoverAnim[i],activeTab==1&&hover(x,y,w,h)?1:0);
            if (i == PsMenuWallpaper.MODE_CUSTOM && PsCustomWallpaper.hasTexture()) {
                paint.a(ui, PsCustomWallpaper.textureId(), x, y, w, h, 10, ink(WHITE, alpha));
            } else {
                int tone = i == 2 ? wallpaper.getGlowColor() : SKY[i];
                paint.drawGradient(ui,x,y,w,h,10,ink(0xFF080C18,alpha),ink(tone,alpha),
                        ink(ColorUtil.lerp(tone,0xFF121929,.52f),alpha),ink(0xFF090F21,alpha));
                for(int j=0;j<3;j++){
                    float v=Mth.sin(time*.7f+j)*.04f;
                    paint.drawGlow(ui,x+w*(.23f+j*.19f),y+h*(.37f+v-.08f*j),w*.17f,h*.1f,3,ink(tone,.53f*alpha),h*.2f);
                }
            }
            paint.drawGradient(ui,x,y,w,h,10,0,0,ink(0xFF030616,.78f*alpha),ink(0xFF030616,.38f*alpha));
            text(MEDIUM,PsMenuWallpaper.NAMES[i],x+10,y+h-14,10.5f,ink(WHITE,alpha));
            if(wallpaper.getActiveMode()==i)paint.drawRect(ui,x+w-15,y+9,6,6,3,ink(WHITE,alpha));
            focus(x,y,w,h,10,sel,mediaHoverAnim[i],alpha);
            if(activeTab==1)hit(x,y,w,h,()->{
                if(selectedMedia!=index){selectedMedia=index;heroFadeAnim=0;PsMenuSounds.playNav();}
                else PsMenuSounds.playSelect();
                if(index!=2)closeColorPicker();
                if(index!=PsMenuWallpaper.MODE_CUSTOM)workshopPickerOpen=false;
                wallpaper.setMode(index);
            });
            x+=w+11;
        }
        String subtitle = selectedMedia == PsMenuWallpaper.MODE_CUSTOM
                ? wallpaper.getCustomSubtitle()
                : PsMenuWallpaper.SUBTITLES[selectedMedia];
        hero(PsMenuWallpaper.NAMES[selectedMedia], subtitle, "О Б О И", smooth(heroFadeAnim)*alpha);
        action(singleplayer?"К мирам":"К серверам",164,k,alpha,1,()->switchTab(0));
        if(selectedMedia==2){
            float cx=heroX()+164+10,cy=actionY(),cw=104,ch=36;
            colorBtnHover=Mth.lerp(k,colorBtnHover,activeTab==1&&(colorPickerOpen||hover(cx,cy,cw,ch))?1:0);
            glass(cx,cy,cw,ch,18,alpha);
            paint.drawRect(ui,cx,cy,cw,ch,18,ink(WHITE,alpha*colorBtnHover*.92f));
            int glow=wallpaper.getGlowColor();
            paint.drawRect(ui,cx+13,cy+11,14,14,7,ink(glow,alpha));
            paint.drawOutline(ui,cx+13,cy+11,14,14,7,.9f,ink(ColorUtil.lerp(WHITE,0xFF101421,colorBtnHover),.65f*alpha));
            text(MEDIUM,"Цвет",cx+35,cy+18,14,ink(ColorUtil.lerp(WHITE,0xFF101421,colorBtnHover),alpha));
            if(activeTab==1)hit(cx,cy,cw,ch,()->{
                colorPickerOpen=!colorPickerOpen;
                draggingSv=false;
                draggingHue=false;
                PsMenuSounds.playSelect();
            });
        } else if (selectedMedia == PsMenuWallpaper.MODE_CUSTOM) {
            float fx = heroX() + 164 + 10, fy = actionY(), fw = 104, fh = 36;
            fileBtnHover = Mth.lerp(k, fileBtnHover, activeTab == 1 && hover(fx, fy, fw, fh) ? 1 : 0);
            glass(fx, fy, fw, fh, 18, alpha);
            paint.drawRect(ui, fx, fy, fw, fh, 18, ink(WHITE, alpha * fileBtnHover * 0.92f));
            centered(MEDIUM, "Файл", fx + fw * 0.5f, fy + fh * 0.5f, 14,
                    ink(ColorUtil.lerp(WHITE, 0xFF101421, fileBtnHover), alpha));
            if (activeTab == 1) hit(fx, fy, fw, fh, () -> {
                workshopPickerOpen = false;
                PsMenuSounds.playSelect();
                PsCustomWallpaper.openFilePickerAsync((path, title) -> wallpaper.setCustomWallpaper(path, title));
            });

            float wx = fx + fw + 9, wy = fy, ww = 166, wh = 36;
            weBtnHover = Mth.lerp(k, weBtnHover, activeTab == 1 && (workshopPickerOpen || hover(wx, wy, ww, wh)) ? 1 : 0);
            glass(wx, wy, ww, wh, 18, alpha);
            paint.drawRect(ui, wx, wy, ww, wh, 18, ink(WHITE, alpha * weBtnHover * 0.92f));
            centered(MEDIUM, "Wallpaper Engine", wx + ww * 0.5f, wy + wh * 0.5f, 13.5f,
                    ink(ColorUtil.lerp(WHITE, 0xFF101421, weBtnHover), alpha));
            if (activeTab == 1) hit(wx, wy, ww, wh, () -> {
                workshopPickerOpen = !workshopPickerOpen;
                if (workshopPickerOpen) {
                    PsCustomWallpaper.scanWorkshopAsync();
                    workshopScroll = 0;
                    workshopTargetScroll = 0;
                }
                PsMenuSounds.playSelect();
            });
        }
    }

    private void workshopPicker(float k, float alpha) {
        List<PsCustomWallpaper.WorkshopEntry> entries = PsCustomWallpaper.workshopEntries();
        workshopW = 290;
        float rowH = 30;
        int visibleRows = Math.max(2, Math.min(entries.size(), 6));
        float listH = visibleRows * rowH;
        workshopH = 34 + listH + 10;
        workshopX = Math.min(heroX() + 164 + 10 + 104 + 9, viewWidth - gutter() - workshopW);
        workshopY = Math.max(58, actionY() - workshopH - 10 + (1 - workshopPickerAnim) * 8);

        float totalListH = entries.size() * rowH;
        workshopMaxScroll = Math.max(0, totalListH - listH);
        workshopTargetScroll = Mth.clamp(workshopTargetScroll, 0, workshopMaxScroll);
        workshopScroll = Mth.lerp(k, workshopScroll, workshopTargetScroll);

        DrawBatcher.flushPending();
        glass(workshopX, workshopY, workshopW, workshopH, 14, alpha);
        paint.drawRect(ui, workshopX, workshopY, workshopW, workshopH, 14, ink(0xFF121623, Math.min(0.92f, alpha * 0.86f)));
        paint.drawOutline(ui, workshopX, workshopY, workshopW, workshopH, 14, 0.7f, ink(WHITE, 0.22f * alpha));

        text(MEDIUM, "Wallpaper Engine (" + entries.size() + ")", workshopX + 12, workshopY + 17, 11.5f, ink(WHITE, alpha));
        float rx = workshopX + workshopW - 64, ry = workshopY + 8, rw = 52, rh = 18;
        weRefreshHover = Mth.lerp(k, weRefreshHover, workshopPickerOpen && hover(rx, ry, rw, rh) ? 1 : 0);
        paint.drawRect(ui, rx, ry, rw, rh, 9, ink(WHITE, (0.10f + 0.82f * weRefreshHover) * alpha));
        centered(BOOK, "Обновить", rx + rw * 0.5f, ry + rh * 0.5f, 9.2f,
                ink(ColorUtil.lerp(WHITE, 0xFF101421, weRefreshHover), 0.92f * alpha));
        if (workshopPickerOpen) {
            hit(rx, ry, rw, rh, () -> {
                PsCustomWallpaper.rescanWorkshopAsync();
                PsMenuSounds.playSelect();
            });
        }

        float listTop = workshopY + 34;
        if (entries.isEmpty()) {
            centered(BOOK, "Обои Steam Workshop не найдены", workshopX + workshopW * 0.5f, listTop + listH * 0.5f, 11,
                    ink(SILVER, 0.85f * alpha));
            return;
        }

        var activePath = PsCustomWallpaper.activePath();
        int first = Math.max(0, (int) Math.floor(workshopScroll / rowH));
        int last = Math.min(entries.size() - 1, (int) Math.ceil((workshopScroll + listH) / rowH));
        for (int i = first; i <= last; i++) {
            PsCustomWallpaper.WorkshopEntry entry = entries.get(i);
            float rowY = listTop + i * rowH - workshopScroll;
            if (rowY < listTop - 1 || rowY + rowH > listTop + listH + 1) continue;
            boolean active = activePath != null && activePath.equals(entry.mediaPath());
            boolean hov = workshopPickerOpen && hover(workshopX + 6, rowY, workshopW - 12, rowH - 2);
            if (active) {
                paint.drawRect(ui, workshopX + 6, rowY, workshopW - 12, rowH - 2, 8, ink(WHITE, 0.16f * alpha));
            } else if (hov) {
                paint.drawRect(ui, workshopX + 6, rowY, workshopW - 12, rowH - 2, 8, ink(WHITE, 0.88f * alpha));
            }

            String fnLower = entry.mediaPath().getFileName().toString().toLowerCase(java.util.Locale.ROOT);
            String badge = PsVideoWallpaper.isVideoFile(fnLower)
                    ? "MP4" : (fnLower.endsWith(".pkg") ? "HD" : (entry.animated() ? "GIF" : "Сцена"));
            float badgeW = BOOK.a(badge, 9) + 12;
            float badgeX = workshopX + workshopW - 12 - badgeW;
            int badgeBg = hov && !active ? ink(0xFF101421, 0.14f * alpha) : ink(WHITE, 0.12f * alpha);
            int badgeCol = hov && !active ? ink(0xFF101421, 0.85f * alpha) : ink(SILVER, 0.9f * alpha);
            paint.drawRect(ui, badgeX, rowY + 6, badgeW, 16, 8, badgeBg);
            centered(BOOK, badge, badgeX + badgeW * 0.5f, rowY + 14, 9, badgeCol);

            float nameMax = badgeX - (workshopX + 16) - 8;
            int nameCol = hov && !active ? ink(0xFF101421, alpha) : ink(WHITE, alpha);
            if (active) {
                paint.drawRect(ui, workshopX + 12, rowY + 11.5f, 5, 5, 2.5f, ink(WHITE, alpha));
            }
            text(active ? MEDIUM : BOOK, fit(active ? MEDIUM : BOOK, entry.title(), 11.5f, nameMax),
                    workshopX + (active ? 22 : 14), rowY + 14, 11.5f, nameCol);

            if (workshopPickerOpen) {
                hit(workshopX + 6, rowY, workshopW - 12, rowH - 2, () -> {
                    wallpaper.setCustomWallpaper(entry.mediaPath(), entry.title() + " · Wallpaper Engine");
                    PsMenuSounds.playConfirm();
                });
            }
        }
    }

    private void glowColorPicker(float k, float alpha) {
        pickerW = 212;
        pickerHBox = 184;
        pickerX = Math.min(heroX() + 286 + (1 - colorPickerAnim) * 8, viewWidth - gutter() - pickerW);
        pickerY = actionY() + 36 - pickerHBox;

        DrawBatcher.flushPending();
        glass(pickerX, pickerY, pickerW, pickerHBox, 14, alpha);
        paint.drawRect(ui, pickerX, pickerY, pickerW, pickerHBox, 14, ink(0xFF121623, Math.min(0.90f, alpha * 0.84f)));
        paint.drawOutline(ui, pickerX, pickerY, pickerW, pickerHBox, 14, 0.7f, ink(WHITE, 0.22f * alpha));

        text(MEDIUM, "Цвет сияния", pickerX + 12, pickerY + 16, 11.5f, ink(WHITE, alpha));

        float rx = pickerX + pickerW - 56, ry = pickerY + 8, rw = 44, rh = 17;
        colorResetHover = Mth.lerp(k, colorResetHover, colorPickerOpen && hover(rx, ry, rw, rh) ? 1 : 0);
        paint.drawRect(ui, rx, ry, rw, rh, 8.5f, ink(WHITE, (0.10f + 0.82f * colorResetHover) * alpha));
        centered(BOOK, "Сброс", rx + rw * 0.5f, ry + rh * 0.5f, 9.5f,
                ink(ColorUtil.lerp(WHITE, 0xFF101421, colorResetHover), 0.9f * alpha));
        if (colorPickerOpen) {
            hit(rx, ry, rw, rh, () -> {
                syncPickerFromColor(PsMenuWallpaper.DEFAULT_GLOW_COLOR);
                wallpaper.setGlowColor(PsMenuWallpaper.DEFAULT_GLOW_COLOR, true);
                PsMenuSounds.playSelect();
            });
        }

        svX = pickerX + 12;
        svY = pickerY + 31;
        svW = pickerW - 24;
        svH = 92;
        int pureHue = java.awt.Color.HSBtoRGB(pickerH, 1.0f, 1.0f) | 0xFF000000;
        paint.drawGradient(ui, svX, svY, svW, svH, 7,
                ink(WHITE, alpha), ink(pureHue, alpha), ink(WHITE, alpha), ink(pureHue, alpha));
        paint.drawGradient(ui, svX, svY, svW, svH, 7,
                0, 0, ink(0xFF000000, alpha), ink(0xFF000000, alpha));
        paint.drawOutline(ui, svX, svY, svW, svH, 7, 0.65f, ink(WHITE, 0.20f * alpha));

        int curColor = wallpaper.getGlowColor();
        float curX = svX + pickerS * svW;
        float curY = svY + (1.0f - pickerV) * svH;
        paint.drawRect(ui, curX - 5.5f, curY - 5.5f, 11, 11, 5.5f, ink(0xFF000000, 0.55f * alpha));
        paint.drawRect(ui, curX - 4.5f, curY - 4.5f, 9, 9, 4.5f, ink(WHITE, alpha));
        paint.drawRect(ui, curX - 3.0f, curY - 3.0f, 6, 6, 3.0f, ink(curColor, alpha));

        hueX = pickerX + 12;
        hueY = svY + svH + 10;
        hueW = pickerW - 24;
        hueH = 11;
        float segW = hueW / 6.0f;
        for (int i = 0; i < 6; i++) {
            float sx = hueX + i * segW;
            float sw = i == 5 ? hueX + hueW - sx : segW + 0.35f;
            int leftC = ink(HUE_STOPS[i], alpha);
            int rightC = ink(HUE_STOPS[i + 1], alpha);
            paint.drawGradient(ui, sx, hueY, sw, hueH, 0, leftC, rightC, leftC, rightC);
        }
        paint.drawOutline(ui, hueX, hueY, hueW, hueH, 2.5f, 0.7f, ink(WHITE, 0.25f * alpha));

        float hx = hueX + pickerH * hueW;
        float hy = hueY + hueH * 0.5f;
        paint.drawRect(ui, hx - 4.5f, hy - 7.0f, 9, 14, 4.5f, ink(0xFF000000, 0.45f * alpha));
        paint.drawRect(ui, hx - 3.5f, hy - 6.0f, 7, 12, 3.5f, ink(WHITE, alpha));
        paint.drawRect(ui, hx - 2.0f, hy - 4.5f, 4, 9, 2.0f, ink(pureHue, alpha));

        float presetY = hueY + hueH + 13;
        float presetSize = 14;
        for (int i = 0; i < GLOW_PRESETS.length; i++) {
            int preset = GLOW_PRESETS[i];
            float px = pickerX + 12 + i * (presetSize + 6.5f);
            boolean active = (curColor & 0xFFFFFF) == (preset & 0xFFFFFF);
            boolean hov = colorPickerOpen && hover(px - 1, presetY - 1, presetSize + 2, presetSize + 2);
            paint.drawRect(ui, px, presetY, presetSize, presetSize, presetSize * 0.5f, ink(preset, alpha));
            if (active || hov) {
                paint.drawOutline(ui, px - 1.5f, presetY - 1.5f, presetSize + 3, presetSize + 3,
                        (presetSize + 3) * 0.5f, 1.0f, ink(WHITE, (active ? 0.95f : 0.55f) * alpha));
            }
            if (colorPickerOpen) {
                hit(px - 1, presetY - 1, presetSize + 2, presetSize + 2, () -> {
                    syncPickerFromColor(preset);
                    wallpaper.setGlowColor(preset, true);
                    PsMenuSounds.playSelect();
                });
            }
        }

        String hex = String.format("#%06X", curColor & 0xFFFFFF);
        float hexW = BOOK.a(hex, 10.5f);
        text(BOOK, hex, pickerX + pickerW - 12 - hexW, presetY + presetSize * 0.5f, 10.5f, ink(0xFFD5DAE6, 0.85f * alpha));
    }

    private void syncPickerFromColor(int argb) {
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        float[] hsb = java.awt.Color.RGBtoHSB(r, g, b, null);
        pickerH = hsb[0];
        pickerS = hsb[1];
        pickerV = hsb[2];
    }

    private void updateSvFromMouse(float mx, float my) {
        pickerS = Mth.clamp((mx - svX) / Math.max(1.0f, svW), 0.0f, 1.0f);
        pickerV = 1.0f - Mth.clamp((my - svY) / Math.max(1.0f, svH), 0.0f, 1.0f);
        applyPickerColor(false);
    }

    private void updateHueFromMouse(float mx) {
        pickerH = Mth.clamp((mx - hueX) / Math.max(1.0f, hueW), 0.0f, 1.0f);
        applyPickerColor(false);
    }

    private void applyPickerColor(boolean persist) {
        int rgb = java.awt.Color.HSBtoRGB(pickerH, pickerS, pickerV) | 0xFF000000;
        wallpaper.setGlowColor(rgb, persist);
    }

    private void closeColorPicker() {
        colorPickerOpen = false;
        draggingSv = false;
        draggingHue = false;
    }

    private void more(float k,float alpha){
        var tiles = tiles();
        if (selectedTile >= tiles.size()) return;
        String key = serverKey(tiles.get(selectedTile));
        int count = key.isEmpty() ? 3 : MORE_ITEMS.length;
        int configured = wallpaper.override(key);
        int marked = configured < 0 ? 7 : configured+3;
        float height = 10 + count*31;
        float x=heroX()+222+(1-moreMenuAnim)*7,y=actionY()+36-height;
        DrawBatcher.flushPending();
        if(moreMenuOpen){
            hits.clear();
            hit(0,0,viewWidth,viewHeight,()->{moreMenuOpen=false;PsMenuSounds.playBack();});
        }
        paint.drawRect(ui,x,y,190,height,12,ink(0xFF171B26,Math.min(1,alpha*1.6f)));
        paint.drawOutline(ui,x,y,190,height,12,.65f,ink(WHITE,.18f*alpha));
        DrawBatcher.flushPending();
        for(int i=0;i<count;i++){
            int item=i;
            float top=y+5+i*31;
            moreItemHover[i]=Mth.lerp(k,moreItemHover[i],hover(x+5,top,180,31)?1:0);
            paint.drawRect(ui,x+5,top,180,31,8,ink(WHITE,moreItemHover[i]*.94f*alpha));
            if (i==marked) paint.drawRect(ui,x+169,top+13,5,5,2.5f,ink(ColorUtil.lerp(WHITE,0xFF101421,moreItemHover[i]),alpha));
            String itemName = singleplayer && i==0 ? "Создать мир" :
                    singleplayer && i==1 ? "Управление мирами" : MORE_ITEMS[i];
            text(BOOK,itemName,x+16,top+15.5f,13,ink(ColorUtil.lerp(WHITE,0xFF101421,moreItemHover[i]),alpha));
            if(moreMenuOpen)hit(x+5,top,180,31,()->{
                moreMenuOpen=false;
                if(item!=2)PsMenuSounds.playConfirm();
                switch(item){
                    case 0 -> { if(singleplayer) PsWorldStrip.create(minecraft,this); else serverStrip.refreshPings(minecraft); }
                    case 1 -> minecraft.gui.setScreen(singleplayer ? new net.minecraft.client.gui.screens.worldselection.SelectWorldScreen(this) : new JoinMultiplayerScreen(this));
                    case 2 -> onClose();
                    case 3, 4, 5, 6 -> wallpaper.setServer(key,item-3);
                    case 7 -> wallpaper.setServer(key,-1);
                }
            });
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click,boolean doubleClick){
        if(egg.client.util.InputAccess.legacyMouseButton(click.button())!=0)return super.mouseClicked(click,doubleClick);
        float x=(float)click.x()/scale(),y=(float)click.y()/scale();
        if(activeTab==1 && selectedMedia==2 && colorPickerOpen){
            if(inRect(x,y,svX-3,svY-3,svW+6,svH+6)){
                draggingSv=true;
                updateSvFromMouse(x,y);
                return true;
            }
            if(inRect(x,y,hueX-3,hueY-5,hueW+6,hueH+10)){
                draggingHue=true;
                updateHueFromMouse(x);
                return true;
            }
        }
        for(int i=hits.size()-1;i>=0;i--){
            Hit h=hits.get(i);
            if(inRect(x,y,h.x,h.y,h.w,h.h)){
                h.action.run();
                return true;
            }
        }
        if(activeTab==1 && selectedMedia==2 && colorPickerOpen){
            if(inRect(x,y,pickerX,pickerY,pickerW,pickerHBox)) return true;
            closeColorPicker();
            PsMenuSounds.playBack();
            return true;
        }
        if(activeTab==1 && selectedMedia==PsMenuWallpaper.MODE_CUSTOM && workshopPickerOpen){
            if(inRect(x,y,workshopX,workshopY,workshopW,workshopH)) return true;
            workshopPickerOpen=false;
            PsMenuSounds.playBack();
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double dx, double dy) {
        if (egg.client.util.InputAccess.legacyMouseButton(click.button()) == 0) {
            if (draggingSv) {
                updateSvFromMouse((float) click.x() / scale(), (float) click.y() / scale());
                return true;
            }
            if (draggingHue) {
                updateHueFromMouse((float) click.x() / scale());
                return true;
            }
        }
        return super.mouseDragged(click, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        if (egg.client.util.InputAccess.legacyMouseButton(click.button()) == 0 && (draggingSv || draggingHue)) {
            draggingSv = false;
            draggingHue = false;
            applyPickerColor(true);
            return true;
        }
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (activeTab == 0 && !moreMenuOpen) {
            List<PsServerStrip.Tile> tiles = tiles();
            if (!tiles.isEmpty()) {
                int next = Mth.clamp(selectedTile + (vertical < 0 ? 1 : -1), 0, tiles.size() - 1);
                if (next != selectedTile) {
                    selectedTile = next;
                    heroFadeAnim = 0.0f;
                    PsMenuSounds.playNav();
                }
            }
            return true;
        }
        if (activeTab == 1) {
            if (selectedMedia == PsMenuWallpaper.MODE_CUSTOM && workshopPickerOpen) {
                float mx = (float) mouseX / scale(), my = (float) mouseY / scale();
                if (inRect(mx, my, workshopX, workshopY, workshopW, workshopH)) {
                    workshopTargetScroll = Mth.clamp(workshopTargetScroll - (float) vertical * 30f, 0f, workshopMaxScroll);
                    return true;
                }
            }
            int next = Mth.clamp(selectedMedia + (vertical < 0 ? 1 : -1), 0, mediaSelectAnim.length-1);
            if (next != selectedMedia) {
                selectedMedia = next;
                heroFadeAnim = 0.0f;
                if (next != 2) closeColorPicker();
                if (next != PsMenuWallpaper.MODE_CUSTOM) workshopPickerOpen = false;
                PsMenuSounds.playNav();
                wallpaper.setMode(next);
            }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (moreMenuOpen && (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE)) {
            moreMenuOpen = false;
            return true;
        }
        if (key == InputConstants.KEY_TAB) {
            switchTab(activeTab == 0 ? 1 : 0);
            return true;
        }
        if (key == InputConstants.KEY_LEFT || key == InputConstants.KEY_A) {
            navigate(-1);
            return true;
        }
        if (key == InputConstants.KEY_RIGHT || key == InputConstants.KEY_D) {
            navigate(1);
            return true;
        }
        if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER || key == InputConstants.KEY_SPACE) {
            if (activeTab == 0 && !tiles().isEmpty()) {
                PsMenuSounds.playConfirm();
                launch(tiles().get(selectedTile));
                return true;
            } else if (activeTab == 1) {
                switchTab(0);
                return true;
            }
        }
        return super.keyPressed(event);
    }

    private void switchTab(int target) {
        if (activeTab == target) return;
        moreMenuAnim = 0;
        activeTab = target;
        moreMenuOpen = false;
        closeColorPicker();
        workshopPickerOpen = false;
        heroFadeAnim = 0.0f;
        PsMenuSounds.playTab();
    }

    private void navigate(int dir) {
        moreMenuOpen = false;
        if (activeTab == 0) {
            int size = tiles().size();
            if (size <= 0) return;
            int next = Mth.clamp(selectedTile + dir, 0, size - 1);
            if (next != selectedTile) {
                selectedTile = next;
                heroFadeAnim = 0.0f;
                PsMenuSounds.playNav();
            }
        } else {
            int next = Mth.clamp(selectedMedia + dir, 0, mediaSelectAnim.length-1);
            if (next != selectedMedia) {
                selectedMedia = next;
                heroFadeAnim = 0.0f;
                if (next != 2) closeColorPicker();
                PsMenuSounds.playNav();
                wallpaper.setMode(next);
            }
        }
    }

    private static boolean inRect(float mx, float my, float x, float y, float w, float h) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private static float smooth(float t) {
        float c = Mth.clamp(t, 0.0f, 1.0f);
        return c * c * (3.0f - 2.0f * c);
    }
}
