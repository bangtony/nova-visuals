package nova.visuals;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** Where a place of the world is on the HUD of this very frame. Main thread. */
final class HudSpace {
    static final class Spot {
        /** On the HUD. Not known for a place that is not shown. */
        float x,y;
        double far;
        /** How deep it is in the picture, and how many pixels of the HUD a block has there. */
        float depth,block;
    }
    private static final Matrix4f drawn=new Matrix4f(),clip=new Matrix4f(),bob=new Matrix4f();
    private static final Vector4f point=new Vector4f();
    private static double eyeX,eyeY,eyeZ;
    private static int width,height;
    private static float focal;
    private static boolean known;

    private HudSpace() {}

    private static boolean wanted() { return NameTagHud.effective() || TargetCard.inWorld() || Panels.labels(); }
    static void projection(Matrix4f matrix) { if (wanted()) drawn.set(matrix); }
    static void capture(LevelRenderState state) {
        known=wanted();
        // The bobbing alone. It is added while the world is drawn, after the HUD of the same frame.
        if (known) state.cameraRenderState.projectionMatrix.invert(bob).mul(drawn);
    }

    /** False while the camera is not known yet. */
    static boolean begin(int w,int h) {
        // With the camera of the previous frame everything would trail behind on every turn.
        var camera=Minecraft.getInstance().gameRenderer.gameRenderState().levelRenderState.cameraRenderState;
        if (!known || !camera.initialized) return false;
        clip.set(camera.projectionMatrix).mul(bob).mul(camera.viewRotationMatrix);
        eyeX=camera.pos.x;
        eyeY=camera.pos.y;
        eyeZ=camera.pos.z;
        focal=camera.projectionMatrix.m11()*h*.5f;
        width=w;
        height=h;
        return true;
    }
    /** False when the place is not on the screen. 1 is the edge of the screen. */
    static boolean at(double x,double y,double z,float edge,Spot out) {
        double dx=x-eyeX,dy=y-eyeY,dz=z-eyeZ;
        out.far=Math.sqrt(dx*dx+dy*dy+dz*dz);
        point.set((float)dx,(float)dy,(float)dz,1).mul(clip);
        if (point.w<=.08f) return false;
        out.depth=point.w;
        out.block=focal/point.w;
        float across=point.x/point.w,up=point.y/point.w;
        out.x=(across*.5f+.5f)*width;
        out.y=(.5f-up*.5f)*height;
        return Math.abs(across)<=edge && Math.abs(up)<=edge;
    }
}
