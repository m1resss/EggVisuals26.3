package egg.client.render.hud;

import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import egg.client.module.setting.ColorSetting;
import egg.client.util.ColorUtil;
import egg.client.module.setting.SliderSetting;

public class TargetLayout {
    public final int WIDTH, HEIGHT;
    public final class Part {
        public final String name;
        public final float width, height;
        public final SliderSetting x,y,scale;
        public final BooleanSetting visible;
        private final int startX,startY;

        Part(Module owner,String name,int left,int top,int w,int h) {
            this.name=name;
            width=w; height=h; startX=left; startY=top;
            String key="HUD / "+name;
            visible=new BooleanSetting(key,true,"");
            x=new SliderSetting(key+" X",left,0,WIDTH,.5,"");
            y=new SliderSetting(key+" Y",top,0,HEIGHT,.5,"");
            scale=new SliderSetting(key+" %",1,.5,Math.min(2,Math.floor(20*Math.min(WIDTH/width,HEIGHT/height))/20),.05,"");
            owner.addSettings(visible.setVisible(()->false),x.setVisible(()->false),
                    y.setVisible(()->false),scale.setVisible(()->false));
        }
        public float w(){return width*scale.getValueFloat();}
        public float h(){return height*scale.getValueFloat();}
        public float left(){return Math.min(x.getValueFloat(),WIDTH-w());}
        public float top(){return Math.min(y.getValueFloat(),HEIGHT-h());}
        public void move(float a,float b){
            x.set(Math.clamp(a,0f,WIDTH-w()));
            y.set(Math.clamp(b,0f,HEIGHT-h()));
        }
        public void resize(double amount){
            float cx=left()+w()*.5f,cy=top()+h()*.5f;
            scale.set(scale.get()+amount);
            move(cx-w()*.5f,cy-h()*.5f);
        }
        public void reset(){
            visible.set(true); scale.set(1); move(startX,startY);
        }
    }
    public final Part[] parts;
    public record Spec(String name,int x,int y,int w,int h) {}
    public final BooleanSetting background=new BooleanSetting("HUD / Фон",true,"");
    public final SliderSetting rounding=new SliderSetting("HUD / Радиус",9,0,24,1,"");
    public final BooleanSetting blur=new BooleanSetting("Размытие панели",true,"");
    public final SliderSetting shadow=new SliderSetting("Тень панели",100,0,100,5,"");
    public final SliderSetting line=new SliderSetting("Толщина рамки",.7,0,3,.1,"");
    public final SliderSetting strength=new SliderSetting("Яркость рамки",12,0,100,1,"");
    public final ColorSetting stroke=new ColorSetting("Цвет рамки",0xFFFFFFFF);
    public final ColorSetting fill=new ColorSetting("Оттенок панели",0xFF090B13);
    public final BooleanSetting useFill=new BooleanSetting("Свой фон",false,"");
    public int outline(float alpha){
        return ColorUtil.withAlphaFloat(stroke.get(),alpha*strength.getValueFloat()*.01f);
    }
    private void register(Module owner){
        owner.addSettings(background.setVisible(()->false),rounding.setVisible(()->false),
                blur.setVisible(()->false),shadow.setVisible(()->false),line.setVisible(()->false),
                strength.setVisible(()->false),stroke.setVisible(()->false),fill.setVisible(()->false),useFill.setVisible(()->false));
    }
    protected TargetLayout(Module owner,int width,int height,Spec... specs){
        WIDTH=width;
        HEIGHT=height;
        register(owner);
        parts=new Part[specs.length];
        for(int i=0;i<specs.length;i++){
            Spec a=specs[i];
            parts[i]=new Part(owner,a.name,a.x,a.y,a.w,a.h);
        }
    }
    public TargetLayout(Module owner){
        WIDTH=166; HEIGHT=48;
        register(owner);
        parts=new Part[]{
            new Part(owner,"Портрет",6,6,36,36),
            new Part(owner,"Имя",49,5,75,11),
            new Part(owner,"Здоровье",128,5,32,11),
            new Part(owner,"Полоса HP",49,20,110,4),
            new Part(owner,"Предметы",47,29,91,13),
            new Part(owner,"Пинг",139,30,26,11)
        };
    }
    public void preset(int index){
        reset();
        if(index==1){
            parts[0].move(124,6);
            parts[1].move(7,5);
            parts[2].move(84,5);
            parts[3].move(7,20);
            parts[4].move(6,29);
            parts[5].move(98,30);
        }else if(index==2){
            parts[0].scale.set(.8);
            parts[0].move(10,9);
            parts[1].move(49,10);
            parts[2].move(127,10);
            parts[3].scale.set(1);
            parts[3].move(49,30);
            parts[4].visible.set(false);
            parts[5].visible.set(false);
            rounding.set(20);
        }
    }
    public void reset(){
        for(Part p:parts) p.reset();
        background.set(true); rounding.set(9);
        blur.set(true); shadow.set(100); line.set(.7); strength.set(12); stroke.reset(); fill.reset(); useFill.set(false);
    }
}
