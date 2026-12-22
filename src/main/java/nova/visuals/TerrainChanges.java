package nova.visuals;

import java.util.concurrent.atomic.AtomicIntegerArray;

/** Revision counters for the local map and fog. Distant coordinate collisions
 * only cause an extra refresh. No chunk references survive a world change. */
public final class TerrainChanges {
    private static final AtomicIntegerArray revisions=new AtomicIntegerArray(64*64);
    private TerrainChanges() {}
    private static int index(int x,int z) { return (x&63)+((z&63)<<6); }
    public static void changed(int x,int z) { revisions.incrementAndGet(index(x,z)); }
    static int revision(int x,int z) { return revisions.get(index(x,z)); }

    // Terrain samples a four-block apron for shadows and edge lighting.
    static int neighborhood(int x,int z) {
        int total=0;
        for(int j=z-1;j<=z+1;j++) for(int i=x-1;i<=x+1;i++) total+=revision(i,j);
        return total;
    }
}
