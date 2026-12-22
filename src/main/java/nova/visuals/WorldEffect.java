package nova.visuals;

import java.util.Properties;
import org.joml.Vector3f;

/** Independent clocks keep speed changes continuous, including a complete stop at 0%. */
enum WorldEffect {
    SKY("nebulaSky","Nebula sky",0xae80ff,"Mist","Aurora","Vortex"),
    PARTICLES("ambientParticles","Particles",0xc184ff,"Drift","Rise","Snow");

    static final int MAX_SPEED=300;
    final String key,title;
    final String[] modes;
    final int defaultColor;
    volatile boolean enabled,stars=true;
    volatile int color,speed=100,mode;
    private long last;
    private double elapsed;

    WorldEffect(String key,String title,int rgb,String... modes) {
        this.key=key;
        this.title=title;
        this.modes=modes;
        color=defaultColor=rgb;
    }

    float time() {
        long now=System.nanoTime();
        if (last!=0) elapsed+=Math.min((now-last)*1e-9,.25)*speed*.01;
        last=now;
        return (float)elapsed;
    }

    Vector3f tint() {
        int rgb=color;
        return new Vector3f((rgb>>16)/255f,((rgb>>8)&255)/255f,(rgb&255)/255f);
    }

    int read(Properties p,String suffix,int fallback,int max) {
        try { return Math.clamp(Integer.parseInt(p.getProperty(key+suffix)),0,max); }
        catch (NumberFormatException badValue) { return fallback; }
    }

    void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty(key,"false"));
        color=read(p,".color",defaultColor,0xffffff);
        mode=read(p,".mode",0,modes.length-1);
        speed=read(p,".speed",100,MAX_SPEED);
        if (this==SKY) stars=Boolean.parseBoolean(p.getProperty(key+".stars","true"));
    }

    void save(Properties p) {
        p.setProperty(key,Boolean.toString(enabled));
        p.setProperty(key+".color",Integer.toString(color));
        p.setProperty(key+".mode",Integer.toString(mode));
        p.setProperty(key+".speed",Integer.toString(speed));
        if (this==SKY) p.setProperty(key+".stars",Boolean.toString(stars));
    }
}
