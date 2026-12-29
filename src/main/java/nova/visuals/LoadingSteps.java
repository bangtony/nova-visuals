package nova.visuals;

import net.minecraft.util.thread.BlockableEventLoop;

/**
 * While its loading screen is there, the game works through everything that has arrived before it draws the next frame, and
 * that takes up to a second. Here it draws in between. These places are connected before the others, because the game loads
 * right after its start. Without a loading screen each of them is one look at a field.
 */
final class LoadingSteps {
    private LoadingSteps() {}

    /** A frame does a part of the work and leaves the rest to the next one. */
    @Patch(in="net.minecraft.util.thread.BlockableEventLoop",method="runAllTasks")
    static boolean work(BlockableEventLoop<?> loop) { return Loading.active!=null && Loading.work(loop); }

    // Single parts that are longer than a frame.
    /** Once for each letter of each font. */
    @Patch(in="net.minecraft.client.gui.font.FontSet",method="lambda$selectProviders$0",maybe=true)
    static void letters() { if(Loading.active!=null) Loading.often(); }
    @Patch(in="net.minecraft.client.gui.font.FontSet",method="selectProviders",maybe=true)
    static void fonts() { if(Loading.active!=null) Loading.pulse(); }
    @Patch(in="net.minecraft.client.renderer.texture.TextureAtlas",method="upload",maybe=true)
    static void atlases() { if(Loading.active!=null) Loading.pulse(); }
    @Patch(in="net.minecraft.client.renderer.texture.SpriteContents",method="createAnimationState",maybe=true)
    static void sprites() { if(Loading.active!=null) Loading.pulse(); }
    @Patch(in="net.minecraft.client.renderer.texture.SpriteContents",method="uploadFirstFrame",maybe=true)
    static void pictures() { if(Loading.active!=null) Loading.pulse(); }
    /** The first time every kind of entity brings its classes. */
    @Patch(in="net.minecraft.client.renderer.entity.EntityRenderers",method="register",maybe=true)
    static void kinds() { if(Loading.active!=null) Loading.pulse(); }
    @Patch(in="net.minecraft.client.renderer.entity.EntityRenderers",method="lambda$createEntityRenderers$0",maybe=true)
    static void entities() { if(Loading.active!=null) Loading.pulse(); }
    @Patch(in="net.minecraft.client.sounds.SoundEngine",method="loadLibrary",maybe=true)
    static void sounds() { if(Loading.active!=null) Loading.pulse(); }
}
