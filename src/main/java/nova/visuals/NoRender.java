package nova.visuals;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Point2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.lang.invoke.MethodHandles;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Random;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownExperienceBottle;
import net.minecraft.world.level.material.FogType;

/** Leaves out what stands in the way. The settings of the game stay as they are: Patches only skips the drawing. */
final class NoRender extends Panel {
    static final int FIRE=0,WALL=1,FROST=2,VIGNETTE=3,BLINDNESS=4,DARKNESS=5,NAUSEA=6,FOG=7,BOSS=8,SCOREBOARD=9,EFFECTS=10,ATTACK=11,
            BOBBING=12,HURT=13,SHADOWS=14,GLOW=15,WEATHER=16,BORDER=17,BUBBLES=18,BOTTLES=19,EXPLOSIONS=20,BLOCKS=21,WITHER=22,TOTEM=23;
    static final int ORBS=24,AIR=25;
    private static final int ROW=4,ALL=26;
    private final Options[] rows={
            add(new Options("screen",names("Fire","Inside blocks","Frost","Vignette"),
                    icons(MenuIcon.FIRE,MenuIcon.BLOCK,MenuIcon.SNOWFLAKE,MenuIcon.VIGNETTE),true,true,true,true)),
            add(new Options("sight",names("Blindness","Darkness","Nausea","Fog"),
                    icons(MenuIcon.BLIND,MenuIcon.NIGHT,MenuIcon.SPIRAL,MenuIcon.FOG),false,false,true,false)),
            add(new Options("hud",names("Boss bar","Scoreboard","Effect icons","Attack charge"),
                    icons(MenuIcon.BOSS_BAR,MenuIcon.SCOREBOARD,MenuIcon.POTION,MenuIcon.CROSSHAIR),false,false,false,false)),
            add(new Options("body",names("Bobbing","Hurt shake","Shadows","Glowing"),
                    icons(MenuIcon.WALK,MenuIcon.ANGLE,MenuIcon.SHADOW,MenuIcon.HIGHLIGHT),false,true,false,false)),
            add(new Options("world",names("Weather","World border","Bubbles","XP bottles"),
                    icons(MenuIcon.RAIN,MenuIcon.REGION,MenuIcon.BUBBLES,MenuIcon.ENCHANT),false,false,true,false)),
            add(new Options("bits",names("Explosions","Block pieces","Black hearts","Totem"),
                    icons(MenuIcon.TNT,MenuIcon.SHATTER,MenuIcon.HEART,MenuIcon.TOTEM),false,false,false,true)),
            add(new Options("extra",names("XP orbs","Air meter"),icons(MenuIcon.XP_ORB,MenuIcon.AIR_METER),false,false))};
    private final Action all=add(new Action("All effects",MenuIcon.SLIDERS,MenuIcon.SWITCH,
            ()->allHidden()?"Show all":"Hide all",this::toggleAll));

    private boolean allHidden() {
        for (var row:rows) for (int i=0;i<row.on.length;i++) if (!row.locked(i) && !row.on[i]) return false;
        return true;
    }
    private void toggleAll() {
        boolean hide=!allHidden();
        for (var row:rows) for (int i=0;i<row.on.length;i++) if (!row.locked(i)) row.on[i]=hide;
    }

    NoRender() {
        super("no_render","No Render",MenuIcon.BLIND,
                "Take away what blocks your view: fire, blindness, the totem on the whole screen, particles, shadows and more.",
                "norender hide remove disable clean fire overlay hurt camera bobbing totem particles blindness nausea vignette fog shadows boss bar weather "
                        +"прибрати вимкнути вогонь сліпота туман тіні тотем убрать отключить огонь слепота тошнота туман тени частицы дождь босс бар");
        for (int what:new int[]{WALL,BLINDNESS,DARKNESS,FOG}) rows[what/ROW].restrict(what%ROW);
    }

    // ---- The game ----
    boolean hides(int what) { return effective() && rows[what/ROW].on(what%ROW); }

