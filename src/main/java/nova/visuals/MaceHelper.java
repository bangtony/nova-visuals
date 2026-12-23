package nova.visuals;

import java.awt.*;
import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.enchantment.Enchantments;

/**
 * Live mace smash damage readout matching vanilla Minecraft 26.3 MaceItem math
 * and optional client-side chat report after a smash attack.
 */
final class MaceHelper {
    static final String[] OPTIONS={"Overlay","Charged only","Chat message"};
    static final MenuIcon[] OPT_ICONS={MenuIcon.EYE,MenuIcon.MACE,MenuIcon.CHAT};
    static final int HEIGHT=518, STAGE_H=180, OPT_Y=348, SIZE_Y=454;
    static final int OPT=8800, TRACK=8810, LESS=8811, MORE=8812;

    static volatile boolean enabled;
    static final boolean[] options={true,true,false}; // Overlay, Charged only, Chat message
    static volatile int size=100; // 60..180%

    private static int cachedTenths=-1;
    private static int cachedFallTenths=-1;
    private static boolean cachedCharged;
    private static String cachedText="";
    private static final float BASE_MACE_DAMAGE=6.0f; // 1 player base + 5 mace modifier

    private MaceHelper() {}

    /** Vanilla MC 26.3 MaceItem.getAttackDamageBonus formula (with Density bonus). */
    static float estimateDamage(double fallDistance,int densityLevel) {
        if (fallDistance<=MaceItem.SMASH_ATTACK_FALL_THRESHOLD) return BASE_MACE_DAMAGE;
        double bonus;
        if (fallDistance<=3.0) bonus=4.0*fallDistance;
        else if (fallDistance<=8.0) bonus=12.0+2.0*(fallDistance-3.0);
        else bonus=22.0+(fallDistance-8.0);
        if (densityLevel>0) bonus+=0.5*densityLevel*fallDistance;
        return (float)(BASE_MACE_DAMAGE+bonus);
    }

    private static int densityLevel(Minecraft mc,ItemStack stack) {
        if (mc.level==null) return 0;
        var enchantments=stack.getEnchantments();
        for (var entry:enchantments.entrySet()) {
            var key=entry.getKey().unwrapKey();
            if (key.isPresent() && key.get().equals(Enchantments.DENSITY)) return entry.getIntValue();
        }
        return 0;
    }

    static void onAttack(Player attacker,Entity target) {
        if (!enabled || !options[2]) return;
        var mc=Minecraft.getInstance();
        if (attacker!=mc.player || target==null) return;
        ItemStack stack=attacker.getMainHandItem();
        if (!stack.is(Items.MACE) || !MaceItem.canSmashAttack(attacker)) return;
        double fall=attacker.fallDistance;
        float dmg=estimateDamage(fall,densityLevel(mc,stack));
        int accent=HudSettings.style().visibleAccent()&0xffffff;
        var msg=Component.literal("Mace smash · ")
                .withColor(accent)
                .append(Component.literal(String.format("%.1f dmg (%.1f m fall)",dmg,fall)).withColor(0xffffff));
        mc.player.sendSystemMessage(msg);
    }

    static void render(GuiGraphicsExtractor g) {
        if (!enabled || !options[0]) return;
        var mc=Minecraft.getInstance();
        if (mc.level==null || mc.player==null || !mc.player.isAlive()
                || mc.gameRenderer.gameRenderState().guiRenderState.isHudHidden
                || mc.gui.screen() instanceof NovaScreen) return;
        ItemStack stack=mc.player.getMainHandItem();
        if (!stack.is(Items.MACE)) return;
        boolean charged=MaceItem.canSmashAttack(mc.player);
        if (options[1] && !charged) return;

        double fall=mc.player.fallDistance;
        float dmg=estimateDamage(fall,densityLevel(mc,stack));
        int dt=Math.round(dmg*10f), ft=Math.round((float)fall*10f);
        if (dt!=cachedTenths || ft!=cachedFallTenths || charged!=cachedCharged) {
            cachedTenths=dt;
            cachedFallTenths=ft;
            cachedCharged=charged;
            cachedText=charged?String.format("%.1f dmg · %.1fm",dmg,fall):String.format("%.1f dmg",dmg);
        }

        int cx=g.guiWidth()/2;
        int cy=g.guiHeight()/2+24;
        var font=mc.font;
        float scale=size*0.01f;
        int tw=font.width(cachedText);
        int padX=7, boxW=tw+padX*2, boxH=16;
        boolean light=HudSettings.style().light();
        int accent=HudSettings.style().visibleAccent()&0xffffff;
        int bg=light?0xe6fafafd:0xb8141418;
        int ink=charged?(light?Wings.mix(accent,0x202129,.42):accent):(light?0x202129:0xeeeeee);

        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(cx,cy).scale(scale,scale);
        g.fill(-boxW/2,0,boxW/2,boxH,bg);
        g.fill(-boxW/2,0,boxW/2,1,(charged?0xc0000000:0x40000000)|accent);
        g.text(font,cachedText,-tw/2,4,0xff000000|ink,false);
        pose.popMatrix();
    }

    static void preview(Graphics2D g,int stageY,Appearance style) {
        boolean light=style.light();
        int x=32,w=696,h=STAGE_H,accent=style.visibleAccent();
        g.setColor(new Color(light?0x667085:0x1b1b1b));
        g.fillRoundRect(x,stageY,w,h,22,22);
        double cx=x+w*0.5, cy=stageY+h*0.4;
        // Subtle crosshair
        g.setColor(new Color(0x80ffffff,true));
        g.setStroke(new BasicStroke(2f));
        g.drawLine((int)(cx-10),(int)cy,(int)(cx+10),(int)cy);
        g.drawLine((int)cx,(int)(cy-10),(int)cx,(int)(cy+10));
        // Live pill
        String text=options[1]?"28.0 dmg · 14.0m":"6.0 dmg";
        float s=Math.clamp(size*0.01f,0.75f,1.45f);
        g.setFont(Menu.SEMIBOLD.deriveFont(22f*s));
        FontMetrics fm=g.getFontMetrics();
        int pw=fm.stringWidth(text)+32, ph=(int)(42*s);
        int px=(int)(cx-pw/2.0), py=(int)(cy+26);
        g.setColor(new Color(light?0xf0fafafd:0xd8141418,true));
        g.fillRoundRect(px,py,pw,ph,12,12);
        g.setColor(new Color(options[1]?0xc0000000|accent:0x55000000|accent,true));
        g.setStroke(new BasicStroke(1.8f));
        g.drawRoundRect(px,py,pw,ph,12,12);
        g.setColor(new Color(options[1]?(light?Wings.mix(accent,0x202129,.42):accent):(light?0x202129:0xeeeeee)));
        g.drawString(text,px+16,py+ph/2+fm.getAscent()/2-fm.getDescent()/2);
    }

    static int hit(double x,double y) {
        if (Math.abs(y-OPT_Y)<=42) {
            for (int i=0;i<OPTIONS.length;i++) {
                double ox=Menu.optionX(i,OPTIONS.length);
                if (Math.abs(x-ox)<=110) return OPT+i;
            }
        }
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
