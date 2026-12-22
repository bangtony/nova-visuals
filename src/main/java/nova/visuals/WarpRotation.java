package nova.visuals;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/** Inverse mapping from the latest camera's screen to the already rendered world. */
final class WarpRotation {
    private final Matrix3f lens=new Matrix3f(), inverse=new Matrix3f();
    final Matrix4f transform=new Matrix4f();

    boolean update(Matrix4fc projection,float pitch,double dx,double dy,double sensitivity,
                   boolean invertX,boolean invertY) {
        if ((dx==0 && dy==0) || !Double.isFinite(dx) || !Double.isFinite(dy)
                || !(sensitivity>=0 && sensitivity<=1) || !(Math.abs(pitch)<=90)) return false;
        // MouseHandler.turnPlayer, then Entity.turn. Respect the vertical stop.
        double s=sensitivity*.6f+.2f;
        double degrees=s*s*s*8*.15;
        double yaw=dx*(invertX?-degrees:degrees);
        double tilt=Math.clamp(pitch+dy*(invertY?-degrees:degrees),-90.,90.)-pitch;
        double length=Math.hypot(yaw,tilt);
        if (!(length>0) || !Double.isFinite(length)) return false;
        // Bound the entire turn, preserving diagonal direction even on fast flicks.
        double radians=Math.toRadians(Math.min(1.,1.5/length));
        float oldPitch=(float)Math.toRadians(pitch);
        // Project directions (w=0) using the actual world projection including view bob.
        // Only clip x, y and w matter. Rotation about the eye is independent of depth.
        lens.set(projection.m00(),projection.m01(),projection.m03(),
                 projection.m10(),projection.m11(),projection.m13(),
                 projection.m20(),projection.m21(),projection.m23());
        if (!(Math.abs(lens.determinant())>1e-6f)) return false;
        lens.invert(inverse);
        // Camera rotation is Ry(pi-yaw) Rx(-pitch). Absolute yaw cancels out.
        lens.rotateX(oldPitch).rotateY((float)(-yaw*radians))
            .rotateX(-oldPitch-(float)(tilt*radians)).mul(inverse);
        transform.set(lens);
        return transform.isFinite();
    }
}