    /** Whether the game may show what this effect does with the view. */
    boolean hides(Holder<MobEffect> effect) {
        return effective() && (effect==MobEffects.BLINDNESS?hides(BLINDNESS):effect==MobEffects.DARKNESS && hides(DARKNESS));
    }
    boolean hides(ParticleOptions particle) {
        if (!effective()) return false;
        ParticleType<?> type=particle.getType();
        if (hides(EXPLOSIONS) && (type==ParticleTypes.EXPLOSION || type==ParticleTypes.EXPLOSION_EMITTER)) return true;
        if (hides(BLOCKS) && (type==ParticleTypes.BLOCK || type==ParticleTypes.BLOCK_CRUMBLE || type==ParticleTypes.DUST_PILLAR || type==ParticleTypes.FALLING_DUST)) return true;
        if (hides(WEATHER) && type==ParticleTypes.RAIN) return true;
        return hides(BUBBLES) && (type==ParticleTypes.BUBBLE || type==ParticleTypes.BUBBLE_COLUMN_UP || type==ParticleTypes.CURRENT_DOWN
                || type==ParticleTypes.BUBBLE_POP);
    }
    boolean hides(Entity entity) {
        return hides(BOTTLES) && entity instanceof ThrownExperienceBottle
                || hides(ORBS) && entity instanceof net.minecraft.world.entity.ExperienceOrb;
    }

    /** Only the haze of the air. Water, lava and snow keep theirs, and an effect has its own switch. */
    void fog(FogData fog) {
        var game=Minecraft.getInstance();
        var camera=game.gameRenderer.mainCamera();
        if (camera.getFluidInCamera()!=FogType.NONE) return;
        if (camera.entity() instanceof net.minecraft.world.entity.LivingEntity living
                && (living.hasEffect(MobEffects.BLINDNESS) && !hides(BLINDNESS) || living.hasEffect(MobEffects.DARKNESS) && !hides(DARKNESS))) return;
        fog.environmentalStart=fog.renderDistanceStart=1e6f;
        fog.environmentalEnd=fog.renderDistanceEnd=fog.skyEnd=fog.cloudEnd=2e6f;
    }

    private static final class Hearts {
        static final Object NORMAL,FROZEN;
        static {
            try {
                var type=MethodHandles.privateLookupIn(net.minecraft.client.gui.Hud.class,MethodHandles.lookup())
                        .findClass("net.minecraft.client.gui.Hud$HeartType");
                Object normal=null,frozen=null;
                for (var one:type.getEnumConstants()) {
                    String name=((Enum<?>)one).name();
                    if (name.equals("NORMAL")) normal=one;
                    else if (name.equals("FROZEN")) frozen=one;
                }
                NORMAL=normal;
                FROZEN=frozen;
            } catch (ReflectiveOperationException e) { throw new ExceptionInInitializerError(e); }
        }
    }
    /** The hearts without the wither. Null for those of the game. */
    Object hearts(Player player) {
        if (!hides(WITHER) || !player.hasEffect(MobEffects.WITHER) || player.hasEffect(MobEffects.POISON)) return null;
        return player.isFullyFrozen()?Hearts.FROZEN:Hearts.NORMAL;
    }

    // ---- The window ----
    // The right side of the stage shows everything at once, the left side what is left of it. The line between them moves.
    private static final int W=MiniWorld.W,H=MiniWorld.H;
    private PaintedTexture dirty,clean;
    private long last;
    private double time;
    private final Quads pen=new Quads();
    private final HudTag before=new HudTag(),after=new HudTag();

    @Override MiniWorld.Scene scene() { return MiniWorld.Scene.CLUTTER; }
    private float place() { return (float)(W*(.5+.36*Math.sin(time*.62))); }

