package egg.client.render.world;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.Pipelines;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.concurrent.ThreadLocalRandom;

public final class MamaBirdRenderer {
    private static final Identifier BIRD=Identifier.fromNamespaceAndPath("egg","textures/world/mama_bird.png");
    private static final SoundEvent MEME=SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("egg","kill.mama_bird"));
    private static final double BURST=0.75;
    // Times below are relative to the pop in the original recording.
    private static final double[] CHIRPS={.864,1.268,1.598,2.002,2.388,2.777,3.187,3.558,3.941};
    private record Chick(Vec3 start,Vec3 end,double flight,double size,double roll,boolean mirror) {}
    private record Flock(Vec3 origin,long born,Chick[] chicks,SimpleSoundInstance clip) {}
    private final ArrayDeque<Flock> active=new ArrayDeque<>();
    private ClientLevel world;
    private ByteBufferBuilder storage;
    private Vec3 right,up;

    public void spawn(Minecraft mc,Vec3 origin,boolean sound) {
        if(mc.level==null || mc.player==null)return;
        if(world!=mc.level) clear(mc);
        world=mc.level;
        long now=System.nanoTime();
        if(active.size()>=6)stop(mc,active.removeFirst());
        SimpleSoundInstance clip=null;
        if(sound && (active.isEmpty() || now-active.getLast().born>850_000_000L)){
            clip=new SimpleSoundInstance(MEME,SoundSource.PLAYERS,.75f,1f,RandomSource.create(),
                    origin.x,origin.y+.8,origin.z);
            mc.getSoundManager().play(clip);
        }
        var rng=ThreadLocalRandom.current();
        Chick[] chicks=new Chick[11];
        double phase=rng.nextDouble(Math.TAU);
        for(int i=0;i<chicks.length;i++){
            double angle=phase+i*2.399963;
            double radius=.43+.119*i;
            Vec3 start=origin.add(0,rng.nextDouble(.48,1.19),0);
            Vec3 dest=start.add(Math.cos(angle)*radius,0,Math.sin(angle)*radius);
            var wall=mc.level.clip(new ClipContext(start,dest,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,mc.player));
            if(wall.getType()!=HitResult.Type.MISS)dest=start.lerp(wall.getLocation(),.84);
            var ground=mc.level.clip(new ClipContext(dest,dest.add(0,-3.6,0),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,mc.player));
            Vec3 end=ground.getLocation();
            double flight=Math.sqrt(2*(start.y-end.y+.32)/10.5)+rng.nextDouble(.02,.13);
            chicks[i]=new Chick(start,end,flight,rng.nextDouble(.29,.44),rng.nextDouble(-1.9,1.9),i%2==0);
        }
        active.addLast(new Flock(origin,now,chicks,clip));
    }

    public void render(Minecraft mc,Camera camera,Vec3 eye,boolean sound){
        if(active.isEmpty())return;
        if(mc.level!=world || mc.player==null){clear(mc);return;}
        long now=System.nanoTime();
        while(!active.isEmpty() && now-active.getFirst().born>=(long)((BURST+4.564)*1e9))stop(mc,active.removeFirst());
        if(active.isEmpty())return;
        if(storage==null)storage=new ByteBufferBuilder(8192);
        right=new Vec3(new Vector3f(1,0,0).rotate(camera.rotation()));
        up=new Vec3(new Vector3f(0,1,0).rotate(camera.rotation()));
        try {
            var mesh=new BufferBuilder(storage,PrimitiveTopology.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
            for(Flock flock:active){
                if(!sound && flock.clip!=null && mc.getSoundManager().isActive(flock.clip))stop(mc,flock);
                double age=(now-flock.born)*1e-9;
                if(age<BURST){
                    double intro=smooth(age/.13);
                    double squash=smooth((age-BURST+.116)/.116);
                    double h=1.72*(.79+.21*intro)*(1-.14*squash);
                    bird(mesh,flock.origin.subtract(eye),h,1+.12*squash,.025*Math.sin(age*5),intro,false);
                    continue;
                }
                double t=age-BURST;
                for(int i=0;i<flock.chicks.length;i++){
                    Chick chick=flock.chicks[i];
                    double p=Math.min(t/chick.flight,1);
                    double landed=Math.max(0,t-chick.flight);
                    double hop=0;
                    for(int j=0;j<CHIRPS.length;j++){
                        if((i+3*j)%5>1)continue;
                        double step=(t-CHIRPS[j]+.035)/.24;
                        if(step>=0 && step<1)hop=4*step*(1-step);
                    }
                    double rise=1.38*p*(1-p)+.12*Math.abs(Math.sin(landed*14))*Math.exp(-landed*5)+.154*hop;
                    Vec3 feet=chick.start.lerp(chick.end,p).subtract(eye).add(0,rise,0);
                    double tilt=chick.roll*(1-smooth(p))+.13*Math.sin(age*5+i)*(.3+hop);
                    double fade=1-smooth((t-4.014-i*.016)/.38);
                    bird(mesh,feet,chick.size*(1+.10*hop),1,tilt,fade,chick.mirror);
                }
            }
            var data=mesh.build();
            if(data!=null) MeshDrawUtil.drawTextured(Pipelines.MAMA_BIRD,data,BIRD);
        }finally{storage.discard();}
    }

    private static double smooth(double t){t=Math.clamp(t,0,1);return t*t*(3-2*t);}
    private void bird(BufferBuilder buf,Vec3 feet,double height,double width,double roll,double alpha,boolean mirror){
        alpha*=smooth((feet.length()-.28)/.57);
        if(alpha<.005)return;
        double c=Math.cos(roll),s=Math.sin(roll);
        Vec3 center=feet.add(0,height*.5,0);
        Vec3 u=right.scale(c).add(up.scale(s)).scale(height*width*(232.0/672));
        Vec3 v=up.scale(c).subtract(right.scale(s)).scale(height*.5);
        int color=0xffffff|((int)(255*alpha)<<24);
        float l=mirror?1:0;
        point(buf,center.subtract(u).add(v),l,0,color);
        point(buf,center.add(u).add(v),1-l,0,color);
        point(buf,center.add(u).subtract(v),1-l,1,color);
        point(buf,center.subtract(u).subtract(v),l,1,color);
    }

    private static void point(BufferBuilder buf,Vec3 p,float u,float v,int color){
        buf.addVertex((float)p.x,(float)p.y,(float)p.z).setUv(u,v).setColor(color);
    }
    private static void stop(Minecraft mc,Flock flock){
        if(flock.clip!=null)mc.getSoundManager().stop(flock.clip);
    }
    public void clear(Minecraft mc){
        for(Flock flock:active)stop(mc,flock);
        active.clear();
        world=null;
        if(storage!=null){storage.close();storage=null;}
    }
}
