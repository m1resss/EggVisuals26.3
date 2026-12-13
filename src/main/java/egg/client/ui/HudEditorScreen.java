package egg.client.ui;

import egg.client.config.ConfigManager;
import egg.client.render.hud.HudPresets;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import com.mojang.blaze3d.platform.InputConstants;
import egg.client.module.Module;
import egg.client.module.ModuleManager;
import egg.client.module.render.*;
import egg.client.module.setting.*;
import egg.client.render.GuiOverlays;
import egg.client.render.hud.HudContextMenu;
import egg.client.render.hud.TargetLayout;
import egg.client.render.hud.WidgetLayout;
import egg.client.render.msdf.Draw2DProcessor;
import egg.client.render.msdf.Fonts;
import egg.client.render.msdf.pipeline.DrawBatcher;
import egg.client.ui.theme.Theme;
import egg.client.util.ColorUtil;
import egg.client.util.InputAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.joml.Matrix3x2f;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class HudEditorScreen extends Screen {
    private static final String OPEN="Редактировать обстановку";
    private static final int PANEL=0xF510121B, TEXT=0xFFF3F5FD, MUTED=0xFFABB2C6;
    private static final Draw2DProcessor DRAW=Draw2DProcessor.INSTANCE;
    private static final Matrix3x2f MAT=new Matrix3x2f();
    private static final String[] NAMES={"Цель","Ватермарка","Бинды","Эффекты","Кулдауны","Броня","События"};
    private final Screen chat;
    private final TargetHUD target=TargetHUD.getInstance();
    private TargetLayout layout=target.layout;
    private final Module[] widgets;
    private final List<Runnable> undo=new ArrayList<>();
    private final List<Zone> zones=new ArrayList<>();
    private int tab, selected, part, scroll, limit;
    private float mx,my,ox,oy,zoom,cx,cy,dx,dy;
    private boolean committed,picker;
    private String previousStyle="Классик";
    private Drag drag;
    private interface Drag {void move(float x,float y);}
    private record Zone(float x,float y,float w,float h,Runnable action){}
    private static boolean inside(double x,double y,float l,float t,float w,float h){
        return x>=l && x<l+w && y>=t && y<t+h;
    }
    private static void box(float x,float y,float w,float h,float r,int color){
        DRAW.drawRect(MAT,x,y,w,h,r,color);
    }
    private static void label(String s,float x,float y,float size,int color){
        Fonts.b.a(MAT,s,x,Fonts.b.a(size,y),size,color);
    }
    private static void center(String s,float x,float y,float size,int color){
        label(s,x-Fonts.b.a(s,size)/2,y,size,color);
    }
    private static int accent(){return ColorUtil.lerp(Theme.getAccent(),0xFFA8BAFF,.65f);}
    private static float chatWidth(){return Math.round(Fonts.b.a(OPEN,9f))+32;}
    private static float buttonX(){return Minecraft.getInstance().getWindow().getGuiScaledWidth()-chatWidth()-7;}
    public static boolean overChatButton(double x,double y){
        return inside(x,y,buttonX(),buttonY(),chatWidth(),19);
    }
    private static float buttonY(){return Minecraft.getInstance().getWindow().getGuiScaledHeight()-44;}
    public static void chatButton(float x,float y){
        float l=buttonX(),t=buttonY();
        boolean hover=inside(x,y,l,t,chatWidth(),19);
        box(l,t,chatWidth(),19,7,hover?0xFA252937:PANEL);
        DRAW.drawOutline(MAT,l,t,chatWidth(),19,7,.65f,hover?accent():0x31FFFFFF);
        for(int i=0;i<4;i++) box(l+8+4*(i%2),t+6+4*(i/2),3,3,.8f,i==1?TEXT:accent());
        label(OPEN,l+21,t+9.5f,9f,TEXT);
    }
    public static boolean open(Screen chat,MouseButtonEvent event){
        if(InputAccess.legacyMouseButton(event.button())!=0 || !overChatButton(event.x(),event.y()))return false;
        HudContextMenu.closeAll();
        Minecraft.getInstance().gui.setScreen(new HudEditorScreen(chat));
        return true;
    }
    private HudEditorScreen(Screen previous){
        super(Component.literal(OPEN));
        chat=previous;
        var m=ModuleManager.getInstance();
        widgets=new Module[]{target,m.getModule(Interface.class),m.getModule(Keybinds.class),
                m.getModule(PotionHUD.class),m.getModule(Cooldowns.class),m.getModule(ArmorHUD.class),m.getModule(EventTracker.class)};
        for(Module widget:widgets){
            boolean enabled=widget.isEnabled();
            undo.add(()->widget.setEnabled(enabled));
            for(Setting s:widget.getSettings()){
                if(s instanceof BooleanSetting b){boolean v=b.get();undo.add(()->b.set(v));}
                if(s instanceof SliderSetting a){double v=a.get();undo.add(()->a.set(v));}
                if(s instanceof ModeSetting a){String v=a.get();undo.add(()->a.set(v));}
                if(s instanceof ColorSetting c){int v=c.get();undo.add(()->c.set(v));}
            }
        }
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void extractBackground(GuiGraphicsExtractor g,int x,int y,float dt){}
    @Override public void onClose(){minecraft.gui.setScreen(chat);}
    @Override public void removed(){
        if(!committed) undo.forEach(Runnable::run);
        ConfigManager.save();
        super.removed();
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int x,int y,float dt){
        GuiOverlays.beforeGui(g,()->{
            if(minecraft.gui.screen()!=this || minecraft.player==null)return;
            mx=x; my=y;
            zones.clear();
            egg.client.render.msdf.ScissorUtil.reset();
            if(Interface.isHudBlurEnabled()) DRAW.captureBlur(Interface.getHudBlurStrength());
            box(0,0,width,height,0,tab>=2?0xDB06070D:0x79050810);
            if(tab==3) library();
            else if(tab==2) details(g);
            else{
                for(int i=0;i<widgets.length;i++) if(i!=selected && widgets[i].isEnabled()) widget(g,i);
                if(widgets[selected].isEnabled()) widget(g,selected);
                DrawBatcher.flushPending();
                if(tab==1) settings();
                else if(height>300) center("Перетаскивай виджеты  /  Колесо меняет размер",width*.5f,height-45,9,TEXT);
            }
            toolbar();
        });
    }
    private int contentTop(){return width<544?62:37;}
    private void panel(float x,float y,float w,float h){
        box(x,y,w,h,9,PANEL);
        DRAW.drawOutline(MAT,x,y,w,h,9,.65f,0x24FFFFFF);
    }
    private void toggle(float x,float cy,boolean on,Runnable action){
        boolean hot=inside(mx,my,x-4,cy-8,27,16);
        box(x,cy-5,19,10,5,on?accent():hot?0xFF565C70:0xFF353948);
        box(x+(on?10.5f:1.5f),cy-3.5f,7,7,3.5f,on?0xFF161A28:TEXT);
        zone(x-4,cy-8,27,16,action);
    }
    private void toolbar(){
        boolean compact=width<544;
        float mid=width*.5f;
        float left=compact?mid-128:mid-266;
        float actions=compact?mid+14:mid+152;
        float nav=compact?mid-135:mid-132, y=compact?33:7;
        zone(left,6,128,25,()->{});
        zone(nav,y,274,24,()->{});
        zone(actions,6,114,25,()->{});
        panel(left,6,128,25);
        Module current=widgets[selected];
        if(inside(mx,my,left+3,9,92,19))box(left+3,9,92,19,6,0x16FFFFFF);
        label(NAMES[selected],left+10,18.5f,10,TEXT);
        for(int i=-3;i<=3;i++)
            box(left+84+i,17+(picker?3-Math.abs(i):Math.abs(i)),1.6f,1.6f,.8f,accent());
        zone(left,6,96,25,()->picker=!picker);
        toggle(left+101,18.5f,current.isEnabled(),()->current.setEnabled(!current.isEnabled()));
        panel(nav,y,274,24);
        for(int i=0;i<4;i++){
            int next=i;
            float l=nav+3+i*68;
            boolean hot=inside(mx,my,l,y+2,66,20);
            if(tab==i||hot)box(l,y+3,66,18,6,tab==i?ColorUtil.withAlphaFloat(accent(),.16f):0x12FFFFFF);
            if(tab==i)box(l+23,y+19,20,1.4f,.7f,accent());
            center(i==0?"Позиция":i==1?"Настройки":i==2?"Детали":"Пресеты",l+33,y+11.5f,9,tab==i||hot?TEXT:MUTED);
            zone(l,y+2,66,20,()->switchTab(next));
        }
        panel(actions,6,114,25);
        button(actions+3,9,51,19,"Отмена",false,this::onClose);
        boolean done=inside(mx,my,actions+56,9,55,19);
        box(actions+56,9,55,19,6,done?TEXT:accent());
        center("Готово",actions+83.5f,18.5f,9.5f,0xFF0D111A);
        zone(actions+56,9,55,19,this::finish);
        if(picker){
            zone(0,32,width,height-32,()->picker=false);
            panel(left,34,128,148);
            for(int i=0;i<widgets.length;i++){
                int index=i;
                float t=38+i*20;
                if(selected==i||inside(mx,my,left+4,t,120,19)) box(left+4,t,120,19,5,0x1EFFFFFF);
                label(NAMES[i],left+10,t+9.5f,9.5f,i==selected?accent():TEXT);
                box(left+111,t+7,5,5,2.5f,widgets[i].isEnabled()?0xFF76DAAF:0xFF4A5060);
                zone(left+4,t,120,19,()->select(index));
            }
        }
    }
    private void switchTab(int next){
        clearInput();page=0;
        tab=next;scroll=0;drag=null;picker=false;
    }
    private void select(int next){
        clearInput();page=0;
        selected=next;scroll=0;part=0;picker=false;drag=null;
        layout=next==0?target.layout:((WidgetLayout.Editable)widgets[next]).parts();
    }
    private void activate(){
        if(selected==0){
            if(find(0,"Стиль") instanceof ModeSetting m && !m.is("Свой"))previousStyle=m.get();
            target.editLayout();
        }else ((WidgetLayout)layout).custom.set(true);
    }
    private void change(Runnable action){activate();action.run();}
    private void zone(float x,float y,float w,float h,Runnable action){zones.add(new Zone(x,y,w,h,action));}
    private void button(float x,float y,float w,float h,String title,boolean active,Runnable action){
        boolean hot=inside(mx,my,x,y,w,h);
        box(x,y,w,h,6,active?ColorUtil.withAlphaFloat(accent(),hot?.36f:.22f):hot?0x20FFFFFF:0x00000000);
        float font=Math.min(9,9*(w-6)/Math.max(1,Fonts.b.a(title,9)));
        center(title,x+w/2,y+h/2,font,hot||active?TEXT:MUTED);
        zone(x,y,w,h,action);
    }
    private Setting find(int index,String name){
        for(Setting s:widgets[index].getSettings())if(s.getName().equals(name))return s;
        return null;
    }
    private void widget(GuiGraphicsExtractor g,int i){
        var dt=minecraft.getDeltaTracker();
        switch(widgets[i]){
            case TargetHUD w -> {w.render(g,dt);bounds(i,w.getLastX(),w.getLastY(),w.getLastW(),w.getLastH());}
            case Interface w -> {w.render(g,dt);bounds(i,w.getLastX(),w.getLastY(),w.getLastW(),w.getLastH());}
            case Keybinds w -> {w.render(g,dt);bounds(i,w.getLastX(),w.getLastY(),w.getLastW(),w.getLastH());}
            case PotionHUD w -> {w.render(g,dt);bounds(i,w.getLastX(),w.getLastY(),w.getLastW(),w.getLastH());}
            case Cooldowns w -> {w.render(g,dt);bounds(i,w.getLastX(),w.getLastY(),w.getLastW(),w.getLastH());}
            case ArmorHUD w -> {w.render(g,dt);bounds(i,w.getLastX(),w.getLastY(),w.getLastW(),w.getLastH());}
            case EventTracker w -> {w.render(g,dt);bounds(i,w.getLastX(),w.getLastY(),w.getLastW(),w.getLastH());}
            default -> {}
        }
    }
    private void bounds(int i,float x,float y,float w,float h){
        if(w<2||h<2)return;
        boolean hover=inside(mx,my,x,y,w,h);
        if(hover||i==selected)
            DRAW.drawOutline(MAT,x-2,y-2,w+4,h+4,6,1,ColorUtil.withAlphaFloat(accent(),hover?.95f:.6f));
        zone(x,y,w,h,()->{
            select(i);
            String prefix=i==1 && find(1,"Вид ватермарки") instanceof ModeSetting m && m.is("Компактная")?"Капсула ":"";
            if(find(i,prefix+"X") instanceof SliderSetting a && find(i,prefix+"Y") instanceof SliderSetting b){
                dx=ox-x;dy=oy-y;
                drag=(u,v)->{
                    if(i==0)target.getMode().set("Экран");
                    a.set((u-dx)/Math.max(1,width-w));
                    b.set((v-dy)/Math.max(1,height-h));
                };
            }
        });
    }
    private final HudPresets bank=new HudPresets(net.fabricmc.loader.api.FabricLoader.getInstance()
            .getGameDir().resolve("egg/hud-presets.json"));
    private String draft="",renaming="",confirm="",notice="";
    private boolean typing;
    private int page;
    private void clearInput(){
        typing=false; draft=""; renaming=""; confirm=""; notice="";
    }
    private void finish(){
        if(tab==3 && typing && !draft.isBlank()){
            savePreset();
            if(typing)return;
        }
        try{
            bank.commit();
            committed=true;
            onClose();
        }catch(java.io.IOException ex){
            switchTab(3);
            notice="Ошибка записи hud-presets.json";
        }
    }
    private void savePreset(){
        Module widget=widgets[selected];
        String name=draft.strip();
        if(name.isEmpty()){notice="Введи название";typing=true;return;}
        if(name.equals(renaming)){clearInput();return;}
        if(bank.names(widget).contains(name)){
            notice="Такое имя уже есть";
            return;
        }
        if(renaming.isEmpty())bank.capture(widget,name);
        else bank.rename(widget,renaming,name);
        clearInput();
        page=(bank.names(widget).size()-1)/4;
        notice="Изменения запишутся по кнопке «Готово»";
    }
    private void library(){
        Module widget=widgets[selected];
        var names=bank.names(widget);
        float x=width/2f-146;
        float y=contentTop()+(height-contentTop()-25-151)/2f;
        panel(x,y,292,151);
        label("Пресеты   /   "+NAMES[selected],x+10,y+13,10,TEXT);
        if(bank.unreadable){
            label("Не удалось прочитать egg/hud-presets.json",x+10,y+54,9,0xFFFF8496);
            return;
        }
        int last=Math.max(0,(names.size()-1)/4);
        page=Math.clamp(page,0,last);
        if(last>0){
            button(x+217,y+5,16,15,"<",false,()->page=Math.max(0,page-1));
            center((page+1)+" / "+(last+1),x+251,y+13,8,MUTED);
            button(x+269,y+5,16,15,">",false,()->page=Math.min(last,page+1));
        }
        box(x+9,y+25,174,20,6,0x15FFFFFF);
        if(typing)DRAW.drawOutline(MAT,x+9,y+25,174,20,6,.8f,accent());
        String value=draft.isEmpty()&&!typing?"Название пресета":draft;
        float fs=value.isEmpty()?9:Math.min(9,1368f/Math.max(1,Fonts.b.a(value,9)));
        label(value,x+16,y+35,fs,draft.isEmpty()?MUTED:TEXT);
        if(typing && System.currentTimeMillis()%1000<530)box(x+17+(value.isEmpty()?0:Fonts.b.a(value,fs)),y+30,1,10,.5f,accent());
        zone(x+9,y+25,174,20,()->{typing=true;confirm="";notice="";});
        button(x+187,y+25,96,20,renaming.isEmpty()?"Сохранить":"Переименовать",true,this::savePreset);
        if(names.isEmpty())center("Сохрани текущий вид, чтобы вернуться к нему",width/2f,y+88,9,MUTED);
        for(int i=0;i<4 && page*4+i<names.size();i++){
            String name=names.get(page*4+i);
            float top=y+50+i*20;
            box(x+9,top,274,19,5,0x09FFFFFF);
            label(name,x+15,top+9.5f,Math.min(9,864/Math.max(1,Fonts.b.a(name,9))),TEXT);
            button(x+115,top+1,48,17,"Выбрать",true,()->{
                bank.apply(widget,name);
                switchTab(0);
            });
            button(x+164,top+1,29,17,"Имя",false,()->{
                clearInput();renaming=name;draft=name;typing=true;notice="Введи новое имя";
            });
            button(x+194,top+1,45,17,confirm.equals("="+name)?"Точно?":"Обновить",false,()->{
                if(confirm.equals("="+name)){bank.capture(widget,name);clearInput();notice="Пресет обновлён";}
                else{confirm="="+name;notice="Нажми ещё раз для перезаписи";typing=false;}
            });
            button(x+240,top+1,42,17,confirm.equals("-"+name)?"Точно?":"Удалить",false,()->{
                if(confirm.equals("-"+name)){bank.delete(widget,name);clearInput();notice="Пресет удалён";}
                else{confirm="-"+name;notice="Нажми ещё раз для удаления";typing=false;}
            });
        }
        label(notice.isEmpty()?"Готово сохраняет изменения   /   Esc отменяет ввод":notice,x+11,y+140,8,MUTED);
    }
    @Override public boolean charTyped(CharacterEvent e){
        if(!typing)return super.charTyped(e);
        String c=e.codepointAsString();
        if(draft.codePointCount(0,draft.length())<24 && c.codePoints().noneMatch(Character::isISOControl)){
            draft+=c;
            notice="";
        }
        return true;
    }
    @Override public boolean keyPressed(KeyEvent event){
        int key=event.key();
        if(key==InputConstants.KEY_ESCAPE && (typing||!confirm.isEmpty()||picker)){
            picker=false;clearInput();return true;
        }
        if(!typing)return super.keyPressed(event);
        if(key==InputConstants.KEY_DELETE)draft="";
        if(key==InputConstants.KEY_BACKSPACE && !draft.isEmpty())draft=draft.substring(0,draft.offsetByCodePoints(draft.length(),-1));
        if(key==InputConstants.KEY_RETURN||key==InputConstants.KEY_NUMPADENTER)savePreset();
        return true;
    }

    private void settings(){
        List<Setting> appearance=List.of(layout.useFill,layout.fill,layout.stroke,layout.strength,layout.line,layout.shadow,layout.blur);
        var options=new ArrayList<>(widgets[selected].getSettings().stream().filter(s->s.isVisible() &&
                (s instanceof SliderSetting || s instanceof ModeSetting || s instanceof BooleanSetting || s instanceof ColorSetting)).toList());
        options.addAll(Math.min(2,options.size()),appearance);
        int top=contentTop();
        int rows=Math.max(1,(height-top-57)/23);
        limit=Math.max(0,options.size()-rows);
        scroll=Math.min(scroll,limit);
        float h=rows*23+31;
        panel(7,top,194,h);
        zone(7,top,194,h,()->{});
        label(NAMES[selected],16,top+13,11,TEXT);
        if(limit>0){
            label((scroll+1)+" / "+(limit+1),127,top+13,8,MUTED);
            button(162,top+5,15,16,"-",false,()->scroll=Math.max(0,scroll-1));
            button(179,top+5,15,16,"+",false,()->scroll=Math.min(limit,scroll+1));
        }
        for(int j=0;j<rows && scroll+j<options.size();j++){
            Setting s=options.get(scroll+j);
            float y=top+26+j*23;
            boolean hot=inside(mx,my,12,y,184,22);
            box(12,y,184,21,5,hot?0x19FFFFFF:0x08FFFFFF);
            float available=143;
            if(s instanceof ModeSetting a){
                float fs=Math.min(8.5f,750/Math.max(1,Fonts.b.a(a.get(),8.5f)));
                float len=Fonts.b.a(a.get(),fs);
                label(a.get(),190-len,y+10,fs,accent());
                available=166-len;
                zone(12,y,184,22,a::cycle);
            }else if(s instanceof BooleanSetting a){
                box(171,y+5,19,11,5.5f,a.get()?accent():0xFF404352);
                box(a.get()?181:173,y+7,7,7,3.5f,a.get()?0xFF10121B:TEXT);
                zone(12,y,184,22,()->{if(appearance.contains(s))activate();a.toggle();});
            }else if(s instanceof SliderSetting a){
                String v=String.format(Locale.ROOT,a.getStep()>=1?"%.0f":"%.2f",a.get());
                label(v,190-Fonts.b.a(v,8),y+8,8,accent());
                box(18,y+16,172,2,1,0x33FFFFFF);
                float progress=(float)a.getPercent()*172;
                if(progress>0)box(18,y+16,progress,2,1,accent());
                box(15.5f+progress,y+14.5f,5,5,2.5f,TEXT);
                zone(12,y,184,22,()->{
                    if(appearance.contains(s))activate();
                    drag=(u,vv)->a.setPercent(Math.clamp((u-18)/172,0f,1f));
                    drag.move(ox,oy);
                });
            }else if(s instanceof ColorSetting a){
                available=89;
                int[] palette={a.getDefaultColor(),0xFF131520,0xFFF7F9FF,0xFF99ACFF,0xFF4FDFCA,0xFFFF778F,0xFFFFBD66};
                for(int k=0;k<palette.length;k++){
                    float l=109+k*12;
                    int tint=palette[k];
                    box(l,y+6,9,9,4.5f,tint);
                    if(a.get()==tint) DRAW.drawOutline(MAT,l-1,y+5,11,11,5.5f,.8f,TEXT);
                    zone(l-1,y,12,22,()->{
                        if(appearance.contains(s))activate();
                        if(a==layout.fill)layout.useFill.set(true);
                        a.set(tint);
                    });
                }
            }
            String name=s.getName();
            label(name,18,y+(s instanceof SliderSetting?8:10.5f),Math.min(9,9*available/Math.max(1,Fonts.b.a(name,9))),TEXT);
        }
    }
    private void adjust(float x,float y,float w,SliderSetting value,String title,boolean scale){
        label(title,x,y,8.5f,MUTED);
        String display=scale?Math.round(value.get()*100)+"%":String.valueOf(value.getValueInt());
        label(display,x+w-Fonts.b.a(display,8.5f),y,8.5f,TEXT);
        float fill=w*(float)value.getPercent();
        box(x,y+9,w,2,1,0x33FFFFFF);
        if(fill>0)box(x,y+9,fill,2,1,accent());
        box(x+fill-3,y+7,6,6,3,TEXT);
        zone(x-3,y+3,w+6,15,()->{
            activate();
            drag=(u,v)->{
                double targetValue=value.getMin()+Math.clamp((u-x)/w,0f,1f)*(value.getMax()-value.getMin());
                if(scale)layout.parts[part].resize(targetValue-value.get());
                else value.set(targetValue);
            };
            drag.move(ox,oy);
        });
    }
    private void details(GuiGraphicsExtractor g){
        float available=height-contentTop()-25;
        float centerY=contentTop()+available/2;
        float row=Math.min(21,(available-39)/(layout.parts.length+1));
        float panelH=39+row*(layout.parts.length+1);
        float top=centerY-panelH/2;
        panel(7,top,111,panelH);
        label("Слои",16,top+11,10,TEXT);
        button(61,top+3,51,16,"Сбросить",false,()->change(layout::reset));
        box(15,top+21,95,.65f,.3f,0x24FFFFFF);
        float first=top+24;
        for(int i=0;i<layout.parts.length;i++){
            int index=i;
            var p=layout.parts[i];
            float y=first+row*i;
            boolean hot=inside(mx,my,11,y,103,row);
            if(part==i||hot)box(11,y,103,row-1,5,part==i?ColorUtil.withAlphaFloat(accent(),.14f):0x12FFFFFF);
            if(part==i)box(11,y+4,2,row-9,1,accent());
            label(p.name,17,y+row/2,9,p.visible.get()?TEXT:MUTED);
            zone(11,y,74,row,()->part=index);
            toggle(90,y+row/2,p.visible.get(),()->change(p.visible::toggle));
        }
        float bottom=first+layout.parts.length*row+row/2;
        label("Фон",17,bottom,9,TEXT);
        toggle(90,bottom,layout.background.get(),()->change(layout.background::toggle));
        boolean active=selected==0?find(0,"Стиль") instanceof ModeSetting m && m.is("Свой"):((WidgetLayout)layout).custom.get();
        button(12,top+panelH-16,101,14,active?"Вернуть обычный":"Применить стиль",active,()->{
            if(!active)activate();
            else if(selected==0)((ModeSetting)find(0,"Стиль")).set(previousStyle);
            else ((WidgetLayout)layout).custom.set(false);
        });

        float mid=(width+118)/2f;
        zoom=Math.min(3f,Math.min((width-144f)/layout.WIDTH,(available-91)/layout.HEIGHT));
        cx=mid-layout.WIDTH*zoom/2;
        cy=centerY-layout.HEIGHT*zoom/2-5;
        float presets=cy-32;
        panel(mid-90,presets,180,22);
        for(int i=0;i<3;i++){
            int preset=i;
            button(mid-87+i*58,presets+3,57,16,i==0?"Базовый":i==1?"Зеркало":"Мини",false,()->change(()->layout.preset(preset)));
        }
        if(selected==0)target.previewLayout(g,cx,cy,zoom);
        else ((WidgetLayout.Editable)widgets[selected]).previewParts(g,cx,cy,zoom);
        DrawBatcher.flushPending();
        for(int pass=0;pass<2;pass++)for(int i=0;i<layout.parts.length;i++){
            if((pass==1)!=(i==part))continue;
            int index=i;
            TargetLayout.Part p=layout.parts[i];
            if(!p.visible.get())continue;
            float l=cx+zoom*p.left(),t=cy+zoom*p.top(),w=zoom*p.w(),h=zoom*p.h();
            boolean hot=inside(mx,my,l-1,t-1,w+2,h+2);
            if(part==i||hot){
                int tint=part==i?accent():0xA0FFFFFF;
                DRAW.drawOutline(MAT,l-1,t-1,w+2,h+2,3,.85f,tint);
                if(part==i)for(int corner=0;corner<4;corner++)
                    box(l+(corner%2)*w-1.6f,t+(corner/2)*h-1.6f,3.2f,3.2f,1.6f,tint);
            }
            zone(l-1,t-1,w+2,h+2,()->{
                part=index;
                dx=ox-l;dy=oy-t;
                drag=(u,v)->{
                    activate();
                    p.move((u-dx-cx)/zoom,(v-dy-cy)/zoom);
                };
            });
            if(i==part){
                zone(l+w-3,t+h-3,7,7,()->{
                    float initial=p.scale.getValueFloat();
                    drag=(u,v)->{
                        activate();
                        float factor=1+((u-ox)*w+(v-oy)*h)/(w*w+h*h);
                        p.scale.set(initial*factor);
                        p.move((l-cx)/zoom,(t-cy)/zoom);
                    };
                });
            }
        }
        var p=layout.parts[part];
        float y=cy+layout.HEIGHT*zoom+12;
        float span=Math.min(274,width-133);
        float track=(span-34)/2;
        panel(mid-span/2,y,span,31);
        adjust(mid-span/2+10,y+10,track,p.scale,"Размер",true);
        adjust(mid+7,y+10,track,layout.rounding,"Радиус",false);
        if(available>layout.HEIGHT*zoom+166){
            center("Перетащи слой  /  Колесо меняет размер",mid,y+48,8.5f,MUTED);
            button(mid-45,y+59,90,16,"Сбросить слой",false,()->change(p::reset));
        }
    }
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice){
        if(InputAccess.legacyMouseButton(e.button())!=0)return false;
        ox=(float)e.x();oy=(float)e.y();drag=null;
        for(int i=zones.size()-1;i>=0;i--){
            Zone z=zones.get(i);
            if(inside(ox,oy,z.x,z.y,z.w,z.h)){z.action.run();return true;}
        }
        return true;
    }
    @Override public boolean mouseDragged(MouseButtonEvent e,double x,double y){
        if(drag!=null)drag.move((float)e.x(),(float)e.y());
        return true;
    }
    @Override public boolean mouseReleased(MouseButtonEvent e){drag=null;return true;}
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double amount){
        if(picker)return true;
        if(tab==3){page=Math.max(0,page-(int)Math.signum(amount));return true;}
        if(tab==2) change(()->layout.parts[part].resize(Math.signum(amount)*.05));
        else if(tab==1 && x<203) scroll=Math.clamp(scroll-(int)Math.signum(amount),0,limit);
        else {
            for(String key:List.of("Масштаб","Размер","Размер HUD"))
                if(find(selected,key) instanceof SliderSetting s){s.set(s.get()+Math.signum(amount)*s.getStep());break;}
        }
        return true;
    }
}
