package egg.client.render.world;

import com.mojang.blaze3d.vertex.BufferBuilder;
import egg.client.util.ColorUtil;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/** Short-lived, branching return strokes. Each channel keeps its own path until it burns out. */
public final class LightningTargetRenderer {
    private static final int STEPS=48;
    private final Vector3f[] path=new Vector3f[STEPS+1];
    private final Vector3f a=new Vector3f(), b=new Vector3f();
    private final Vector3f right=new Vector3f(), up=new Vector3f(), view=new Vector3f();

    public LightningTargetRenderer(){
        for(int i=0;i<path.length;i++)path[i]=new Vector3f();
    }

    private static float noise(int channel,int key){
        int n=channel*0x9E3779B9+key*0x632BE5AB;
        n=(n^(n>>>16))*0x7feb352d;
        n=(n^(n>>>15))*0x846ca68b;
        return ((n^(n>>>16)) & 65535)/32768f-1;
    }

    private static float smooth(float u){
        float t=Math.clamp(u,0f,1f);
        return t*t*(3-2*t);
    }

    // The main channel holds for a few frames. Only small kinks change during a flash.
    private float crackle(int seed,int point,float tick){
        int frame=(int)tick;
        float t=smooth((tick-frame-.56f)*2.28f);
        float start=noise(seed+frame*97,point);
        return start+(noise(seed+(frame+1)*97,point)-start)*t;
    }

    public void draw(BufferBuilder mesh,Vector3f cameraRight,Vector3f cameraUp,
                     float x,float y,float z,float height,float radius,double time,float hurt,int tint,float fade){
        right.set(cameraRight);
        up.set(cameraUp);
        right.cross(up,view);
        if(view.x*x+view.y*y+view.z*z<0)view.negate();
        int edge=ColorUtil.lerp(tint,0xFF9D8BFF,.54f*(1-hurt));
        double clock=time*2.52;
        int newest=(int)Math.floor(clock);
        for(int seed=newest-1;seed<=newest;seed++){
            float age=(float)(clock-seed);
            float ignition=smooth(age/.17f);
            float decay=1-smooth((age-.88f)/1.07f);
            float second=Math.max(0,1-Math.abs(age-.82f-.18f*noise(seed,8))*5);
            float flash=.78f+.22f*Math.max(second,1-smooth(age/.62f));
            float alpha=fade*ignition*decay*flash;
            if(alpha<.005f)continue;
            float base=seed*2.4f+noise(seed,1)*1.1f;
            float direction=noise(seed,2)>=0?1:-1;
            float sweep=direction*(5.32f+noise(seed,3)*.95f);
            float top=height*(.35f+.09f*noise(seed,4));
            float drop=height*(.69f+.16f*noise(seed,5));
            float scale=Math.clamp(radius,.53f,1.3f);
            float width=(.164f+.048f*second+.035f*hurt)*(.87f+.13f*flash);
            float tick=age*3.35f;
            // Uneven turns around the body, with independent path lengths and slopes.
            for(int j=0;j<=STEPS;j++){
                float u=j/(float)STEPS;
                float phi=base+sweep*u+direction*age*.59f;
                float angle=phi+.18f*Mth.sin(phi*2+age)+.075f*noise(seed,30+j);
                float r=radius*(.73f+.105f*Mth.sin(phi*3+seed))
                        +scale*(.065f*noise(seed,90+j)+.046f*crackle(seed,150+j,tick));
                float lift=height*(.073f*Mth.sin(phi*2.1f+seed)+.04f*Mth.sin(phi*4-age));
                float kink=scale*(.065f*noise(seed,210+j)+.054f*crackle(seed,270+j,tick));
                path[j].set(x+r*Mth.cos(angle),y+top-drop*u+lift+kink,z+r*Mth.sin(angle));
            }
            float head=age*4.8f;
            float tail=Math.max(0,(age-1.04f)*.83f);
            for(int j=1;j<=STEPS;j++){
                float u=j/(float)STEPS;
                float lit=smooth((head-u)*13)*smooth((u-tail)*9)*smooth((1.02f-u)*10);
                float strength=lit*alpha;
                if(strength<.004f)continue;
                float w=width*(.79f+.21f*Mth.sin(u*Mth.PI)+.07f*noise(seed,j+350));
                channel(mesh,path[j-1],path[j],w,edge,strength);
            }
            // One or two return channels share exact endpoints with the trunk.
            for(int split=0;split<2;split++){
                int key=seed*17+split;
                int start=5+split*21+(key&3);
                int count=10+((key>>>2)&3);
                float side=noise(key,410)>0?1:-1;
                float charge=alpha*smooth((head-(start+count)/(float)STEPS)*6)
                        *smooth((start/(float)STEPS-tail)*9)*(.65f+.35f*second);
                if(charge<.01f)continue;
                a.set(path[start]);
                for(int i=1;i<=count;i++){
                    int j=start+i;
                    float arch=i==count?0:Mth.sin(Mth.PI*i/count);
                    float offset=scale*arch;
                    float theta=base+sweep*j/STEPS+direction*age*.59f;
                    float step=offset*(.13f+.09f*noise(key,430+i));
                    b.set(path[j]).add(step*Mth.cos(theta),side*offset*(.16f+.095f*crackle(key,450+i,tick)),step*Mth.sin(theta));
                    channel(mesh,a,b,width*.68f,edge,charge);
                    a.set(b);
                }
            }
            // Short, tapering leaders extend away from a live bend.
            for(int k=0;k<3;k++){
                int root=7+k*14+(seed&3);
                float u=root/(float)STEPS;
                float charge=alpha*smooth((head-u)*5)*smooth((u-tail)*8);
                if(charge<.01f)continue;
                Vector3f p=path[root];
                a.set(p);
                float angle=base+sweep*u+noise(seed,500+k)*1.3f;
                float dy=noise(seed,510+k)*.42f;
                for(int i=1;i<=6;i++){
                    float v=i/6f;
                    int key=seed*19+k;
                    b.set(p).add(scale*(v*.32f*Mth.cos(angle)+.044f*noise(key,i)),
                            dy*v+.049f*crackle(key,530+i,tick),
                            scale*(v*.32f*Mth.sin(angle)+.044f*noise(key,20+i)));
                    channel(mesh,a,b,width*(.67f-.41f*v),edge,charge*(1-.86f*v));
                    a.set(b);
                }
            }
        }
    }

