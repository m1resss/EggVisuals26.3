package egg.client.render.world;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.Pipelines;
import egg.client.util.ColorUtil;
import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class WinterTrailRenderer {
    private static final int STRANDS = 7;
    private static final double STEP = 0.095;
    private static final long LIFE = 1_850_000_000L;
    private static final long SNOW_LIFE = 1_600_000_000L;
    private final Map<UUID, Path> paths = new HashMap<>();
    private final Vector3f right = new Vector3f();
    private final Vector3f up = new Vector3f();
    private ByteBufferBuilder allocator;

    private record Knot(Vec3 position, long born, long index, float spacing, float yaw) {}

    private static final class Path {
        final ArrayList<Knot> knots = new ArrayList<>();
        final java.util.ArrayDeque<Knot> snow = new java.util.ArrayDeque<>();
        Vec3 anchor;
        float spacing, yaw;
        long seen;
        double remainder;
        long sequence;
        int limit;

        void reset(Vec3 pos, long now, float gap, float heading) {
            spacing = gap;
            yaw = heading;
            knots.clear();
            snow.clear();
            anchor = pos;
            remainder = 0;
            sequence = 0;
            seen = now;
            knots.add(new Knot(pos, now, sequence, spacing, yaw));
        }

        void advance(Vec3 next, long now, float gap, float heading) {
            double length = anchor.distanceTo(next);
            if (length > 4.0 || now - seen > 250_000_000L) {
                reset(next, now, gap, heading);
                return;
            }
            // Carry the unused arc length across frames, even around corners.
            double distance = STEP - remainder;
            while (distance <= length && length > 0) {
                double fraction = distance / length;
                long born = seen + (long) ((now - seen) * fraction);
                Knot point = new Knot(anchor.lerp(next, fraction), born, ++sequence,
                        spacing + (gap-spacing)*(float)fraction, yaw + (heading-yaw)*(float)fraction);
                knots.add(point);
                snow.addLast(point);
                distance += STEP;
            }
            remainder = Math.max(0, length + STEP - distance);
            spacing = gap;
            yaw = heading;
            anchor = next;
            seen = now;
            while (!snow.isEmpty() && (snow.size() > 160 || now-snow.getFirst().born > SNOW_LIFE))
                snow.removeFirst();
            while (!knots.isEmpty() && (knots.size() > limit + 1 || now - knots.getFirst().born > LIFE)) {
                knots.removeFirst();
            }
        }
    }

    public void updatePlayer(Player player, float delta, long now, int maxPoints, float bottom, float top) {
        Path path = paths.computeIfAbsent(player.getUUID(), id -> new Path());
        path.limit = maxPoints * 2;
        Vec3 feet = player.getPosition(delta);
        float yaw = Mth.rotLerp(delta, player.yBodyRotO, player.yBodyRot) * Mth.DEG_TO_RAD;
        // Store the vertical span with each sample so crouching doesn't shift the old trail.
        float span = Math.max(.12f, Math.abs(top-bottom));
        float low = Math.clamp((top+bottom-span)*.5f, 0f, 1f-span);
        float gap = player.getBbHeight()*span/(STRANDS-1);
        Vec3 next = feet.add(0.22 * Mth.sin(yaw), player.getBbHeight()*low, -0.22 * Mth.cos(yaw));
        if (path.anchor == null || path.anchor.distanceToSqr(next) > 16.0) {
            path.reset(next, now, gap, yaw);
            return;
        }
        double dt = (now - path.seen) * 1e-9;
        float follow = (float)(1.0-Math.exp(-32.0*dt));
        float turn = Mth.wrapDegrees((yaw-path.yaw)*Mth.RAD_TO_DEG)*Mth.DEG_TO_RAD;
        path.advance(path.anchor.lerp(next,follow),now,path.spacing+(gap-path.spacing)*follow,
                path.yaw + turn*(float)(1-Math.exp(-11*dt)));
    }

    public void render(Camera camera, Vec3 camPos, long now, float time, float thickness, float glow,
                       float wave, float audio, String palette, int moduleColor, float density, float vortex) {
        paths.values().removeIf(path -> path.seen != now);
        if (paths.isEmpty()) return;
        int color = switch (palette) {
            case "Полярная ночь" -> 0xFF997EFF;
            case "Мятный лёд" -> 0xFF60F2D9;
            case "Цвет модуля" -> moduleColor | 0xFF000000;
            default -> 0xFF77C8FF;
        };
        int snowColor = ColorUtil.lerp(color,0xFFFFFFFF,.76f);
        right.set(1, 0, 0).rotate(camera.rotation());
        up.set(0, 1, 0).rotate(camera.rotation());
        if (allocator == null) allocator = new ByteBufferBuilder(65536);
        try {
            BufferBuilder mesh = new BufferBuilder(allocator, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            for (Path path : paths.values()) {
                for (int line=0; line<STRANDS; line++) {
                    ribbon(mesh,path,camPos,now,time,thickness,wave,glow,audio,color,line,vortex);
                }
                if (density > 0) {
                    for (Knot k : path.snow) {
                        if (noise(k.index,1) < density)
                            flake(mesh,k,camPos,now,time,thickness,wave,glow,snowColor,vortex);
                    }
                }
            }
            var data = mesh.build();
            if (data != null) MeshDrawUtil.drawLabeled(Pipelines.TRAIL_WINTER, data, "egg winter snow");
        } finally {
            allocator.discard();
        }
    }

    private static float smooth(float value) {
        float t = Math.clamp(value, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    private static float noise(long index, int salt) {
        long x = index * 0x9E3779B97F4A7C15L + salt * 0xD1B54A32D192ED03L;
        x = (x ^ (x >>> 30)) * 0xBF58476D1CE4E5B9L;
        x = (x ^ (x >>> 27)) * 0x94D049BB133111EBL;
        return (x >>> 40) * 0x1.0p-24f;
    }

    // Each sample carries the player's local right axis. The wake keeps its
    // orientation through turns, and opens from a vertical fan into a spiral.
    private static Vec3 center(Knot k,Vec3 cam,long now,float time,float wave,int line,float vortex) {
        float age=(now-k.born)*1e-9f;
        float phase=(k.index%256)*(float)Math.TAU/256f;
        float fan=(line-3)/3f;
        float loose=smooth(age/.24f);
        float twist=age*(4.8f+1.6f*Math.abs(fan))*vortex;
        float ripple=Mth.sin(phase*5-time*2.2f+line*.86f);
        float radius=k.spacing*3;
        float angle=twist+loose*(.43f*ripple*wave+.34f*fan);
        float lateral=fan*radius*Mth.sin(angle)+loose*.058f*wave*Mth.sin(phase*7+time+line);
        float height=radius*(1+fan*Mth.cos(angle)+loose*.22f*wave*ripple);
        return k.position.subtract(cam).add(lateral*Mth.cos(k.yaw),height,lateral*Mth.sin(k.yaw));
    }

    private static void ribbon(BufferBuilder mesh, Path path, Vec3 cam, long now, float time,
                               float thickness,float wave,float glow,float audio,int color,int line,float vortex) {
        int count = path.knots.size();
        if (count == 0) return;
        Vec3 end = path.anchor.subtract(cam).add(0,path.spacing*line,0);
        Vec3 a = center(path.knots.getFirst(),cam,now,time,wave,line,vortex);
        Vec3 prev = a, lastSide=null, low=null, high=null;
        float reach=path.limit*(.82f+.18f*noise(line,17));
        float lastU=0;
        int lastColor=0;
        for(int i=0;i<=count;i++) {
            Vec3 b = i+1<count ? center(path.knots.get(i+1),cam,now,time,wave,line,vortex) : end;
            Vec3 side = a.cross(b.subtract(prev));
            if (side.lengthSqr()<1e-12) side = lastSide==null ? new Vec3(0,1,0) : lastSide;
            else side=side.normalize();
            if(lastSide!=null && side.dot(lastSide)<0) side=side.scale(-1);
            lastSide=side;
            Knot k=path.knots.get(Math.min(i,count-1));
            float age=(float)(now-k.born)/LIFE;
            float behind=i==count ? 0 : (float)(path.sequence-k.index+path.remainder/STEP);
            float tail=Math.max(age,behind/reach);
            float fade=(1-smooth((tail-.36f)/.64f))*smooth(((float)a.length()-.37f)/.55f);
            float plume = line==3 ? 1.48f : line%2==0 ? .98f : .63f;
            float width=Math.min(k.spacing*1.35f,.090f*thickness*(1+.17f*audio))*plume
                    *(.56f+.64f*smooth(tail*4))*(1-.75f*smooth(tail));
            Vec3 offset=side.scale(width);
            Vec3 lo=a.subtract(offset), hi=a.add(offset);
            float mist = line==3 ? .28f : (line%2==0 ? .05f : .54f);
            int tint=ColorUtil.withAlphaFloat(ColorUtil.lerp(color,0xFFFFFFFF,mist),
                    Math.min(1,fade*(.33f+.28f*glow)));
            // Keep the longitudinal coordinate continuous across all segments.
            float u=-96f+(float)(path.sequence%256)*.125f-behind*.125f+(time*.42f%32f)+line*3.71f;
            if(i>0 && a.distanceToSqr(prev)>1e-12) {
                vertex(mesh,low,lastU,0,lastColor);
                vertex(mesh,high,lastU,1,lastColor);
                vertex(mesh,hi,u,1,tint);
                vertex(mesh,lo,u,0,tint);
            }
            low=lo; high=hi; lastU=u; lastColor=tint;
            prev=a; a=b;
        }
    }

    private void flake(BufferBuilder mesh,Knot k,Vec3 cam,long now,float time,float thickness,
                       float wave,float glow,int color,float vortex) {
        long id=k.index;
        float age=(now-k.born)*1e-9f;
        float t=age/(.88f+.70f*noise(id,2));
        if(t>=1) return;
        float phase=noise(id,3)*(float)Math.TAU;
        float flutter=phase+age*(2.5f+noise(id,4)*2.8f);
        Vec3 root=center(k,cam,now,time,wave,(int)(id%STRANDS),vortex);
        float spread=(.16f+.46f*noise(id,5))*t;
        float wind=.15f*wave*t;
        float height=t*(.30f+.52f*noise(id,6))-t*t*(.84f+.50f*noise(id,7));
        Vec3 p=root.add(spread*Mth.cos(phase)+wind*Mth.sin(flutter),height,
                spread*Mth.sin(phase)+wind*Mth.cos(flutter));
        float fade=smooth(t/.12f)*(1-smooth((t-.48f)/.52f))*smooth(((float)p.length()-.38f)/.62f);
        if(fade<.005f) return;
        float type=noise(id,8);
        float size=(type<.20f ? .078f : type<.41f ? .048f : .017f)
                *(.68f+.76f*noise(id,9))*(.8f+.2f*thickness);
        float twinkle=.5f+.5f*Mth.sin(phase+age*8);
        float spin=phase+age*(noise(id,10)-.5f)*3;
        if(type<.41f) sprite(mesh,p,size*1.85f,0,2,
                ColorUtil.withAlphaFloat(color,Math.min(1,fade*.16f*glow)));
        sprite(mesh,p,size,spin,type<.20f ? 1 : type<.41f ? 3 : 0,
                ColorUtil.withAlphaFloat(color,fade*(.46f+.54f*twinkle)));
        // A slower, expanding pocket of spindrift separates from each gust.
        if(id%4==0) sprite(mesh,root.add(0,.18*t,0),(.11f+.26f*t)*thickness,spin*.45f,4,
                ColorUtil.withAlphaFloat(color,fade*.077f*glow));
        for(int i=0;i<2;i++) {
            float a=flutter+i*3.14f;
            float r=(.04f+.23f*noise(id,12+i))*smooth(t*4);
            Vec3 dust=p.add(Mth.cos(a)*r,r*Mth.sin(a),Mth.sin(a+phase)*r);
            sprite(mesh,dust,.008f+.007f*noise(id,16+i),0,0,ColorUtil.withAlphaFloat(color,fade*.81f));
        }
    }

    private void sprite(BufferBuilder mesh, Vec3 pos, float size, float angle, int kind, int color) {
        float x = Mth.cos(angle) * size;
        float y = Mth.sin(angle) * size;
        Vec3 u = new Vec3(right.x*x + up.x*y, right.y*x + up.y*y, right.z*x + up.z*y);
        Vec3 v = new Vec3(up.x*x - right.x*y, up.y*x - right.y*y, up.z*x - right.z*y);
        int start = kind * 2;
        vertex(mesh, pos.subtract(u).subtract(v), start, 0, color);
        vertex(mesh, pos.add(u).subtract(v), start + 1, 0, color);
        vertex(mesh, pos.add(u).add(v), start + 1, 1, color);
        vertex(mesh, pos.subtract(u).add(v), start, 1, color);
    }

    private static void vertex(BufferBuilder mesh, Vec3 pos, float u, float v, int color) {
        mesh.addVertex((float) pos.x, (float) pos.y, (float) pos.z).setUv(u, v).setColor(color);
    }

    public void retainPlayers(Set<UUID> players) {
        paths.keySet().retainAll(players);
    }

    public void clear() {
        paths.clear();
        if (allocator != null) {
            allocator.close();
            allocator = null;
        }
    }
}
