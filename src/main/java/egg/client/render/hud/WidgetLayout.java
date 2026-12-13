package egg.client.render.hud;

import egg.client.module.Module;
import egg.client.module.render.Interface;
import egg.client.module.setting.BooleanSetting;
import egg.client.render.msdf.Draw2DProcessor;
import egg.client.render.msdf.Fonts;
import egg.client.render.msdf.pipeline.DrawBatcher;
import egg.client.util.ColorUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

/** Coordinates are local to one template. Lists repeat the body, keeping the title once. */
public final class WidgetLayout extends TargetLayout {
    public interface Editable {
        WidgetLayout parts();
        void previewParts(GuiGraphicsExtractor context,float x,float y,float zoom);
    }
    public final BooleanSetting custom=new BooleanSetting("Своя раскладка",false,"Настраивается в редакторе HUD");
    private final int headerParts;
    private final boolean watermark;
    private float scale,step;
    private int columns;
    public float x,y,w,h,alpha;
    public WidgetLayout(Module owner,int width,int height,int headerParts,Spec... specs){
        super(owner,width,height,specs);
        this.headerParts=headerParts;
        watermark=owner instanceof Interface;
        owner.addSettings(custom);
    }
    @Override public void preset(int index){
        reset();
        if(index==1){
            for(Part p:parts) p.move(WIDTH-p.left()-p.w(),p.top());
        } else if(index==2){
            for(Part p:parts) p.resize(-.15);
            background.set(false);
        }
    }
    public void preview(float left,float top,float zoom,int color,double opacity){
        x=left; y=top; w=WIDTH*zoom; h=HEIGHT*zoom; scale=zoom;
        alpha=1; columns=1; step=h;
        panel(color,opacity);
    }
    public void place(float px,float py,float size,int count,boolean horizontal,float visibility,int color,double opacity){
        var window=Minecraft.getInstance().getWindow();
        float sw=window.getGuiScaledWidth(),sh=window.getGuiScaledHeight();
        count=Math.max(1,count);
        columns=horizontal?Math.clamp((int)((sw-8)/(WIDTH*size)),1,count):1;
        int rows=(count+columns-1)/columns;
        float stride=HEIGHT;
        if(headerParts>0){
            float top=HEIGHT,bottom=0;
            for(int i=headerParts;i<parts.length;i++){
                Part p=parts[i];
                if(!p.visible.get())continue;
                top=Math.min(top,p.top());
                bottom=Math.max(bottom,p.top()+p.h());
            }
            stride=Math.max(0,bottom-top+4);
            for(int i=0;i<headerParts;i++){
                Part p=parts[i];
                if(p.visible.get())stride=Math.max(stride,p.top()+p.h()-top+4);
            }
        }
        float totalHeight=HEIGHT+(rows-1)*stride;
        scale=Math.min(size,Math.min((sw-8)/(WIDTH*columns),(sh-8)/totalHeight));
        step=stride*scale;
        w=WIDTH*columns*scale; h=totalHeight*scale;
        x=Math.clamp(px*(sw-w),4f,Math.max(4f,sw-w-4));
        y=Math.clamp(py*(sh-h),4f,Math.max(4f,sh-h-4));
        Interface iface=Interface.getInstance();
        if(iface!=null)y=Math.min(sh-h-4,watermark?iface.belowIsland(x,y,w):iface.getAdjustedY(x,y,w,h));
        alpha=visibility;
        panel(color,opacity);
    }
    private void panel(int color,double opacity){
        if(!background.get())return;
        float r=Math.min(Math.min(w,h)/2,rounding.getValueFloat()*scale);
        var draw=Draw2DProcessor.INSTANCE;
        Interface.drawHudShadow(null,x,y,w,h,r,alpha*shadow.getValueFloat()*.01f,scale);
        if(blur.get())draw.drawPanelBlur(null,x,y,w,h,r,alpha);
        draw.drawRect(null,x,y,w,h,r,ColorUtil.withAlpha(useFill.get()?fill.get():color,(int)(opacity*alpha)));
        if(line.get()>0)draw.drawOutline(null,x,y,w,h,r,line.getValueFloat()*scale,outline(alpha));
        Interface iface=Interface.getInstance();
        if(iface!=null && iface.isHudThemeGradient()){
            int tint=iface.computeHudGradientColor(iface.getHudGradientStrength(),alpha);
            draw.drawGradient(null,x,y,w,h,r,tint,0,0,tint);
        }
        DrawBatcher.flushPending();
    }
    public Cell cell(int part,int row){
        Part p=parts[part];
        return new Cell(x+(row%columns*WIDTH+p.left())*scale,y+row/columns*step+p.top()*scale,
                p.w()*scale,p.h()*scale,scale*p.scale.getValueFloat(),p.visible.get());
    }
    public record Cell(float x,float y,float w,float h,float scale,boolean visible){
        public float cx(){return x+w/2;}
        public float cy(){return y+h/2;}
        public void text(String content,float font,int color,boolean centered){
            if(!visible || content.isEmpty())return;
            float size=font*scale;
            float natural=Fonts.b.a(content,size);
            if(natural>w)size*=w/natural;
            Fonts.b.a(null,content,centered?cx()-Fonts.b.a(content,size)/2:x,cy()-Fonts.b.a(size)/2,size,color);
        }
        public void item(GuiGraphicsExtractor g,ItemStack stack){
            if(!visible || stack.isEmpty())return;
            DrawBatcher.flushPending();
            g.pose().pushMatrix();
            try{
                g.pose().translate(x,y);
                g.pose().scale(w/16,h/16);
                g.item(stack,0,0);
            }finally{g.pose().popMatrix();}
        }
    }
}
