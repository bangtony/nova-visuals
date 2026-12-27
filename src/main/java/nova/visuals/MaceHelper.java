package nova.visuals;

import java.awt.Graphics2D;
import java.util.Locale;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.enchantment.Enchantments;

/** The damage of a hit with the mace at this moment, on a small card of glass under the crosshair. */
final class MaceHelper {
    static final String[] OPTIONS={"Overlay","Charged only","Chat message"};
    static final MenuIcon[] OPT_ICONS={MenuIcon.EYE,MenuIcon.MACE,MenuIcon.CHAT};
    static final int STAGE_H=MiniWorld.H, OPT_Y=Menu.STAGE_Y+STAGE_H+66, SIZE_Y=OPT_Y+110, HEIGHT=SIZE_Y+56;
    static final int OPT=8800, TRACK=8810, LESS=8811, MORE=8812;

    static volatile boolean enabled;
    static boolean effective() { return enabled && !ServerPolicy.current().blocks(TrackerDialog.Widget.MACE_HELPER); }
    static final boolean[] options={true,true,false}; // Overlay, Charged only, Chat message
    static volatile int size=100; // 60..180%

    /** One of the player and five of the mace. */
    private static final float BASE=6;
    private static final int H=40,MAX_W=220;

    /** Everything that affects the pixels. The numbers are tenths. */
    private record Look(int damage,int fall,boolean charged,boolean light,int accent) {}
    /** The card in the game and the one in the window. */
    private static final class Readout {
        private PaintedTexture picture;
        private Look look;
        private float shown;
        private long last;

        /** The middle of its upper edge is at x and y. */
        void draw(GuiGraphicsExtractor g,float damage,double fall,boolean charged,boolean visible,Appearance style,float x,float y,float s,float opacity) {
            long now=System.nanoTime();
            float dt=last==0?0:Math.clamp((now-last)*1e-9f,0f,.1f);
            last=now;
            shown=Math.clamp(shown+(visible?dt/.14f:-dt/.20f),0f,1f);
            if (visible) {
                int tenths=Math.round(damage*10),blocks=(int)Math.round(fall*10);
                boolean light=style.light();
                int accent=style.visibleAccent();
                if (look==null || look.damage!=tenths || look.fall!=blocks || look.charged!=charged || look.light!=light || look.accent!=accent)
                    look=new Look(tenths,blocks,charged,light,accent);
            }
            if (shown==0 || look==null) return;
            if (picture==null) picture=new PaintedTexture("mace",MAX_W,H);
            var wanted=look;
            picture.request(wanted,paper->paint(paper,wanted));
            if (!picture.ready()) return;
            float t=shown*shown*(3-2*shown),alpha=t*opacity;
            s*=.94f+.06f*t;
            int w=picture.result();
            var pose=g.pose();
            pose.pushMatrix();
            pose.translate(x-w*.5f*s,y).scale(s,s);
            g.nextStratum();
            TrackerGlass.card(pose,TrackerGlass.Card.TAG,w,alpha);
            g.nextStratum();
            picture.draw(g,w,H,Math.round(alpha*255));
            pose.popMatrix();
        }
        void release() {
            if (picture!=null) picture.release();
            picture=null;
            look=null;
            shown=0;
            last=0;
        }
    }
    private static final Readout card=new Readout(),sample=new Readout();

    private static ItemStack read;
    private static int density;

    private MaceHelper() {}

    /** Player.attack with MaceItem.getAttackDamageBonus: the charge is from 0 to 1, a critical hit counts half as much again. */
    static float damage(float base,double fall,int density,float charge,boolean smash,boolean critical) {
        double total=base*(.2+charge*charge*.8);
        if (smash) total+=(fall<=3?4*fall:fall<=8?12+2*(fall-3):22+fall-8)+.5*density*fall;
        return (float)(critical?total*1.5:total);
    }
    private static float damage(Player player,ItemStack mace) {
        // The enchantments belong to the item. Another one is another object.
        if (read!=mace) {
            read=mace;
            density=0;
            for (var entry:mace.getEnchantments().entrySet()) if (entry.getKey().is(Enchantments.DENSITY)) density=entry.getIntValue();
        }
        var strength=player.getEffect(MobEffects.STRENGTH);
        var weakness=player.getEffect(MobEffects.WEAKNESS);
        float base=BASE+(strength==null?0:3*(strength.getAmplifier()+1))-(weakness==null?0:4*(weakness.getAmplifier()+1)),
                charge=player.getAttackStrengthScale(.5f);
        boolean critical=charge>.9f && player.fallDistance>0 && !player.onGround() && !player.onClimbable() && !player.isInWater()
                && !player.isMobilityRestricted() && !player.isPassenger() && !player.isSprinting();
        return damage(Math.max(0,base),player.fallDistance,density,charge,MaceItem.canSmashAttack(player),critical);
    }

    static void onAttack(Player attacker,Entity target) {
        if (!effective() || !options[2]) return;
        var mc=Minecraft.getInstance();
        if (attacker!=mc.player || target==null) return;
        var mace=attacker.getMainHandItem();
        if (!mace.is(Items.MACE) || !MaceItem.canSmashAttack(attacker)) return;
        mc.player.sendSystemMessage(Component.literal(Lang.of("Mace smash")+" \u00b7 ").withColor(HudSettings.style().visibleAccent()&0xffffff)
                .append(Component.literal(Lang.with("{0} damage, {1} m fall",String.format(Locale.ROOT,"%.1f",damage(attacker,mace)),String.format(Locale.ROOT,"%.1f",attacker.fallDistance))).withColor(0xffffff)));
    }

