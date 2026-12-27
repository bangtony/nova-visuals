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
import static nova.visuals.TargetCard.*;
import static nova.visuals.EnemyEvents.Event;

/** Live player card and its independent, non-interactive layout preview. */
public final class EnemyHud {
    static final int WIDTH=360,HEIGHT=112,TAG=34;
    private static EnemyArt art;
    private static int lastId,displayed=-1;
    private static final HudTag badge=new HudTag();
    private static Event lastEvent=Event.IDLE;
    private static String notice="",detail;
    private static int noticed=-1;
    private static final Quads metrics=new Quads();
    private static Quads.Shape line=Quads.NONE;
    private static int distance=-1,latency=-1,metricInk;
    private static final Quads worn=new Quads();
    private static Quads.Shape wear=Quads.NONE;
    private static long wearKey=-1;
    private static boolean sampled;
    private static String reading="";
    private static double fraction, gold;
    private static float previousHp, previousShield, remaining;
    private static long updated;
    private static final EquipmentSlot[] SLOTS={EquipmentSlot.MAINHAND,EquipmentSlot.HEAD,
            EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET,EquipmentSlot.OFFHAND};
    private static final class Example {
        static final ItemStack[] gear={used(Items.DIAMOND_SWORD,.18f),used(Items.DIAMOND_HELMET,.42f),
                used(Items.DIAMOND_CHESTPLATE,.30f),used(Items.DIAMOND_LEGGINGS,.55f),
                used(Items.DIAMOND_BOOTS,.91f),new ItemStack(Items.GOLDEN_APPLE)};
        private static ItemStack used(net.minecraft.world.item.Item item,float part) {
            var stack=new ItemStack(item);
            stack.setDamageValue(Math.round(stack.getMaxDamage()*part));
            return stack;
        }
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
        badge.rest();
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
        if (!HudSettings.enabled() || !anchored && mc.gui.screen() instanceof ChatScreen) return;
        long now=System.nanoTime();
        Player player=EnemyTracker.update(mc,true,now);
        if (mc.gui.screen() instanceof EnemyEditor || mc.gui.screen() instanceof NovaScreen) return;
        if (player==null) {
            updated=0;
            badge.rest();
            return;
        }
        if (anchored && !TargetCard.project(mc,player,g.guiWidth(),g.guiHeight())) return;
        double alpha=EnemyTracker.opacity()*(anchored?TargetCard.fade:1);
        place(g,player,alpha,EnemyTracker.targetAmount(),now);
        if (alpha>0 && TargetCover.active()) TargetCover.queue(g);
    }

    // How high the tab stood when it was drawn last.
    private static float tab=TAG;
    static float tab() { return tab; }

    static void prepareWidgetEditor(boolean chat) {
        // In chat the tracker may already have prepared these shared handles and digits.
        if (chat && art!=null) return;
        if (art==null) art=new EnemyArt();
        art.prepare("",HudSettings.style(),0);
    }

    static void endPreview() {
        if (!sampled) return;
        sampled=false;
        badge.rest();
        updated=0;
        EnemyPanel.Sample.rest();
    }

    static void layout(GuiGraphicsExtractor g,boolean chat) {
        long now=System.nanoTime();
        var player=chat?EnemyTracker.update(Minecraft.getInstance(),true,now):null;
        // The chat only needs something that can be moved.
        if (chat) { if (player==null) EnemyPanel.Sample.still(); }
        else EnemyPanel.Sample.advance();
        place(g,player,1,player==null?chat?0:1:EnemyTracker.targetAmount(),now);
    }
    /** The card of the example with its middle here, on the stage of a window. */
    static void sample(GuiGraphicsExtractor g,float x,float y,float s,double opacity) { draw(g,null,opacity,1,System.nanoTime(),x,y,s,s); }

    private static void place(GuiGraphicsExtractor g,Player player,double visibility,double lock,long now) {
        if (visibility<=0) {
            // It comes back with the health of then and does not count up to it.
            updated=0;
            return;
        }
        int width=g.guiWidth(),height=g.guiHeight();
        float s=anchored?TargetCard.zoom:scale(width,height),zoom=s*(float)(.89+.11*visibility);
        if (anchored) draw(g,player,visibility,lock,now,TargetCard.x,TargetCard.y,s,zoom);
        else draw(g,player,visibility,lock,now,centerX(width,height),centerY(width,height)+(float)(12*s*(1-visibility)),s,zoom);
    }

