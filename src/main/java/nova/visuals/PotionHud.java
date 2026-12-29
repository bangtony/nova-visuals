package nova.visuals;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Properties;
import java.util.TreeMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectInstance;
import nova.visuals.HudSettings.Dock;

/** Effect identity, rather than duration or list index, owns the saved position. */
public final class PotionHud {
    private static final String PREFIX="potions.split.";
    static final Panel group=new Panel(null,.09,.5);
    private static final TreeMap<String,Panel> separate=new TreeMap<>();
    private static final List<Effect> effects=new ArrayList<>();
    private static final List<Panel> panels=new ArrayList<>();
    private static int tick=Integer.MIN_VALUE;
    private static Object owner;
    static boolean enabled;

    private PotionHud() {}

    static final class Panel {
        double x,y;
        Dock dock=Dock.FREE;
        int size=100;
        final List<Effect> rows=new ArrayList<>();
        /** For everything that moves widgets. Null is the common stack. */
        final HudPiece piece;
        Panel(String effect,double x,double y) {
            piece=HudPiece.potions(effect,this);
            this.x=x;
            this.y=y;
        }
        String save() { return x+","+y+","+dock+","+size; }
        void load(String value) {
            if (value==null) return;
            String[] parts=value.split(",");
            if (parts.length!=4) return;
            try {
                double a=Double.parseDouble(parts[0]), b=Double.parseDouble(parts[1]);
                var edge=Dock.valueOf(parts[2]);
                int percent=Integer.parseInt(parts[3]);
                if (!Double.isFinite(a) || !Double.isFinite(b)) return;
                x=Math.clamp(a,0,1); y=Math.clamp(b,0,1);
                dock=edge;
                size=Math.clamp(percent,HudSettings.MIN,HudSettings.MAX);
            } catch (IllegalArgumentException ignored) { /* Keep defaults for this panel only. */ }
        }
        float scale(int width,int height,int reserved) {
            float s=ArmorHud.baseScale(width,height)*size/100;
            return Math.min(s,(height-reserved-2f)/Math.max(1,ArmorHud.height(rows.size())));
        }
        void draw(GuiGraphicsExtractor g,float cx,float top,float scale,boolean atTop,double stick) {
            var pose=g.pose();
            pose.pushMatrix();
            pose.translate(cx-ArmorHud.W*.5f*scale,top).scale(scale,scale);
            g.nextStratum();
            TrackerGlass.potions(piece,pose,atTop,stick,rows.size());
            g.nextStratum();
            boolean light=HudSettings.style().light();
            for (int i=0;i<rows.size();i++)
                PotionArt.row(g,rows.get(i),ArmorHud.W/2,ArmorHud.PADDING+i*ArmorHud.ROW_HEIGHT,light,255);
            pose.popMatrix();
        }
    }

    static final class Effect {
        final String id;
        final Identifier icon;
        final String title,rank;
        final int level;
        final MobEffectInstance source;
        int seconds=Integer.MIN_VALUE;
        String time;
        Effect(MobEffectInstance effect) {
            source=effect;
            id=effect.getEffect().unwrapKey().orElseThrow().identifier().toString();
            icon=Hud.getMobEffectSprite(effect.getEffect());
            title=effect.getEffect().value().getDisplayName().getString();
            level=effect.getAmplifier()+1;
            rank=Integer.toString(level);
        }
        void update(float rate) {
            int left=source.isInfiniteDuration()?-1:Math.max(1,(int)Math.ceil(source.getDuration()/(double)rate));
            if (left==seconds) return;
            seconds=left;
            time=left<0?"∞":left/60+":"+(left%60<10?"0":"")+left%60;
        }
        boolean split() { return separate.containsKey(id); }
    }

    static void load(Properties values) {
        enabled=Boolean.parseBoolean(values.getProperty("potions","false"));
        group.load(values.getProperty("potions.group"));
        separate.clear();
        for (String key:values.stringPropertyNames()) {
            if (!key.startsWith(PREFIX)) continue;
            String id=key.substring(PREFIX.length());
            var p=new Panel(id,.17,.5);
            p.load(values.getProperty(key));
            separate.put(id,p);
        }
    }
    static void save(Properties values) {
        values.setProperty("potions",Boolean.toString(enabled));
        values.setProperty("potions.group",group.save());
        separate.forEach((id,p)->values.setProperty(PREFIX+id,p.save()));
    }
    static void scaleAll(int value) {
        group.size=Math.clamp(value,HudSettings.MIN,HudSettings.MAX);
        for (Panel p:separate.values()) p.size=group.size;
    }

