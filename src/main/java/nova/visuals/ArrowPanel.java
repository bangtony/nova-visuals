package nova.visuals;

import java.util.Locale;
import java.util.Properties;

/** Local coordinates in the First Person settings window. */
final class ArrowPanel {
    enum Shape {
        HALO("Halo"), PULSE("Pulse"), SHARD("Shard");
        final String label;
        Shape(String label) { this.label=label; }
    }
    enum Param {
        SIZE("Arrow size",50,200), RADIUS("Orbit radius",40,150), FOLLOW("Follow speed",25,300),
        NEAR("Min distance",0,16,0), FAR("Max distance",1,257,257),
        GLOW_RADIUS("Glow radius",0,250), EXPOSURE("Exposure",0,300);
        final String label,key;
        final int min,max,initial;
        int value;
        Param(String label,int min,int max) { this(label,min,max,100); }
        Param(String label,int min,int max,int initial) {
            this.initial=value=initial;
            this.label=label;
            this.min=min;
            this.max=max;
            key="playerArrows."+name().toLowerCase(Locale.ROOT);
        }
        boolean set(int next) {
            int old=value;
            value=Math.clamp(next,min,max);
            return value!=old;
        }
        boolean edit(int next) {
            if (!set(next)) return false;
            if (this==NEAR && value>=FAR.value) FAR.set(value+1);
            if (this==FAR && value<=NEAR.value) NEAR.set(value-1);
            return true;
        }
        String display() {
            if (this==NEAR) return value==0?"Off":value+" m";
            if (this==FAR) return value==max?"All":value+" m";
            return this==EXPOSURE?String.format(Locale.ROOT,"%.2f×",value/100.0):value+"%";
        }
    }

    static final Shape[] SHAPES=Shape.values();
    static final Param[] PARAMS=Param.values();
    static final int HEIGHT=892, TOP=114, TILE_W=224, TILE_H=180, COLOR_Y=350;
    static final int STYLE=5000, TRACK=5010, LESS=5020, MORE=5030;
    static final int GOLD=0xffeb36;
    static Shape shape=Shape.HALO;
    static int custom=GOLD;
    static boolean enabled,volume=true;
    static boolean effective() { return enabled && !ServerPolicy.current().blocks(TrackerDialog.Widget.ARROWS); }

    static int center(int i) { return 144+236*i; }
    static int rowY(int i) { return 440+65*i+(i>=Param.GLOW_RADIUS.ordinal()?16:0); }
    static int color(int accent) { return custom<0?accent:custom; }

    static void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty("playerArrows"));
        volume=Boolean.parseBoolean(p.getProperty("playerArrows.volume","true"));
        try { shape=Shape.valueOf(p.getProperty("playerArrows.shape","HALO")); }
        catch (IllegalArgumentException e) { shape=Shape.HALO; }
        try { custom=Math.clamp(Integer.parseInt(p.getProperty("playerArrows.color")),-1,0xffffff); }
        catch (NumberFormatException e) { custom=GOLD; }
        for (var param:PARAMS) {
            try { param.set(Integer.parseInt(p.getProperty(param.key))); }
            catch (NumberFormatException e) { param.set(param.initial); }
        }
        if (Param.NEAR.value>=Param.FAR.value) Param.NEAR.set(Param.FAR.value-1);
    }
    static void save(Properties p) {
        p.setProperty("playerArrows",Boolean.toString(enabled));
        p.setProperty("playerArrows.volume",Boolean.toString(volume));
        p.setProperty("playerArrows.shape",shape.name());
        p.setProperty("playerArrows.color",Integer.toString(custom));
        for (var param:PARAMS) p.setProperty(param.key,Integer.toString(param.value));
    }

    static int hit(double x,double y) {
        if (y>=TOP && y<TOP+TILE_H)
            for (int i=0;i<SHAPES.length;i++) if (Math.abs(x-center(i))<=TILE_W/2) return STYLE+i;
        if (Math.abs(y-COLOR_Y)<=32) {
            if (x>=32 && x<=372) return TrackerDialog.ACCENT;
            if (x>=388 && x<=728) return TrackerDialog.COLOR;
        }
        for (int i=0;i<PARAMS.length;i++) {
            if (Math.abs(y-rowY(i))>29) continue;
            if (Math.abs(x-AuroraPanel.MINUS)<=20) return LESS+i;
            if (Math.abs(x-AuroraPanel.PLUS)<=20) return MORE+i;
            if (x>=AuroraPanel.START-18 && x<=AuroraPanel.END+18) return TRACK+i;
        }
        return -1;
    }
    static boolean track(int id) { return id>=TRACK && id<TRACK+PARAMS.length; }
    static boolean adjust(int id,int delta) {
        int i=id>=MORE?id-MORE:id>=LESS?id-LESS:id-TRACK;
        if (i<0 || i>=PARAMS.length) return false;
        var param=PARAMS[i];
        int step=param==Param.NEAR || param==Param.FAR?1:5;
        return param.edit(param.value+delta*step);
    }
    static boolean drag(int id,double x) {
        var param=PARAMS[id-TRACK];
        double t=Math.clamp((x-AuroraPanel.START)/(AuroraPanel.END-AuroraPanel.START),0.,1.);
        return param.edit(param.min+(int)Math.round((param.max-param.min)*t));
    }
    private ArrowPanel() {}
}
