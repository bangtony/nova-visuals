package nova.visuals;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import org.joml.Matrix3x2f;

/** Live player card and its independent, non-interactive layout preview. */
public final class EnemyHud {
    static final int WIDTH=360,HEIGHT=112,TAG=34;
    private static EnemyArt art;
    private static int lastId,displayed=-1;
    private static String reading="";
    private static double fraction, gold;
    private static float previousHp, previousShield, remaining;
    private static long updated;
    private static final EquipmentSlot[] SLOTS={EquipmentSlot.MAINHAND,EquipmentSlot.HEAD,
            EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET,EquipmentSlot.OFFHAND};
    private static final class Example {
        static final ItemStack[] gear={new ItemStack(Items.DIAMOND_SWORD),new ItemStack(Items.IRON_HELMET),
                new ItemStack(Items.IRON_CHESTPLATE),new ItemStack(Items.IRON_LEGGINGS),
                new ItemStack(Items.IRON_BOOTS),new ItemStack(Items.SHIELD)};
    }

    static float unit(int width,int height) {
        float unit=Math.min(width/1920f,height/1080f);
        // Preserve a usable text footprint at 50% on low-resolution displays.
        // Limit the floor so the largest panel and its handles still fit at 200%.
        float floor=.75f/Minecraft.getInstance().getWindow().getGuiScale();
        return Math.max(unit,Math.min(floor,Math.min(width/800f,height/520f)));
    }
    static float scale(int width,int height) { return unit(width,height)*HudSettings.scale()/100; }
    static float centerX(int width,int height) {
        float pad=WIDTH*.5f*scale(width,height)+HudLinks.margin(HudPiece.ENEMY,17)*unit(width,height);
        return (float)Math.clamp(HudSettings.x()*width,pad,width-pad);
    }
    static float centerY(int width,int height) {
        float s=scale(width,height), pad=HEIGHT*.5f*s+HudLinks.margin(HudPiece.ENEMY,17)*unit(width,height);
        return (float)Math.clamp(HudSettings.y()*height,pad+(HudPiece.ENEMY.atTop()?tab:TAG)*s,height-pad);
    }

    private static final HudItems items=new HudItems(SLOTS.length);
    public static void reset() {
        items.clear();
        EnemyTracker.reset();
        TrackerGlass.release();
        updated=0;
        if (art!=null) {
            Minecraft.getInstance().getTextureManager().release(EnemyArt.ID);
            art=null;
        }
    }

    public static void render(GuiGraphicsExtractor g) {
        var mc=Minecraft.getInstance();
        if (!HudSettings.enabled() || mc.gui.screen() instanceof ChatScreen) return;
        long now=System.nanoTime();
        Player player=EnemyTracker.update(mc,true,now);
        if (player==null) {
            updated=0;
            return;
        }
        if (mc.gui.screen() instanceof EnemyEditor || mc.gui.screen() instanceof NovaScreen) return;
        draw(g,player,EnemyTracker.opacity(),EnemyTracker.targetAmount(),now);
    }

    // How high the tab stood when it was drawn last.
    private static float tab=TAG;
    static float tab() { return tab; }

    static void prepareWidgetEditor(boolean chat,String title) {
        // In chat the tracker may already have prepared these shared handles and digits.
        if (chat && art!=null) return;
        if (art==null) art=new EnemyArt();
        art.prepare("",HudSettings.style(),0,title);
    }

    static void layout(GuiGraphicsExtractor g,boolean chat) {
        long now=System.nanoTime();
        var player=chat?EnemyTracker.update(Minecraft.getInstance(),true,now):null;
        draw(g,player,1,player==null?1:EnemyTracker.targetAmount(),now);
    }