    static void toggle(String id) {
        if (separate.remove(id)==null) {
            // Try the nearest free position beside the stack before the next column.
            var mc=Minecraft.getInstance();
            int w=mc.getWindow().getGuiScaledWidth(), h=mc.getWindow().getGuiScaledHeight();
            double s=ArmorHud.baseScale(w,h)*group.size/100;
            double dx=(ArmorHud.W*s+38*EnemyHud.unit(w,h))/w;
            double dy=(ArmorHud.height(1)*s+38*EnemyHud.unit(w,h))/h;
            boolean right=group.x<.5;
            Panel p=new Panel(id,.5,.5);
            p.size=group.size;
            positions: for (int i=1;i*dx<1;i++) {
                double x=group.x+(right?1:-1)*dx*i;
                if (x<dx*.5 || x>1-dx*.5) break;
                for (int j=0;j*dy<2;j++) {
                    double y=Math.clamp(group.y,.1,.9)+(j%2==1?1:-1)*((j+1)/2)*dy;
                    if (y<dy*.5 || y>1-dy*.5) continue;
                    boolean free=true;
                    for (Panel other:separate.values())
                        if (Math.abs(x-other.x)<dx*.95 && Math.abs(y-other.y)<dy*.95) { free=false; break; }
                    if (free) { p.x=x; p.y=y; break positions; }
                }
            }
            separate.put(id,p);
        }
        regroup();
        HudSettings.save();
    }

    private static void regroup() {
        for (Panel p:panels) p.rows.clear();
        panels.clear();
        group.rows.clear();
        for (Effect e:effects) {
            Panel single=separate.get(e.id);
            if (single==null) group.rows.add(e);
            else { single.rows.add(e); panels.add(single); }
        }
        if (!group.rows.isEmpty()) panels.addFirst(group);
    }

    static List<Effect> active() {
        var mc=Minecraft.getInstance();
        var player=mc.player;
        if (player==null || player.isSpectator()) {
            if (!effects.isEmpty()) { effects.clear(); regroup(); }
            owner=null;
            return effects;
        }
        if (owner==player && tick==player.tickCount) return effects;
        tick=player.tickCount;
        owner=player;
        var live=player.getActiveEffects();
        boolean changed=effects.size()!=live.size();
        if (!changed) for (Effect e:effects) {
            if (player.getEffect(e.source.getEffect())!=e.source || e.level!=e.source.getAmplifier()+1) {
                changed=true;
                break;
            }
        }
        if (changed) {
            effects.clear();
            for (var effect:live) effects.add(new Effect(effect));
            effects.sort(Comparator.comparing(e->e.id));
            regroup();
        }
        float rate=Math.max(1,mc.level.tickRateManager().tickrate());
        for (int i=0;i<effects.size();i++) effects.get(i).update(rate);
        return effects;
    }

    static List<Panel> panels() {
        if (!enabled) return List.of();
        active();
        return panels;
    }

    public static void render(GuiGraphicsExtractor g) {
        if (!enabled) return;
        var screen=Minecraft.getInstance().gui.screen();
        if (screen instanceof ChatScreen || screen instanceof NovaScreen || screen instanceof EnemyEditor) return;
        int w=g.guiWidth(), h=g.guiHeight();
        var visible=panels();
        for (int i=0;i<visible.size();i++) {
            var p=visible.get(i);
            float s=p.scale(w,h,0);
            float cx=ArmorHud.center(w,s,p.x);
            float y=ArmorHud.top(h,s,0,p.rows.size(),p.y,p.dock);
            p.draw(g,cx,y,s,p.dock==Dock.TOP,p.dock==Dock.FREE?0:1);
        }
    }

    public static void reset() {
        effects.clear();
        regroup();
        owner=null;
        PotionArt.release();
    }
}