    private record Look(int hidden) {}
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        long now=System.nanoTime();
        if (now-last>400_000_000L) {
            time=0;
            before.rest();
            after.rest();
        }
        time+=Math.clamp((now-last)*1e-9,0.,.05);
        last=now;
        if (dirty==null) {
            dirty=new PaintedTexture("no_render_game",W,H);
            clean=new PaintedTexture("no_render_own",W,H);
        }
        int hidden=0;
        for (int i=0;i<ALL;i++) if (rows[i/ROW].on(i%ROW)) hidden|=1<<i;
        var pack=Minecraft.getInstance().getResourceManager();
        dirty.request(new Look(0),painter->Clutter.paint(painter,pack,0));
        final int left=hidden;
        clean.request(new Look(left),painter->Clutter.paint(painter,pack,left));
        if (!dirty.ready() || !clean.ready()) return;
        float at=place();
        var pose=g.pose();
        g.nextStratum();
        half(g,clean,0,at,opacity);
        half(g,dirty,at,W,opacity);
        if (HudText.ready()) {
            int accent=HudTag.accent(style),ink=HudPaint.ink(style.light());
            g.nextStratum();
            pen.clear();
            for (int i=0;i<=H/2-1;i++) HudText.bar(pen,32+at-1.2f,32+at+1.2f,Menu.STAGE_Y+1+i*2,2.4f,Quads.fade(style.visibleAccent(),1));
            HudText.draw(g,pen.shape(),32,Menu.STAGE_Y,W,H,opacity);
            // Each word goes when the line comes too close to it.
            float y=Menu.STAGE_Y+H-HudTag.H*.9f-10;
            after.follow(at>170);
            after.draw(g,MenuIcon.EYE,"Nova",null,accent,ink,32+72,y,.9f,opacity,0);
            before.follow(at<W-190);
            before.draw(g,MenuIcon.CUBE,"Minecraft",null,accent,ink,32+W-90,y,.9f,opacity,0);
        }
    }
    private static void half(GuiGraphicsExtractor g,PaintedTexture picture,float from,float to,double opacity) {
        if (to-from<.5f) return;
        var pen=new Quads();
        pen.add(32+from,Menu.STAGE_Y,32+to,Menu.STAGE_Y+H,from/W,0,to/W,1,0xffffffff);
        Quads.draw(pen.shape(),picture.setup(),g.pose(),32,Menu.STAGE_Y,W,H,opacity);
    }
    private void release() {
        if (dirty!=null) {
            dirty.release();
            clean.release();
        }
        dirty=clean=null;
    }
    @Override void previewClosed() { release(); }
    @Override void closed() { release(); }

    /** The pictures of the game, drawn over the stage. Artwork thread. */
    private static final class Clutter {
        private final HashMap<String,BufferedImage> pictures=new HashMap<>();
        private final Graphics2D g;
        private final net.minecraft.server.packs.resources.ResourceManager pack;
        private final int hidden;
        private Clutter(Graphics2D g,net.minecraft.server.packs.resources.ResourceManager pack,int hidden) {
            this.g=g;
            this.pack=pack;
            this.hidden=hidden;
        }
        static int paint(Graphics2D g,net.minecraft.server.packs.resources.ResourceManager pack,int hidden) {
            g.clip(new RoundRectangle2D.Double(1,1,W-2,H-2,44,44));
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            new Clutter(g,pack,hidden).all();
            return 0;
        }
        private boolean shows(int what) { return (hidden>>what&1)==0; }

        /** Null when a resource pack has no such picture. */
        private BufferedImage picture(String name) {
            return pictures.computeIfAbsent(name,key->{
                try (var in=pack.open(Identifier.withDefaultNamespace("textures/"+key+".png"))) { return ImageIO.read(in); }
                catch (java.io.IOException | RuntimeException e) { return null; }
            });
        }
        /** The first frame of an animated one. */
        private void put(String name,double x,double y,double size,float alpha) {
            var image=picture(name);
            if (image==null) return;
            int side=Math.min(image.getWidth(),image.getHeight());
            put(image,0,0,side,side,x,y,size,size,alpha);
        }
        private void put(BufferedImage image,int u,int v,int uw,int vh,double x,double y,double w,double h,float alpha) {
            var old=g.getComposite();
            g.setComposite(AlphaComposite.SrcOver.derive(alpha));
            g.drawImage(image,(int)Math.round(x),(int)Math.round(y),(int)Math.round(x+w),(int)Math.round(y+h),u,v,u+uw,v+vh,null);
            g.setComposite(old);
        }
        private void stretch(String name,double x,double y,double w,double h) {
            var image=picture(name);
            if (image!=null) put(image,0,0,image.getWidth(),image.getHeight(),x,y,w,h,1);
        }
        private void shade(Color middle,Color edge,double cx,double cy,double r) {
            g.setPaint(new RadialGradientPaint(new Point2D.Double(cx,cy),(float)r,new float[]{0,1},new Color[]{middle,edge}));
            g.fillRect(0,0,W,H);
        }

        private void all() {
            var random=new Random(7);
            // From far away to right before the eyes.
            if (shows(BORDER)) {
                var image=picture("misc/forcefield");
                if (image!=null) for (int x=0;x<W;x+=96) put(image,0,0,image.getWidth(),image.getHeight(),x,18,96,96,.30f);
                g.setPaint(new LinearGradientPaint(0,0,0,H,new float[]{0,.62f},new Color[]{new Color(32,160,255,70),new Color(32,160,255,0)}));
                g.fillRect(0,0,W,H);
            }
            if (shows(FOG)) {
                g.setPaint(new LinearGradientPaint(0,0,0,H,new float[]{0,.55f,1},new Color[]{new Color(196,212,232,120),new Color(196,212,232,96),new Color(196,212,232,0)}));
                g.fillRect(0,0,W,H);
            }
            if (shows(GLOW)) {
                g.setColor(new Color(255,255,255,200));
                g.setStroke(new java.awt.BasicStroke(2.6f));
                g.draw(new RoundRectangle2D.Double(W*.5-22,H*.30,44,102,8,8));
            }
            if (shows(SHADOWS)) {
                var old=g.getTransform();
                g.translate(W*.5,H*.84);
                g.scale(1,.24);
                g.setPaint(new RadialGradientPaint(new Point2D.Double(0,0),58,new float[]{0,1},new Color[]{new Color(0,0,0,150),new Color(0,0,0,0)}));
                g.fillRect(-60,-60,120,120);
                g.setTransform(old);
            }
            if (shows(WEATHER)) {
                var rain=picture("environment/rain");
                if (rain!=null) for (int x=0;x<W;x+=64)
                    put(rain,0,random.nextInt(64),rain.getWidth(),Math.min(128,rain.getHeight()/2),x,0,64,H,.62f);
            }
            if (shows(EXPLOSIONS)) {
                double[][] places={{118,70,64},{74,96,48},{166,104,54},{132,34,40},{92,44,34}};
                for (int i=0;i<places.length;i++) put("particle/explosion_"+(3+i),places[i][0]-places[i][2]/2,places[i][1]-places[i][2]/2,places[i][2],.95f);
            }
            if (shows(BLOCKS)) {
                var dirt=picture("block/dirt");
                if (dirt!=null) for (int i=0;i<26;i++) {
                    int u=random.nextInt(12),v=random.nextInt(12);
                    double size=6+random.nextInt(5);
                    put(dirt,u,v,4,4,W*.62+random.nextGaussian()*34,H*.62+random.nextGaussian()*22,size,size,1);
                }
            }
            if (shows(BOTTLES)) for (int i=0;i<3;i++) put("item/experience_bottle",W*.70+i*30,40+i*17-i*i*3,28,1f);
            if (shows(ORBS)) {
                var orb=picture("entity/experience/experience_orb");
                if (orb!=null) for (int i=0;i<3;i++) {
                    int size=orb.getWidth()/4;
                    put(orb,i*size,size,size,size,424+i*24,132-i%2*13,22,22,1);
                }
            }
            if (shows(BUBBLES)) for (int i=0;i<15;i++) put("particle/bubble",W*.30+random.nextInt(82),66+random.nextInt(104),7+random.nextInt(9),.95f);
            if (shows(BLINDNESS)) shade(new Color(0,0,0,20),new Color(0,0,0,205),W*.5,H*.5,W*.44);
            if (shows(DARKNESS)) {
                g.setColor(new Color(0,2,8,88));
                g.fillRect(0,0,W,H);
            }
            if (shows(NAUSEA)) {
                g.setPaint(new LinearGradientPaint(0,0,W,H,new float[]{0,.5f,1},new Color[]{new Color(70,160,60,62),new Color(60,120,50,16),new Color(80,170,60,70)}));
                g.fillRect(0,0,W,H);
            }
            if (shows(TOTEM)) put("item/totem_of_undying",W*.5-54,H*.5-62,108,.96f);
            if (shows(WALL)) {
                var stone=picture("block/stone");
                if (stone!=null) for (int y=0;y<H;y+=72) for (int x=0;x<72;x+=72) put(stone,0,0,16,16,W-72+x,y,72,72,1);
                g.setColor(new Color(0,0,0,150));
                g.fillRect(W-72,0,72,H);
            }
            if (shows(VIGNETTE)) shade(new Color(0,0,0,0),new Color(0,0,0,165),W*.5,H*.5,W*.60);
            if (shows(FROST)) stretch("misc/powder_snow_outline",0,0,W,H);
            if (shows(FIRE)) {
                var fire=picture("block/fire_1");
                if (fire!=null) for (int x=-10;x<W;x+=116) put(fire,0,fire.getWidth()*(x/116%4),fire.getWidth(),fire.getWidth(),x,H-86,116,116,.86f);
            }
            // The HUD is above all of it.
            if (shows(BOSS)) {
                stretch("gui/sprites/boss_bar/purple_background",W*.5-150,16,300,9);
                var bar=picture("gui/sprites/boss_bar/purple_progress");
                if (bar!=null) put(bar,0,0,bar.getWidth()*7/10,bar.getHeight(),W*.5-150,16,210,9,1);
            }
            if (shows(EFFECTS)) {
                String[] effects={"speed","strength","blindness"};
                for (int i=0;i<effects.length;i++) {
                    put("gui/sprites/hud/effect_background",W-52-i*42,12,38,1f);
                    put("mob_effect/"+effects[i],W-47-i*42,17,28,1f);
                }
            }
            if (shows(SCOREBOARD)) {
                int x=W-138,y=66;
                g.setColor(new Color(0,0,0,102));
                g.fillRect(x,y,126,16);
                g.setColor(new Color(0,0,0,77));
                g.fillRect(x,y+16,126,62);
                g.setFont(Menu.SEMIBOLD.deriveFont(12f));
                g.setColor(new Color(0xffd75f));
                g.drawString(Lang.of("Your server"),x+30,y+13);
                String[] lines={Lang.of("Coins")+": 1250",Lang.of("Kills")+": 14",Lang.of("Online")+": 87",Lang.of("Rank")+": "+Lang.of("Player")};
                g.setColor(Color.WHITE);
                for (int i=0;i<lines.length;i++) g.drawString(lines[i],x+8,y+30+i*14);
            }
            if (shows(ATTACK)) {
                put("gui/sprites/hud/crosshair",W*.5-11,H*.5-11,22,1f);
                stretch("gui/sprites/hud/crosshair_attack_indicator_background",W*.5-16,H*.5+16,32,8);
                var ready=picture("gui/sprites/hud/crosshair_attack_indicator_progress");
                if (ready!=null) put(ready,0,0,Math.max(1,ready.getWidth()*6/10),ready.getHeight(),W*.5-16,H*.5+16,19.2,8,1);
            }
            // The hearts always stay, only their color is another one.
            if (shows(AIR)) for (int i=0;i<8;i++) put("gui/sprites/hud/air",W*.5-54+i*19,H-58,18,1f);
            String heart="gui/sprites/hud/heart/"+(shows(WITHER)?"withered_":"")+"full";
            for (int i=0;i<10;i++) {
                put("gui/sprites/hud/heart/container",W*.5-94+i*19,H-36,21,1f);
                if (i<7) put(heart,W*.5-94+i*19,H-36,21,1f);
            }
        }
    }
}
