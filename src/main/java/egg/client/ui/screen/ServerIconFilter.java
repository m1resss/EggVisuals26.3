package egg.client.ui.screen;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

final class ServerIconFilter {
    static BufferedImage scale(int[] argb, int size, int side, boolean logo) {
        var input = new BufferedImage(size,size,BufferedImage.TYPE_INT_ARGB_PRE);
        input.setRGB(0,0,size,size,argb,0,size);
        var scaled = new BufferedImage(side,side,BufferedImage.TYPE_INT_ARGB_PRE);
        var g = scaled.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(input,0,0,side,side,null);
        } finally { g.dispose(); }
        if (!logo) return scaled;
        int errors=0, solid=0, color=0, different=0;
        for(int y=0;y<size;y++) for(int x=0;x<size;x++) {
            int c=argb[y*size+x];
            boolean opaque=(c>>>24)>=128;
            if(opaque != (Math.hypot(x+.5-size*.5,y+.5-size*.5)<size*.5)) errors++;
            if((c>>>24)>245) {
                if(solid++==0) color=c;
                if(Math.abs((c&255)-(color&255))>10 || Math.abs(((c>>8)&255)-((color>>8)&255))>10
                        || Math.abs(((c>>16)&255)-((color>>16)&255))>10) different++;
            }
        }
        boolean round=errors<size*.85;
        boolean flat=solid>20 && different==0;
        int[] pixels=scaled.getRGB(0,0,side,side,null,0,side);
        int[] result=new int[pixels.length];
        int step=Math.max(1,side/size/2);
        for(int y=0;y<side;y++) for(int x=0;x<side;x++) {
            int i=y*side+x, c=pixels[i], a=c>>>24;
            int l=pixels[i-Math.min(step,x)], r=pixels[i+Math.min(step,side-1-x)];
            int u=pixels[i-Math.min(step,y)*side], d=pixels[i+Math.min(step,side-1-y)*side];
            if(round) {
                // Use a continuous outer radius only when the source alpha already describes a disc.
                double distance=Math.hypot(x+.5-side*.5,y+.5-side*.5);
                if(distance>side*.5-1.6*side/size) {
                    if(a<210) {
                        double ratio=(side*.5-1.6*side/size)/distance;
                        c=pixels[(int)((y+.5-side*.5)*ratio+side*.5)*side+(int)((x+.5-side*.5)*ratio+side*.5)];
                    }
                    a=clamp((int)((side*.5+.65-distance)*196));
                }
            } else if(a!=255) {
                float average=((l>>>24)+(r>>>24)+(u>>>24)+(d>>>24))*.25f;
                a=clamp(Math.round(128+((.48f*a+.52f*average)-128)*(flat?3.5f:2.1f)));
            }
            if(a==0) continue;
            if(flat) c=color;
            else if((l>>>24)>245 && (r>>>24)>245 && (u>>>24)>245 && (d>>>24)>245) {
                int delta=Math.clamp(Math.round((luma(c)-.25f*(luma(l)+luma(r)+luma(u)+luma(d)))*.65f),-16,16);
                c=clamp(((c>>16)&255)+delta)<<16 | clamp(((c>>8)&255)+delta)<<8 | clamp((c&255)+delta);
            }
            result[i]=(a<<24)|(c&0xffffff);
        }
        scaled.setRGB(0,0,side,side,result,0,side);
        return scaled;
    }

    private static int clamp(int value) { return Math.clamp(value,0,255); }
    private static int luma(int c) { return (54*((c>>16)&255)+183*((c>>8)&255)+19*(c&255))>>8; }
}