    // Work in the camera plane at the midpoint depth. Reproject each end to preserve
    // occlusion while giving the fragment shader a circular footprint even at a grazing angle.
    private void channel(BufferBuilder mesh,Vector3f p,Vector3f q,float radius,int color,float energy){
        float z0=p.dot(view), z1=q.dot(view);
        if(z0<.08f || z1<.08f || energy<.003f)return;
        float z=(z0+z1)*.5f;
        float dx=(q.dot(right)/z1-p.dot(right)/z0)*z;
        float dy=(q.dot(up)/z1-p.dot(up)/z0)*z;
        float length=(float)Math.sqrt(dx*dx+dy*dy);
        if(length<.0005f)return;
        float r=Math.max(radius,z*.006f);
        float extent=1+length/(2*r);
        float tx=dx/length,ty=dy/length;
        int rgba=ColorUtil.withAlphaFloat(color,energy);
        vertex(mesh,p,-tx+ty,-ty-tx,r*z0/z,-extent,-1,rgba);
        vertex(mesh,p,-tx-ty,-ty+tx,r*z0/z,-extent, 1,rgba);
        vertex(mesh,q, tx-ty, ty+tx,r*z1/z, extent, 1,rgba);
        vertex(mesh,q, tx+ty, ty-tx,r*z1/z, extent,-1,rgba);
    }

    private void vertex(BufferBuilder mesh,Vector3f p,float x,float y,float r,float u,float v,int color){
        mesh.addVertex(p.x+r*(x*right.x+y*up.x),p.y+r*(x*right.y+y*up.y),p.z+r*(x*right.z+y*up.z))
                .setUv(u,v).setColor(color);
    }
}
