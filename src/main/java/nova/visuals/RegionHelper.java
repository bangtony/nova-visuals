package nova.visuals;

import com.mojang.blaze3d.pipeline.RenderTarget;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.network.chat.Component;

/** Reads the corners of a region from the answer of the server and draws its borders in the world. */
final class RegionHelper extends Panel {
    private static final String CORNER="\\(?\\s*(-?\\d{1,8})\\s*[,;\\s]\\s*(-?\\d{1,8})\\s*[,;\\s]\\s*(-?\\d{1,8})\\s*\\)?";
    /** Bounds: (1, 2, 3) -> (4, 5, 6), in any language. */
    private static final Pattern BOTH=Pattern.compile("\\(\\s*(-?\\d{1,8})\\s*[,;\\s]\\s*(-?\\d{1,8})\\s*[,;\\s]\\s*(-?\\d{1,8})\\s*\\)[^()\\d]{0,24}\\(\\s*(-?\\d{1,8})\\s*[,;\\s]\\s*(-?\\d{1,8})\\s*[,;\\s]\\s*(-?\\d{1,8})\\s*\\)"),
            ONE=Pattern.compile("(?iu)(min|max|\u043c\u0438\u043d|\u043c\u0456\u043d|\u043c\u0430\u043a\u0441)[^\\d(-]{0,24}"+CORNER);
    /** Larger ones are not regions of players. */
    private static final int MOST=4000;
    private static final double FADE=.35;

    private final Slider lasts=add(Helper.time("time","Shown for",10,600,60,10));
    private final Slider opacity=add(new Slider("opacity","Opacity","%",10,80,35,5));
    private final Tint tint=add(new Tint("color"));
    private final Text command=add(new Text("text","/rg info","/rg info",200,new Key("key","",0)));
    private final ZoneOverlay.Layer layer=new ZoneOverlay.Layer("Nova region");
    private final Helper.Pause shown=new Helper.Pause();

    /** Both corners are blocks that still belong to it. */
    private record Box(int x0,int y0,int z0,int x1,int y1,int z1) {
        static Box of(int[] a,int[] b) {
            return new Box(Math.min(a[0],b[0]),Math.min(a[1],b[1]),Math.min(a[2],b[2]),Math.max(a[0],b[0]),Math.max(a[1],b[1]),Math.max(a[2],b[2]));
        }
        boolean fits() { return (long)x1-x0<MOST && (long)z1-z0<MOST && Math.max(Math.abs((long)x0),Math.abs((long)z0))<30_000_000; }
    }
    private Box box;
    private int[] low;
    private float part;
    private long last;

    RegionHelper() {
        super("region_helper","Region Helper",MenuIcon.REGION,
                "Draw the borders of a region in the world after the server has told them, for example with /rg info.",
                "region border worldguard rg info регіон межі регион границы приват ргинфо");
    }
    @Override void switched() { closed(); }
    @Override void closed() {
        shown.stop();
        layer.close();
        box=null;
        low=null;
        part=0;
        last=0;
    }
    @Override void pressed(Key key) { Helper.send(command.value); }

    @Override void message(Component text) {
        String line=text.getString();
        var both=BOTH.matcher(line);
        if (both.find()) {
            found(Box.of(numbers(both,1),numbers(both,4)));
            return;
        }
        // Some servers write the two corners into two lines.
        var one=ONE.matcher(line);
        while (one.find()) {
            char second=Character.toLowerCase(one.group(1).charAt(1));
            var corner=numbers(one,2);
            if (second=='a' || second=='\u0430') {
                if (low!=null) found(Box.of(low,corner));
                low=null;
            } else low=corner;
        }
    }
    private static int[] numbers(Matcher m,int from) {
        return new int[]{Integer.parseInt(m.group(from)),Integer.parseInt(m.group(from+1)),Integer.parseInt(m.group(from+2))};
    }
    private void found(Box next) {
        if (!next.fits()) return;
        box=next;
        shown.begin(lasts.value);
    }

    private record Wanted(Box box,int rgb,int opacity) {}
    @Override void draw(LevelRenderState state,RenderTarget target) {
        if (box==null) return;
        long now=System.nanoTime();
        double dt=last==0?0:Math.clamp((now-last)*1e-9,0.,.1);
        last=now;
        part=HudText.toward(part,!shown.over(),dt,FADE,FADE);
        if (part==0 && shown.over()) {
            closed();
            return;
        }
        var key=new Wanted(box,tint.rgb(),opacity.value);
        layer.request(key,now,()->{
            var out=new ZoneOverlay.Builder();
            var b=key.box;
            emit(out,0,0,0,b.x1-b.x0+1,b.y1-b.y0+1,b.z1-b.z0+1,key.rgb,key.opacity);
            return out.build(0,0,0);
        });
        layer.draw(state,target,box.x0,box.y0,box.z0,HudText.smooth(part));
    }
    /** The faces, in the world and on the stage of the window. */
    static void emit(ZoneOverlay.Builder out,float x0,float y0,float z0,float x1,float y1,float z1,int rgb,int opacity) {
        // A little outside of the blocks, so that a wall at the border does not flicker.
        final float gap=.01f;
        float strong=opacity*.01f;
        out.box(x0-gap,y0-gap,z0-gap,x1+gap,y1+gap,z1+gap,rgb,new ZoneOverlay.Look(strong*.42f,Math.min(.95f,strong+.45f),.07f,.75f));
    }

    @Override MiniWorld.Scene scene() { return MiniWorld.Scene.REGION; }
    int rgb() { return tint.rgb(); }
    int strength() { return opacity.value; }
}