    private static void draw(GuiGraphicsExtractor g,Player player,double visibility,double lock,long now,float x,float y,float s,float zoom) {
        if (visibility<=0) return;
        boolean preview=player==null;
        boolean fresh=updated==0 || preview!=sampled || !preview && player.getId()!=lastId || now-updated>400_000_000L;
        if (fresh) badge.rest();
        sampled=preview;
        var mc=Minecraft.getInstance();
        if (art==null) art=new EnemyArt();
        String name=!show[NAME]?"":preview?"Rival":Panels.NAME_PROTECT.mask(NameProtect.HUD,player.getGameProfile().name());
        float hp=preview?EnemyPanel.Sample.hp:player.getHealth();
        float max=preview?20:player.getMaxHealth();
        float shield=preview?EnemyPanel.Sample.shield:player.getAbsorptionAmount();
        art.prepare(name,HudSettings.style(),show[HEALTH]?Math.round(shield*10):0);
        health(hp,max,shield,fresh,now);
        updated=now;
        if (!preview) lastId=player.getId();
        int tenths=hp>0?Math.max(1,Math.round(hp*10)):0;
        if (displayed!=tenths) {
            reading=value(tenths);
            displayed=tenths;
        }
        var pose=g.pose();
        g.nextStratum();
        pose.pushMatrix();
        pose.translate(x,y);
        if (anchored) TargetCard.transform(pose);
        pose.scale(zoom,zoom).translate(-WIDTH*.5f,-HEIGHT*.5f);
        int tint=tint(visibility);
        tab=(float)(TAG*lock);
        TrackerGlass.draw(pose,lock,visibility,preview && mc.gui.screen() instanceof NovaScreen);
        g.nextStratum();
        if (lock>0) {
            pose.pushMatrix();
            pose.translate(12,(float)(-TAG*lock));
            int visible=(int)Math.ceil(TAG*lock+2);
            slice(g,0,0,0,116,110,visible,tint(visibility*lock));
            pose.popMatrix();
        }
        int ping=ping(player);
        boolean info=show[RANGE] || ping>=0,title=show[NAME] || show[HEALTH] && shield>0;
        boolean middle=show[HEALTH] || show[GEAR];
        int rows=(title?1:0)+(middle?1:0)+(info?1:0);
        if (show[FACE]) {
            var skin=player instanceof AbstractClientPlayer client?client.getSkin():DefaultPlayerSkin.getDefaultSkin();
            boolean hat=preview || player.isModelPartShown(PlayerModelPart.HAT);
            g.blit(TrackerPipelines.face,skin.body().texturePath(),rows==0?140:16,16,hat?40:8,8,80,80,8,8,64,64,tint);
        }
        if (show[EVENT]) event(g,player,now,visibility);
        else badge.rest();
        pose.pushMatrix();
        if (!show[FACE]) pose.translate(-49,0);
        int row=rows==3?19:rows==2?34:56;
        int pitch=rows==3?36:44;
        if (title) {
            slice(g,108,row-25,108,0,246,43,tint);
            row+=pitch;
        }
        if (middle) {
            pose.pushMatrix();
            pose.translate(0,row-(show[HEALTH]?55:62));
            equipment(g,player,tint,now);
            pose.popMatrix();
            row+=pitch;
        }
        if (info) telemetry(g,player,ping,rows==3?row+2:row,visibility);
        pose.popMatrix();
        pose.popMatrix();
    }

    private static void equipment(GuiGraphicsExtractor g,Player player,int tint,long now) {
        var mc=Minecraft.getInstance();
        var pose=g.pose();
        boolean preview=player==null;
        int number=HudSettings.style().light()?(tint&0xff000000)|0x20212c:tint;
        // Leave the end of the bar under the arm without tucking the HP value under it.
        int right=TargetCard.tuckedLeft()?320:346;
        if (show[HEALTH]) for(int j=reading.length()-1;j>=0;j--) {
            char c=reading.charAt(j);
            int digit=c=='.'?10:c-'0';
            int advance=c=='.'?6:13;
            slice(g,right-8-advance/2,31,120+digit*16,120,16,30,number);
            right-=advance;
        }
        // Room for the thin line with the durability between the gear and the bar.
        boolean lines=show[GEAR] && show[WEAR];
        // R/G carry a 16-bit fill fraction, B carries phase, A is the card fade.
        int fill=(int)Math.round(65535*fraction);
        int phase=(int)Math.round(Math.floorMod(now,1_650_000_000L)*255.0/1_650_000_000L);
        int barData=(tint&0xff000000) | (fill<<8) | phase;
        // The local V range is -2..16. Its 32-unit band carries the extra width in 1/4096ths.
        float band=32f*Math.round(gold*4096);
        if (show[HEALTH]) g.blit(TrackerPipelines.health,EnemyArt.ID,110,lines && show[HEALTH]?61:59,-2f,band-2f,238,18,238,18,1,1,barData);
        if (!show[GEAR]) return;
        int x=124;
        long key=31L*right+(show[HEALTH]?7:3)+(HudSettings.style().light()?11:0);
        float cy=show[HEALTH]?lines?43:46:lines?59:62;
        boolean draws=lines && HudText.ready();
        if (draws) worn.clear();
        for (int i=0;i<SLOTS.length;i++) {
            ItemStack stack=preview?Example.gear[i]:player.getItemBySlot(SLOTS[i]);
            if (stack.isEmpty()) continue;
            // Vanilla resolves the actual equipped model, including resource packs and glint.
            float size=(float)Math.min(lines?22:24,(right-114)/6.0-2);
            var gear=items.get(i,stack,player,tint>>>24);
            var itemPose=new Matrix3x2f(pose).translate(x,cy).scale(size/16).translate(-8,-8);
            mc.gameRenderer.gameRenderState().guiRenderState.addItem(new GuiItemRenderState(itemPose,gear,0,0,null));
            int part=draws && stack.isDamageableItem() && stack.isDamaged()?Math.max(1,Math.round(100f*(stack.getMaxDamage()-stack.getDamageValue())/stack.getMaxDamage())):0;
            key=key*131+part;
            if (part>0) wear(x,cy+size*.5f+3.2f,size-4,part);
            x+=Math.min(27,(right-114)/6);
        }
        if (!draws) return;
        if (wearKey!=key) {
            wearKey=key;
            wear=worn.shape();
        }
        HudText.draw(g,wear,106,20,246,60,(tint>>>24)/255.);
    }
    /** What is left of one piece. The last sixth has the color of a warning. */
    private static void wear(float cx,float cy,float wide,int part) {
        boolean light=HudSettings.style().light();
        int ink=HudPaint.ink(light);
        HudText.bar(worn,cx-wide*.5f,cx+wide*.5f,cy,2.6f,Quads.fade(ink,.20));
        HudText.bar(worn,cx-wide*.5f,cx-wide*.5f+Math.max(2.6f,wide*part*.01f),cy,2.6f,Quads.fade(part<=16?HudPaint.warning(light):ink,part<=16?1:.82));
    }

