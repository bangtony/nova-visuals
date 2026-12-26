package nova.visuals;

/**
 * What a player wears, with all colors already chosen: the own cosmetics from the Studio, or those of a friend. What is null is not
 * worn. It never changes, so every thread may read it. Friends get it as one short line of numbers.
 */
record Outfit(Wing wing,Cape cape,Aura aura,Trail trail,Pulse pulse) {
    static final Outfit NOTHING=new Outfit(null,null,null,null,null);
    /** More than the longest line that pack makes. The service has the same limit. */
    static final int LIMIT=700;

    /** The four colors: next to the body, the edge, and for demonic wings the middle of the skin and the bones. */
    record Wing(int style,boolean rainbow,int body,int edge,int middle,int bone,int size,int speed,int swing,int shine,int glow) {
        static Wing own() { return own(Wings.style); }
        static Wing own(int style) {
            boolean demonic=style==Wings.DEMONIC;
            return new Wing(style,Wings.mode==Wings.RGB,demonic?Wings.skin(0):Wings.feather(0),demonic?Wings.skin(2):Wings.feather(1),
                    demonic?Wings.skin(1):0,demonic?Wings.skin(3):0,Wings.Param.SIZE.value,Wings.Param.SPEED.value,Wings.Param.SWING.value,
                    Wings.Param.SHINE.value,Wings.Param.GLOW.value);
        }
        boolean demonic() { return style==Wings.DEMONIC; }
        /** The light that glowing wings throw: 0 next to the body, 1 at the tips. */
        int lamp(int stop,double hue) {
            if (rainbow) return java.awt.Color.HSBtoRGB((float)(hue-.12-.2*stop),.78f,1)&0xffffff;
            return stop==1?edge:demonic()?middle:body;
        }
    }
    record Cape(int style,boolean rainbow,int base,int main,int bright,boolean physics,int size,int wind,int flutter,int inertia,int shine,int glow,long art) {
        static Cape own() { return own(Capes.style); }
        static Cape own(int style) {
            if (style==Capes.OWN) return new Cape(style,false,Capes.tone(0),Capes.tone(1),Capes.tone(2),Capes.physics,Capes.Param.SIZE.value,
                    Capes.Param.WIND.value,Capes.Param.FLUTTER.value,Capes.Param.INERTIA.value,Capes.Param.SHINE.value,Capes.Param.GLOW.value,Capes.art);
            return new Cape(style,Capes.mode==Capes.RGB,Capes.shade(0),Capes.shade(1),Capes.shade(2),Capes.physics,Capes.Param.SIZE.value,
                    Capes.Param.WIND.value,Capes.Param.FLUTTER.value,Capes.Param.INERTIA.value,Capes.Param.SHINE.value,Capes.Param.GLOW.value,0);
        }
    }
    record Aura(int style,int core,int edge,int radius,int speed,int opacity,int glow,int light) {
        static Aura own(int style) {
            return new Aura(style,Auras.swatch(style,0),Auras.swatch(style,1),Auras.Param.RADIUS.value,Auras.Param.SPEED.value,
                    Auras.Param.OPACITY.value,Auras.Param.GLOW.value,Auras.Param.LIGHT.value);
        }
        int lamp(int stop) { return Auras.light(style,core,edge,stop); }
        /** How much of its light falls on the player. */
        float shine() { return light*.01f*opacity*.01f*.55f; }
    }
    /** The length is a time in milliseconds. */
    record Trail(int style,int start,int end,boolean rainbow,int length,int width,int height,int opacity,int glow,int speed,int twist,int density) {
        static Trail own() { return own(Trails.style); }
        static Trail own(int style) {
            return new Trail(style,Trails.startColor,Trails.end(),Trails.rainbow,Trails.Param.LENGTH.get(),Trails.Param.WIDTH.get(),
                    Trails.Param.HEIGHT.get(),Trails.Param.OPACITY.get(),Trails.Param.GLOW.get(),Trails.Param.SPEED.get(),Trails.Param.TWIST.get(),
                    Trails.Param.DENSITY.get());
        }
    }
    record Pulse(int style,int core,int edge,int radius,int speed,int waves,int width,int glow,int opacity,boolean landing) {
        static Pulse own(int style) {
            return new Pulse(style,JumpPulse.swatch(style,0),JumpPulse.swatch(style,1),JumpPulse.Param.RADIUS.value,JumpPulse.Param.SPEED.value,
                    JumpPulse.Param.WAVES.value,JumpPulse.Param.WIDTH.value,JumpPulse.Param.GLOW.value,JumpPulse.Param.OPACITY.value,JumpPulse.landing);
        }
        /** Blocks per second of the wave, and one traversal per crest with the same stagger as the shader. */
        float pace() { return speed*.01f; }
        float duration() { return 1f+(waves-1)*.24f; }
    }

    /** What is on in the Studio right now. Something that cannot be seen is not worn. */
    static Outfit own() {
        return new Outfit(Wings.enabled?Wing.own():null,Capes.enabled?Cape.own():null,
                Auras.enabled && Auras.Param.OPACITY.value>0?Aura.own(Auras.style):null,
                Trails.enabled && Trails.Param.OPACITY.get()>0?Trail.own():null,
                JumpPulse.enabled && JumpPulse.Param.OPACITY.value>0?Pulse.own(JumpPulse.style):null);
    }
    /** The same without a picture that the service does not have yet. */
    Outfit sent(long kept) { return cape==null || cape.style!=Capes.OWN || cape.art!=0 && cape.art==kept?this:new Outfit(wing,null,aura,trail,pulse); }
    /** What strangers see. */
    Outfit onlyCape() { return new Outfit(null,cape,null,null,null); }
    boolean empty() { return wing==null && cape==null && aura==null && trail==null && pulse==null; }

