package nova.visuals;

import java.lang.reflect.Field;
import java.util.Properties;
import net.minecraft.client.Minecraft;

/** Targeted headless test: the edges of two attached widgets stay together while one of them unfolds or gets another size. */
public final class WidgetSeamTest {
    private static final int W=1920,H=1009;
    private static Object card;
    private static double gap,left;

    private static Field field(Class<?> type,String name) throws Exception {
        for (;type!=null;type=type.getSuperclass()) try {
            var f=type.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (NoSuchFieldException e) { /* In the class above. */ }
        throw new NoSuchFieldException(name);
    }
    private static sun.misc.Unsafe unsafe;
    private static void put(Object owner,String name,Object value) throws Exception {
        unsafe.putObject(owner,unsafe.objectFieldOffset(field(owner.getClass(),name)),value);
    }
    /** Only what the places of the widgets ask for: a window and no open screen. */
    private static void game() throws Exception {
        unsafe=(sun.misc.Unsafe)field(sun.misc.Unsafe.class,"theUnsafe").get(null);
        var game=(Minecraft)unsafe.allocateInstance(Minecraft.class);
        put(game,"gui",unsafe.allocateInstance(field(Minecraft.class,"gui").getType()));
        put(game,"gameDirectory",java.nio.file.Files.createTempDirectory("nova-seam").toFile());
        var window=unsafe.allocateInstance(field(Minecraft.class,"window").getType());
        field(window.getClass(),"guiScale").setInt(window,1);
        put(game,"window",window);
        var instance=field(Minecraft.class,"instance");
        unsafe.putObject(unsafe.staticFieldBase(instance),unsafe.staticFieldOffset(instance),game);
    }
    private static Glide glide(String name) throws Exception { return (Glide)field(card.getClass(),name).get(card); }

    /** One frame, in the order of the game: the size of the card, the places, the drawing. */
    private static void frame(double open,double dt,boolean measure) throws Exception {
        glide("shown").set(1);
        glide("open").go(open,dt,13);
        float e=(float)Math.clamp(glide("open").at,0,1);
        glide("side").go(HudLinks.grows("media",1),dt,14);
        field(card.getClass(),"width").setFloat(card,250+(372-250)*e);
        field(card.getClass(),"height").setFloat(card,44+(116-44)*e);
        HudLinks.follow(W,H);
        if (!measure) return;
        HudPiece map=HudPiece.MAP,media=HudPiece.MEDIA;
        gap=Math.max(gap,Math.abs(media.y(W,H)-media.high(W,H)*.5-map.y(W,H)-map.high(W,H)*.5));
        left=Math.max(left,Math.abs(media.x(W,H)-media.wide(W,H)*.5-map.x(W,H)+map.wide(W,H)*.5));
    }
    private static void done(String name) {
        System.out.printf(java.util.Locale.ROOT,"%-34s seam %.3f, side %.3f px%n",name,gap,left);
        if (gap>.1 || left>.1) throw new AssertionError(name+": the widgets part");
        gap=left=0;
    }

    public static void main(String[] args) throws Exception {
        game();
        Minimap.enabled=MediaHud.enabled=true;
        Minimap.size(87);
        Minimap.position(.06506,.13818);
        // Without its pictures, which need the graphics card.
        card=unsafe.allocateInstance(Class.forName("nova.visuals.MediaHud$Card"));
        for (var name:new String[]{"shown","open","side","wide"}) put(card,name,new Glide());
        field(MediaHud.class,"live").set(null,card);
        var values=new Properties();
        values.setProperty("attach.media","minimap,BELOW,START,0.0");
        HudLinks.load(values);
        glide("shown").set(1);
        glide("side").set(1);
        for (int i=0;i<3;i++) { frame(0,.002,false); Thread.sleep(2); }
        for (int ms:new int[]{2,16,33}) {
            for (double t=0;t<.7;t+=ms*1e-3) { frame(1,ms*1e-3,true); Thread.sleep(ms); }
            done("chat opens, "+ms+" ms a frame");
            for (double t=0;t<.7;t+=ms*1e-3) { frame(0,ms*1e-3,true); Thread.sleep(ms); }
            done("chat closes, "+ms+" ms a frame");
        }
        for (int open=0;open<2;open++) {
            for (int i=0;i<60;i++) { frame(open,.016,false); Thread.sleep(1); }
            for (int size=50;size<=200;size+=5) { MediaHud.size(size); for (int i=0;i<4;i++) { frame(open,.002,true); Thread.sleep(2); } }
            done("player 50-200%, "+(open==0?"small":"unfolded"));
            for (int size:new int[]{50,200,75,145}) { MediaHud.size(size); for (int i=0;i<6;i++) { frame(open,.002,true); Thread.sleep(2); } }
            done("player jumps, "+(open==0?"small":"unfolded"));
            MediaHud.size(100);
            for (int size:new int[]{100,150,200,50,87}) { Minimap.size(size); for (int i=0;i<6;i++) { frame(open,.002,true); Thread.sleep(2); } }
            done("map 50-200%, "+(open==0?"small":"unfolded"));
        }
        System.out.println("WidgetSeamTest PASSED");
    }
}