    /** Below 0 when it is not shown, or when the server does not tell it. */
    private static int ping(Player player) {
        if (!show[PING]) return -1;
        if (player==null) return 38;
        var connection=Minecraft.getInstance().getConnection();
        var info=connection==null?null:connection.getPlayerInfo(player.getUUID());
        return info==null || info.getLatency()<=0?-1:Math.min(9999,info.getLatency());
    }

    private static void telemetry(GuiGraphicsExtractor g,Player player,int ping,int cy,double alpha) {
        if (!HudText.ready()) return;
        var mc=Minecraft.getInstance();
        int d=!show[RANGE]?-1:player==null?31:Math.min(9999,Math.round(mc.player.distanceTo(player)*10));
        int ink=HudPaint.ink(HudSettings.style().light());
        if (distance!=d || latency!=ping || metricInk!=ink) {
            distance=d;
            latency=ping;
            metricInk=ink;
            metrics.clear();
            int color=0xff000000|ink;
            float x=140;
            if (d>=0) {
                HudText.put(metrics,(d/10)+"."+d%10+(Lang.cyrillic()?" м":" m"),x,0,18,color);
                x+=120;
            }
            if (ping>=0) HudText.put(metrics,ping+(Lang.cyrillic()?" мс":" ms"),x,0,18,color);
            line=metrics.shape();
        }
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(TargetCard.tuckedLeft()?-6:0,cy);
        if (d>=0) slice(g,111,-13,111,57,26,26,tint(alpha));
        if (ping>=0) slice(g,d<0?111:231,-13,141,57,26,26,tint(alpha));
        HudText.draw(g,line,106,-18,246,36,alpha);
        pose.popMatrix();
    }

    private static void event(GuiGraphicsExtractor g,Player player,long now,double visibility) {
        var fight=EnemyEvents.live;
        var event=player==null?EnemyPanel.Sample.event:fight.read(player,Minecraft.getInstance().player,now);
        if (event!=Event.IDLE) {
            // The hits in a row and the health they have cost.
            int hits=event==Event.COMBO?player==null?EnemyPanel.Sample.hits:fight.hits():0;
            int cost=event==Event.COMBO || event==Event.FIGHT?Math.round(10*(player==null?EnemyPanel.Sample.dealt:fight.dealt())):0;
            int key=(hits*20011+cost)*16+event.ordinal();
            if (noticed!=key) {
                noticed=key;
                lastEvent=event;
                notice=hits>1?Lang.of(event.text)+" x"+hits:Lang.of(event.text);
                detail=cost>0?"-"+value(cost)+" HP":null;
            }
        }
        if (!badge.follow(event!=Event.IDLE)) return;
        var style=HudSettings.style();
        boolean warning=lastEvent==Event.DANGER || lastEvent==Event.LOW;
        // Its end stands above the end of the card.
        badge.draw(g,lastEvent.icon,notice,detail,warning?HudPaint.warning(style.light()):HudTag.accent(style),
                HudPaint.ink(style.light()),WIDTH-4-badge.half(notice,detail)*.78f,-34,.78f,visibility,0);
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
