package nova.visuals;

import org.joml.Matrix3x2f;

/** Checks the glass transform in framebuffer pixels, without launching Minecraft. */
public final class ScoreboardCornersTest {
    public static void main(String[] args) {
        int cases=0,clipped=0;
        for (int scale=1;scale<=8;scale++) {
            for (int pixels=320*scale;pixels<=4096;pixels++) {
                int gui=(pixels+scale-1)/scale;
                for (int pad=0;pad<=10;pad++) {
                    int left=gui-91-pad;
                    int width=91+pad-(pad==0?1:0);
                    var place=new Matrix3x2f().translation(left,54);
                    int right=(left+width)*scale;
                    if (right>pixels) clipped++;
                    TrackerGlass.fitSidebar(place,width,scale,pixels);
                    float edge=(place.m20()+width*place.m00())*scale;
                    if (Math.abs(edge-Math.min(pixels,right))>.001f || place.m20()!=left ||
                            place.m21()!=54 || place.m11()!=1 || (right<=pixels && place.m00()!=1))
                        throw new AssertionError("width="+pixels+" scale="+scale+" pad="+pad+" edge="+edge);
                    cases++;
                }
            }
        }
        System.out.println("PASS "+cases+" sidebar layouts, clipped before "+clipped+", after 0");
    }
}