    static void render(GuiGraphicsExtractor g) {
        if (!effective() || !options[0]) {
            if (card.picture!=null) card.release();
            return;
        }
        var mc=Minecraft.getInstance();
        var player=mc.player;
        if (mc.level==null || player==null || mc.gameRenderer.gameRenderState().guiRenderState.isHudHidden || mc.gui.screen() instanceof NovaScreen) return;
        var mace=player.getMainHandItem();
        boolean charged=false,visible=false;
        if (player.isAlive() && mace.is(Items.MACE)) {
            charged=MaceItem.canSmashAttack(player);
            visible=charged || !options[1];
        }
        if (!visible && card.shown==0) return;
        int w=g.guiWidth(),h=g.guiHeight();
        float unit=EnemyHud.unit(w,h);
        card.draw(g,visible?damage(player,mace):0,visible?player.fallDistance:0,charged,visible,HudSettings.style(),
                w*.5f,HudTag.place(h,unit,size/100f),unit*size/100f,1);
    }

    /** The same card over a player who falls onto the head of another one, see MiniWorld. */
    static void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        int x=TrackerDialog.W/2,y=Menu.STAGE_Y+STAGE_H/2;
        cross(g,x,y,opacity);
        float fall=MiniWorld.drop(),s=1.12f*size/100f;
        boolean charged=fall>MaceItem.SMASH_ATTACK_FALL_THRESHOLD;
        float top=Math.min(y+20,Menu.STAGE_Y+STAGE_H-8-H*s);
        sample.draw(g,damage(BASE,fall,0,1,charged,fall>0),fall,charged,options[0] && (charged || !options[1]),style,x,top,s,(float)opacity);
    }
    /** The crosshair of the game on a stage. */
    static void cross(GuiGraphicsExtractor g,int x,int y,double opacity) {
        int ink=(int)Math.round(225*opacity)<<24|0xffffff;
        g.fill(x-10,y-1,x+10,y+1,ink);
        g.fill(x-1,y-10,x+1,y-1,ink);
        g.fill(x-1,y+1,x+1,y+10,ink);
    }
    static void releasePreview() { sample.release(); }
    static void resetRender() {
        card.release();
        sample.release();
        read=null;
    }

    /** Artwork thread. Returns the width of the card. */
    private static int paint(Graphics2D g,Look look) {
        boolean light=look.light;
        var strong=Menu.SEMIBOLD.deriveFont(18f);
        var small=Menu.SEMIBOLD.deriveFont(14.5f);
        String damage=look.damage/10+"."+look.damage%10,fall=Lang.unit(look.fall/10+"."+look.fall%10+" m");
        double number=HudPaint.width(g,strong,damage),content=27+number+(look.charged?24+HudPaint.width(g,small,fall):0);
        int w=Math.min(TrackerGlass.Card.TAG.fit((int)Math.ceil(content)+28),MAX_W);
        double at=(w-content)*.5,cy=H*.5;
        int accent=look.accent&0xffffff,ink=!look.charged?HudPaint.dim(light):light?Wings.mix(accent,0x202129,.34):accent;
        MenuIcon.MACE.draw(g,at+9.5,cy,20,ink);
        HudPaint.text(g,strong,damage,look.charged?HudPaint.ink(light):HudPaint.dim(light),at+27,cy);
        at+=27+number;
        if (look.charged) {
            HudPaint.slash(g,light,at+12,cy,9.5);
            HudPaint.text(g,small,fall,HudPaint.dim(light),at+24,cy);
        }
        return w;
    }

    static int hit(double x,double y) {
        int option=Menu.optionAt(x,y,OPT_Y,OPTIONS.length);
        if (option>=0) return OPT+option;
        if (Math.abs(y-SIZE_Y)<=27) {
            if (Math.abs(x-AuroraPanel.MINUS)<=20) return LESS;
            if (Math.abs(x-AuroraPanel.PLUS)<=20) return MORE;
            if (x>=AuroraPanel.START-18 && x<=AuroraPanel.END+18) return TRACK;
        }
        return -1;
    }

    static boolean setSize(int next) {
        next=Math.clamp(next,60,180);
        if (size==next) return false;
        size=next;
        return true;
    }

    static boolean drag(double x) {
        double t=Math.clamp((x-AuroraPanel.START)/(AuroraPanel.END-AuroraPanel.START),0.,1.);
        return setSize(60+(int)Math.round(t*120));
    }

    static boolean adjust(int delta) { return setSize(size+delta*5); }

    static void reset() {
        options[0]=true;
        options[1]=true;
        options[2]=false;
        size=100;
    }

    static void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty("maceHelper","false"));
        options[0]=Boolean.parseBoolean(p.getProperty("maceHelper.overlay","true"));
        options[1]=Boolean.parseBoolean(p.getProperty("maceHelper.charged","true"));
        options[2]=Boolean.parseBoolean(p.getProperty("maceHelper.chat","false"));
        size=read(p,"maceHelper.size",100,60,180);
    }

    static void save(Properties p) {
        p.setProperty("maceHelper",Boolean.toString(enabled));
        p.setProperty("maceHelper.overlay",Boolean.toString(options[0]));
        p.setProperty("maceHelper.charged",Boolean.toString(options[1]));
        p.setProperty("maceHelper.chat",Boolean.toString(options[2]));
        p.setProperty("maceHelper.size",Integer.toString(size));
    }

    private static int read(Properties p,String key,int fallback,int min,int max) {
        String s=p.getProperty(key);
        if (s==null) return fallback;
        try { return Math.clamp(Integer.parseInt(s),min,max); }
        catch (NumberFormatException e) { return fallback; }
    }
}
