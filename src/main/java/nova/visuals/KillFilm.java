package nova.visuals;

import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.world.entity.player.PlayerSkin;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

/**
 * A kill effect that is a film: it takes over both players and the camera. This is how the arena of the Studio plays it, see KillDuel and KillStage.
 * The victim stands at the zero of the arena, blocks are the unit.
 */
interface KillFilm {
    /** Somebody new stands at the zero and waits. The player will come from there. */
    void arenaBegin(Vector3f from,float facing,PlayerSkin foe);
    /** The clock runs only while somebody dies. */
    void arenaAdvance(double dt,boolean runs);
    double arenaTime();
    /** Seconds since the moment that kills. Below 0 before it. */
    double arenaAge();
    boolean arenaOver();
    /** How much the copy of the film has taken the place of the player. */
    double arenaTaken();
    /** Whether the window has changed something that belongs to the whole scene. */
    boolean arenaStale();
    /** Where the film looks from and to, and how much of the picture belongs to it. */
    float arenaCamera(Vector3f from,Vector3f to);
    float arenaFov();
    /** Outside of a render pass. The clip leads from the arena to the picture and the shade to its shadows, here is how much of the victim is there. */
    void arenaPrepare(Matrix4f clip,Matrix4fc camera,Vector3f eye,Matrix4f shade,Vector3f sun,int place,float taken,float here,float wide);
    void arenaCast(RenderPass pass);
    /** Into the arena, before its light. */
    void arenaDraw(GpuTextureView picture,GpuTextureView depth);
    /** Over the finished picture. */
    void arenaCover(GpuTextureView picture,GpuTextureView depth,int width,int height);
    void arenaClose();
    /** The colors that the arena takes over. */
    int arenaColor(int stop);
    /** Somebody has asked for it once more, and now it may be heard as well. */
    default void arenaHeard() {}
}