    // ---- The line for friends ----
    private static void part(StringBuilder out,char name,int... values) {
        if (!out.isEmpty()) out.append(';');
        out.append(name);
        for (int i=0;i<values.length;i++) {
            if (i>0) out.append(',');
            out.append(values[i]);
        }
    }
    private static int bit(boolean value) { return value?1:0; }
    String pack() {
        var out=new StringBuilder();
        if (wing!=null) part(out,'w',wing.style,bit(wing.rainbow),wing.body,wing.edge,wing.middle,wing.bone,wing.size,wing.speed,wing.swing,wing.shine,wing.glow);
        if (cape!=null) {
            part(out,'c',cape.style,bit(cape.rainbow),cape.base,cape.main,cape.bright,bit(cape.physics),cape.size,cape.wind,cape.flutter,cape.inertia,cape.shine,cape.glow);
            // The name of the picture in two halves. Every number of the line is an int.
            if (cape.art!=0) out.append(',').append(cape.art>>>31).append(',').append(cape.art&0x7fffffff);
        }
        if (aura!=null) part(out,'a',aura.style,aura.core,aura.edge,aura.radius,aura.speed,aura.opacity,aura.glow,aura.light);
        if (trail!=null) part(out,'t',trail.style,trail.start,trail.end,bit(trail.rainbow),trail.length,trail.width,trail.height,trail.opacity,trail.glow,trail.speed,trail.twist,trail.density);
        if (pulse!=null) part(out,'j',pulse.style,pulse.core,pulse.edge,pulse.radius,pulse.speed,pulse.waves,pulse.width,pulse.glow,pulse.opacity,bit(pulse.landing));
        return out.toString();
    }

    /** The numbers of one part. Somebody else has written them, so nothing leaves the limits that the sliders have. */
    private static final class Numbers {
        private final String[] all;
        private int next;
        Numbers(String line) { all=line.split(",",24); }
        int take(int min,int max,int fallback) {
            if (next>=all.length) return fallback;
            try { return Math.clamp(Integer.parseInt(all[next++]),min,max); }
            catch (NumberFormatException e) { return fallback; }
        }
        int color() { return take(0,0xffffff,0xffffff); }
        long art() { return (long)take(0,Integer.MAX_VALUE,0)<<31|take(0,Integer.MAX_VALUE,0); }
        boolean flag() { return take(0,1,0)==1; }
        int of(Wings.Param p) { return take(p.min,p.max,p.initial); }
        int of(Capes.Param p) { return take(p.min,p.max,p.initial); }
        int of(Auras.Param p) { return take(p.min,p.max,p.initial); }
        int of(Trails.Param p) { return take(p.min,p.max,p.initial); }
        int of(JumpPulse.Param p) { return take(p.min,p.max,p.initial); }
    }
    /** A style that only a newer version knows is left out, and so is everything else that this version cannot read. */
    static Outfit read(String line) {
        if (line==null || line.isEmpty() || line.length()>LIMIT) return NOTHING;
        Wing wing=null;
        Cape cape=null;
        Aura aura=null;
        Trail trail=null;
        Pulse pulse=null;
        for (String part:line.split(";",16)) {
            if (part.length()<2) continue;
            var n=new Numbers(part.substring(1));
            int style=n.take(-1,1000,-1);
            if (style<0) continue;
            switch (part.charAt(0)) {
                case 'w' -> {
                    if (style<Wings.STYLES.length) wing=new Wing(style,n.flag(),n.color(),n.color(),n.color(),n.color(),n.of(Wings.Param.SIZE),
                            n.of(Wings.Param.SPEED),n.of(Wings.Param.SWING),n.of(Wings.Param.SHINE),n.of(Wings.Param.GLOW));
                }
                case 'c' -> {
                    if (style<Capes.STYLES.length) cape=new Cape(style,n.flag(),n.color(),n.color(),n.color(),n.flag(),n.of(Capes.Param.SIZE),
                            n.of(Capes.Param.WIND),n.of(Capes.Param.FLUTTER),n.of(Capes.Param.INERTIA),n.of(Capes.Param.SHINE),n.of(Capes.Param.GLOW),style==Capes.OWN?n.art():0);
                }
                case 'a' -> {
                    if (style<Auras.STYLES.length) aura=new Aura(style,n.color(),n.color(),n.of(Auras.Param.RADIUS),n.of(Auras.Param.SPEED),
                            n.of(Auras.Param.OPACITY),n.of(Auras.Param.GLOW),n.of(Auras.Param.LIGHT));
                }
                case 't' -> {
                    if (style<Trails.STYLES.length) trail=new Trail(style,n.color(),n.color(),n.flag(),n.of(Trails.Param.LENGTH),n.of(Trails.Param.WIDTH),
                            n.of(Trails.Param.HEIGHT),n.of(Trails.Param.OPACITY),n.of(Trails.Param.GLOW),n.of(Trails.Param.SPEED),n.of(Trails.Param.TWIST),
                            n.of(Trails.Param.DENSITY));
                }
                case 'j' -> {
                    if (style<JumpPulse.STYLES.length) pulse=new Pulse(style,n.color(),n.color(),n.of(JumpPulse.Param.RADIUS),n.of(JumpPulse.Param.SPEED),
                            n.of(JumpPulse.Param.WAVES),n.of(JumpPulse.Param.WIDTH),n.of(JumpPulse.Param.GLOW),n.of(JumpPulse.Param.OPACITY),n.flag());
                }
                default -> {}
            }
        }
        return new Outfit(wing,cape,aura,trail,pulse);
    }
}
