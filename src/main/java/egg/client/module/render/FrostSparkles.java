package egg.client.module.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import java.util.Random;
import net.minecraft.client.Camera;
import org.joml.Vector3f;

final class FrostSparkles {
    // Texel coordinates and blue-channel arrival values sampled on frost_field.png.
    private record Site(int x, int y, int arrival) {}
    private static final Site[] SITES = {
        new Site(440,457,47), new Site(651,579,78), new Site(647,285,118), new Site(346,424,91),
        new Site(708,558,82), new Site(396,276,107), new Site(407,816,127), new Site(335,214,158),
        new Site(665,447,80), new Site(329,314,130), new Site(407,212,121), new Site(431,764,103),
        new Site(519,746,89), new Site(639,678,75), new Site(524,603,34), new Site(592,639,61),
        new Site(744,287,113), new Site(393,639,59), new Site(336,699,89), new Site(452,610,53),
        new Site(487,413,42), new Site(762,576,108), new Site(601,178,135), new Site(446,308,83),
        new Site(509,819,120), new Site(600,466,47), new Site(587,269,101), new Site(690,145,171),
        new Site(575,395,50), new Site(815,661,134), new Site(547,343,65), new Site(247,335,156),
        new Site(154,291,217), new Site(657,370,75), new Site(285,397,135), new Site(384,372,91),
        new Site(345,509,86), new Site(736,441,114), new Site(595,552,46), new Site(395,716,103),
        new Site(531,660,56), new Site(273,455,136), new Site(653,516,61), new Site(637,80,179),
        new Site(410,874,148), new Site(231,249,211), new Site(368,566,66), new Site(400,151,145),
        new Site(168,221,225), new Site(747,657,121), new Site(458,695,76), new Site(581,702,86),
        new Site(718,348,102), new Site(281,550,104), new Site(426,516,51), new Site(340,138,192),
        new Site(423,934,168), new Site(510,296,92), new Site(473,894,160), new Site(454,364,59),
        new Site(276,178,193), new Site(257,605,120), new Site(695,624,97), new Site(230,417,161),
    };

    private record Spark(float x, float z, float start, float lifetime, float height, float phase, float size) {}
    private final Spark[] sparks;
    private final Vector3f right = new Vector3f(), up = new Vector3f();

    FrostSparkles(float seed, float radius, int count) {
        Random random = new Random(Float.floatToIntBits(seed));
        sparks = new Spark[Math.min(count, SITES.length)];
        float cos = (float)Math.cos(seed), sin = (float)Math.sin(seed);
        boolean flip = seed*1.73f % 1f < .5f;
        int offset = random.nextInt(SITES.length);
        for (int i=0; i<sparks.length; i++) {
            Site site = SITES[(offset+i*17)%SITES.length];
            float u = (site.x+.5f)/512f-1, v = (site.y+.5f)/512f-1;
            // Undo the shader's fixed distortion, reflection and rotation once at spawn.
            float x=u, z=v;
            for (int step=0; step<5; step++) {
                float r=(float)Math.hypot(x,z);
                float warp=.12f*r*(1-r);
                float nextX=u-warp*(float)Math.sin(z*6+seed);
                z=v-warp*(float)Math.sin(x*6+seed);
                x=nextX;
            }
            if (flip) x=-x;
            float start=site.arrival*(.64f/255f)+.04f+.083f*random.nextFloat();
            sparks[i]=new Spark(radius*(cos*x+sin*z),radius*(cos*z-sin*x),start,
                    Math.min(.98f-start,.29f+.23f*random.nextFloat()),.18f+.53f*random.nextFloat(),
                    6.283f*random.nextFloat(),.036f+.043f*random.nextFloat());
        }
    }

    void emit(BufferBuilder buf, Camera camera, float x, float y, float z, float progress) {
        right.set(1,0,0).rotate(camera.rotation());
        up.set(0,1,0).rotate(camera.rotation());
        for (Spark spark : sparks) {
            float t=(progress-spark.start)/spark.lifetime;
            if (t<=0 || t>=1) continue;
            float phase=spark.phase+t*4;
            float drift=t*.115f;
            float cx=x+spark.x+drift*(float)Math.cos(phase);
            float cz=z+spark.z+drift*(float)Math.sin(phase);
            float cy=y+.012f+spark.height*t*(1.45f-.45f*t);
            float glint=(float)Math.pow(.5+.5*Math.cos(t*10+spark.phase),5);
            float fade=Math.min(1,t*8)*(1-t*t);
            float size=spark.size*(.69f+.65f*glint);
            int color=(Math.round(255*fade*(.58f+.42f*glint))<<24)|0xffffff;
            corner(buf,cx,cy,cz,-1,-1,size,color);
            corner(buf,cx,cy,cz,-1, 1,size,color);
            corner(buf,cx,cy,cz, 1, 1,size,color);
            corner(buf,cx,cy,cz, 1,-1,size,color);
        }
    }

    private void corner(BufferBuilder buf,float x,float y,float z,int u,int v,float size,int color) {
        // U in [2,4] selects the glint in the same draw as the ground quad.
        buf.addVertex(x+size*(u*right.x+v*up.x),y+size*(u*right.y+v*up.y),z+size*(u*right.z+v*up.z))
                .setUv(3+u,v).setColor(color);
    }
}