    private static void draw(GuiGraphicsExtractor g,Player player,double visibility,double lock,long now) {
        if (visibility<=0) return;
        var mc=Minecraft.getInstance();
        boolean preview=player==null;
        if (art==null) art=new EnemyArt();
        String name=Panels.NAME_PROTECT.mask(NameProtect.HUD,preview?mc.getUser().getName():player.getGameProfile().name());
        float hp=preview?17.5f:player.getHealth();
        float max=preview?20:player.getMaxHealth();
        float shield=preview?0:player.getAbsorptionAmount();
        art.prepare(name,HudSettings.style(),Math.round(shield*10));
        health(hp,max,shield,preview || updated==0 || player.getId()!=lastId,now);
        updated=preview?0:now;
        if (!preview) lastId=player.getId();
        int tenths=hp>0?Math.max(1,Math.round(hp*10)):0;
        if (displayed!=tenths) {
            reading=value(tenths);
            displayed=tenths;
        }
        int width=g.guiWidth(),height=g.guiHeight();
        float s=scale(width,height),zoom=s*(float)(.89+.11*visibility);
        var pose=g.pose();
        g.nextStratum();
        pose.pushMatrix();
        pose.translate(centerX(width,height),centerY(width,height)+(float)(12*s*(1-visibility)))
                .scale(zoom,zoom).translate(-WIDTH*.5f,-HEIGHT*.5f);
        int tint=tint(visibility);
        tab=(float)(TAG*lock);
        TrackerGlass.draw(pose,lock,visibility);
        g.nextStratum();
        if (lock>0) {
            pose.pushMatrix();
            pose.translate(12,(float)(-TAG*lock));
            int visible=(int)Math.ceil(TAG*lock+2);
            slice(g,0,0,0,116,110,visible,tint(visibility*lock));
            pose.popMatrix();
        }
        slice(g,0,0,0,0,WIDTH,HEIGHT,tint);
        var skin=player instanceof AbstractClientPlayer client?client.getSkin():
                mc.player!=null?mc.player.getSkin():DefaultPlayerSkin.get(mc.getGameProfile());
        var face=skin.body().texturePath();
        boolean hat=preview || player.isModelPartShown(PlayerModelPart.HAT);
        g.blit(TrackerPipelines.face,face,16,16,hat?40:8,8,80,80,8,8,64,64,tint);
        int number=HudSettings.style().light()?(tint&0xff000000)|0x20212c:tint;
        int right=346;
        for(int j=reading.length()-1;j>=0;j--) {
            char c=reading.charAt(j);
            int digit=c=='.'?10:c-'0';
            int advance=c=='.'?6:13;
            slice(g,right-8-advance/2,47,120+digit*16,120,16,30,number);
            right-=advance;
        }
        // R/G carry a 16-bit fill fraction, B carries phase, A is the card fade.
        int fill=(int)Math.round(65535*fraction);
        int phase=(int)Math.round(Math.floorMod(now,1_650_000_000L)*255.0/1_650_000_000L);
        int barData=(tint&0xff000000) | (fill<<8) | phase;
        // The local V range is -2..16. Its 32-unit band carries the extra width in 1/4096ths.
        float band=32f*Math.round(gold*4096);
        g.blit(TrackerPipelines.health,EnemyArt.ID,110,84,-2f,band-2f,238,18,238,18,1,1,barData);
        int x=124;
        for (int i=0;i<SLOTS.length;i++) {
            ItemStack stack=preview?Example.gear[i]:player.getItemBySlot(SLOTS[i]);
            if (stack.isEmpty()) continue;
            // Vanilla resolves the actual equipped model, including resource packs and glint.
            float size=(float)Math.min(24,(right-114)/6.0-2);
            var gear=items.get(i,stack,player,tint>>>24);
            var itemPose=new Matrix3x2f(pose).translate(x,62).scale(size/16).translate(-8,-8);
            mc.gameRenderer.gameRenderState().guiRenderState.addItem(new GuiItemRenderState(itemPose,gear,0,0,null));
            x+=Math.min(27,(right-114)/6);
        }
        pose.popMatrix();
    }

    private static void health(float hp,float max,float shield,boolean reset,long now) {
        double ratio=max>0?Math.clamp(hp/max,0f,1f):0;
        double step=reset?1:1-Math.exp(-(now-updated)/92_000_000.0);
        fraction+=(ratio-fraction)*step;

        // Absorption opens the gold segment immediately. Only actual healing spends it.
        // The two edges use the same easing so their sum stays still while HP fills in.
        boolean gained=reset || shield>previousShield;
        if (gained) remaining=shield;
        if (!reset) remaining-=Math.max(0,hp-previousHp);
        remaining=hp>0?Math.clamp(remaining,0f,shield):0;
        double extra=max>0?Math.min(remaining/max,1-ratio):0;
        if (gained) gold=reset?extra:Math.max(0,ratio+extra-fraction);
        else gold+=(extra-gold)*step;
        previousShield=shield;
        previousHp=hp;
    }

    static String value(int tenths) {
        return tenths%10==0?Integer.toString(tenths/10):tenths/10+"."+tenths%10;
    }

    private static int tint(double opacity) {
        return ((int)Math.round(255*opacity)<<24)|0xffffff;
    }

    static void slice(GuiGraphicsExtractor g,int x,int y,int u,int v,int w,int h,int color) {
        g.blit(TrackerPipelines.text,EnemyArt.ID,x,y,(float)u,(float)v,w,h,w,h,EnemyArt.W,EnemyArt.H,color);
    }

}
