package nova.visuals;

import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Properties;
import java.util.UUID;
import java.util.function.ToIntFunction;
import net.minecraft.network.chat.Component;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.player.Player;

/** Frosted-glass nametag rendered over the player in F5 (third person) and optionally over other players. */
public final class NameTagHud {
    static final String[] CHIPS={"Self (F5)","Players","Logo","Health"};
    static final String[] LABELS={"Scale","Height","Distance"};
    static final int[] MIN={60,0,8};
    static final int[] MAX={160,100,64};
    static final int[] INIT={100,42,32};
    static final String[] UNITS={"%"," cm"," m"};

    static final MenuIcon[] ICONS={MenuIcon.PERSON,MenuIcon.PLAYERS,MenuIcon.LOGO,MenuIcon.HEART};

    static final int STAGE_H=264, TILE_Y=438, DIALOG_H=710;
    static final int CHIP=7500, TRACK=7510, LESS=7520, MORE=7530;

    static volatile boolean enabled;
    static boolean effective() { return enabled && !ServerPolicy.current().blocks(TrackerDialog.Widget.NAMETAG); }
    static final boolean[] chips={true,true,true,true}; // 0=self F5, 1=other players, 2=logo, 3=health
    static final int[] values=INIT.clone();

    private static final int H=40, MAX_W=420;

    private static final HudSpace.Spot spot=new HudSpace.Spot();

    /** Everything that affects the pixels. */
    private record Look(String name,int health,int absorption,boolean light,int accent,boolean showLogo,boolean showHealth) implements ToIntFunction<Graphics2D> {
        @Override public int applyAsInt(Graphics2D g) { return paint(g,this); }
    }
    /** One tag with its own picture. It follows its player until that one is out of sight for a while. */
    private static final class Tag {
        final PaintedTexture picture=new PaintedTexture("nametag",MAX_W,H);
        double worldX,worldY,worldZ;
        String rawName;
        Look look;
        long seen;
        float x,y,scale,alpha;
    }
    private static final long KEEP=5_000_000_000L;
    private static final HashMap<UUID,Tag> tags=new HashMap<>();
    private static final ArrayList<Tag> visible=new ArrayList<>();

    private NameTagHud() {}

    static int rowY(int i) { return 532+64*i; }
    static boolean isTrack(int id) { return id>=TRACK && id<TRACK+LABELS.length; }

    private static boolean participant(Minecraft mc,Player player) {
        // A server can spawn a player model for a shop, then remove its temporary tab entry.
        String name=player.getGameProfile().name();
        if (name.isBlank() || name.indexOf('\u00a7')>=0) return false;
        var connection=mc.getConnection();
        if (connection==null) return false;
        var info=connection.getPlayerInfo(player.getUUID());
        return info!=null && (connection.getListedOnlinePlayers().contains(info) || info.getChatSession()!=null);
    }

    static boolean hidesVanilla(AvatarRenderState state) {
        var mc=Minecraft.getInstance();
        if (mc.level==null || mc.player==null) return false;
        if (state.id==mc.player.getId()) return chips[0];
        if (!chips[1] || state.isDiscrete || !(mc.level.getEntity(state.id) instanceof Player player)) return false;
        // Suppress the server's formatting-only placeholders, but leave named NPCs alone.
        if (player.getGameProfile().name().indexOf('\u00a7')>=0) return true;
        return participant(mc,player);
    }

    // Some servers attach a second, independent text display or invisible armour stand.
    // Require both the head location and the complete username, never just proximity.
    static boolean duplicate(EntityRenderState state,Component text) {
        if (text==null || visible.isEmpty()) return false;
        String label=null;
        for (int i=0;i<visible.size();i++) {
            var tag=visible.get(i);
            double dx=state.x-tag.worldX, dz=state.z-tag.worldZ, dy=state.y-tag.worldY;
            if (dx*dx+dz*dz>.36 || dy<-.25 || dy>3.5) continue;
            if (label==null) label=net.minecraft.util.StringUtil.stripColor(text.getString());
            if (containsName(label,tag.look.name) || (tag.rawName!=null && containsName(label,tag.rawName))) return true;
        }
        return false;
    }

    private static boolean containsName(String text,String name) {
        if (name.isEmpty()) return false;
        for (int i=text.indexOf(name);i>=0;i=text.indexOf(name,i+1)) {
            int end=i+name.length();
            if ((i==0 || !nameChar(text.charAt(i-1))) && (end==text.length() || !nameChar(text.charAt(end)))) return true;
        }
        return false;
    }

    private static boolean nameChar(char c) { return c=='_' || Character.isLetterOrDigit(c); }

    public static void render(GuiGraphicsExtractor g,DeltaTracker delta) {
        if (!effective() || KillDuel.alone()) {
            if (!tags.isEmpty()) resetRender();
            return;
        }
        visible.clear();
        var mc=Minecraft.getInstance();
        if (mc.level==null || mc.player==null || mc.gameRenderer.gameRenderState().guiRenderState.isHudHidden
                || mc.gui.screen() instanceof NovaScreen || mc.gui.screen() instanceof EnemyEditor) return;

        int gw=g.guiWidth(), gh=g.guiHeight();
        if (!HudSpace.begin(gw,gh)) return;
        float partial=delta.getGameTimeDeltaPartialTick(false);
        boolean thirdPerson=!mc.options.getCameraType().isFirstPerson();
        float heightOffset=values[1]*0.01f;
        double maxDistSq=(double)values[2]*values[2];
        float baseScale=EnemyHud.unit(gw,gh)*values[0]/100f;

        var style=HudSettings.style();
        boolean light=style.light();
        int accent=style.visibleAccent();
        long now=System.nanoTime();
        // Bound texture creation per frame, not the number of players that can have a tag.
        int creations=2;
        for (Player player:mc.level.players()) {
            boolean self=player==mc.player;
            if (self) {
                if (!chips[0] || !thirdPerson || Emotes.front()) continue;
            } else {
                if (!chips[1] || player.isRemoved() || !player.isAlive()
                        || player.isSpectator() || player.isInvisibleTo(mc.player)
                        // The game hides a sneaking player behind blocks, so this tag does not give them away either.
                        || player.isDiscrete()) continue;
            }
            var pos=player.getPosition(partial);
            boolean seen=HudSpace.at(pos.x,pos.y+player.getBbHeight()+heightOffset,pos.z,1.25f,spot);
            if (!self && spot.far*spot.far>maxDistSq || !seen) continue;
            float sx=spot.x, sy=spot.y, dist=(float)spot.far;
            float distScale=self?1f:Math.clamp(4.2f/Math.max(dist,3.5f),0.58f,1.05f);
            float alpha=self?1f:Math.clamp((values[2]-dist)/6f,0f,1f);
            if (alpha<=0.02f) continue;

            if (!self && (!participant(mc,player) || ServerPolicy.limited(TrackerDialog.Widget.NAMETAG) && !ServerPolicy.sees(mc.player,player))) continue;
            var id=player.getUUID();
            var tag=tags.get(id);
            if (tag==null) {
                if (creations==0) continue;
                creations--;
                tags.put(id,tag=new Tag());
            }
            tag.seen=now;
            tag.worldX=pos.x;
            tag.worldY=pos.y;
            tag.worldZ=pos.z;
            int hp=chips[3]?Math.round(player.getHealth()*10f):0;
            int abs=chips[3]?Math.round(player.getAbsorptionAmount()*10f):0;
            String raw=player.getGameProfile().name();
            tag.rawName=raw;
            String name=Panels.NAME_PROTECT.mask(NameProtect.NAMETAGS,raw);
            var look=tag.look;
            if (look==null || look.health!=hp || look.absorption!=abs || look.light!=light || look.accent!=accent
                    || look.showLogo!=chips[2] || look.showHealth!=chips[3] || !look.name.equals(name))
                tag.look=new Look(name,hp,abs,light,accent,chips[2],chips[3]);
            tag.x=sx;
            tag.y=sy;
            tag.scale=baseScale*distScale;
            tag.alpha=alpha;
        }

        boolean released=false;
        var iterator=tags.values().iterator();
        while (iterator.hasNext()) {
            var tag=iterator.next();
            if (tag.seen!=now) {
                if (!released && now-tag.seen>KEEP) {
                    tag.picture.release();
                    iterator.remove();
                    released=true;
                }
                continue;
            }
            var look=tag.look;
            tag.picture.request(look,look);
            if (!tag.picture.ready()) continue;
            visible.add(tag);
            int w=tag.picture.result();
            card(g,tag.picture,w,tag.x,tag.y,tag.scale,tag.alpha);
        }
    }

    private static void card(GuiGraphicsExtractor g,PaintedTexture picture,int w,float x,float bottom,float s,float alpha) {
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(x-w*0.5f*s,bottom-H*s).scale(s,s);
        g.nextStratum();
        TrackerGlass.card(pose,TrackerGlass.Card.TAG,w,alpha);
        g.nextStratum();
        picture.draw(g,w,H,Math.clamp(Math.round(alpha*255f),0,255));
        pose.popMatrix();
    }

    private static PaintedTexture sample;
    /** Your own tag above the model in the settings. The height and the size follow the sliders. */
    static void preview(GuiGraphicsExtractor g,double opacity) {
        if (sample==null) sample=new PaintedTexture("nametag",MAX_W,H);
        var style=HudSettings.style();
        var look=new Look(Panels.NAME_PROTECT.mask(NameProtect.NAMETAGS,Minecraft.getInstance().getUser().getName()),200,0,style.light(),style.visibleAccent(),chips[2],chips[3]);
        sample.request(look,look);
        if (!sample.ready()) return;
        float s=1.15f*values[0]/100f;
        float bottom=Math.max(HEAD_Y-values[1]*.65f,Menu.STAGE_Y+8+H*s);
        card(g,sample,sample.result(),TrackerDialog.W*.5f,bottom,s,(float)opacity);
    }
    static void releasePreview() {
        if (sample!=null) sample.release();
        sample=null;
    }
    /** The top of the head of the model on the stage, see EffectPreviews.person. */
    static final int HEAD_Y=Menu.STAGE_Y+STAGE_H-150;

    public static void resetRender() {
        releasePreview();
        visible.clear();
        for (var tag:tags.values()) tag.picture.release();
        tags.clear();
    }

    static int hit(double x,double y) {
        int option=Menu.optionAt(x,y,TILE_Y,CHIPS.length);
        if (option>=0) return CHIP+option;
        for (int i=0;i<LABELS.length;i++) {
            if (Math.abs(y-rowY(i))>27) continue;
            if (Math.abs(x-AuroraPanel.MINUS)<=20) return LESS+i;
            if (Math.abs(x-AuroraPanel.PLUS)<=20) return MORE+i;
            if (x>=AuroraPanel.START-18 && x<=AuroraPanel.END+18) return TRACK+i;
        }
        return -1;
    }

    static boolean set(int i,int next) {
        next=Math.clamp(next,MIN[i],MAX[i]);
        if (values[i]==next) return false;
        values[i]=next;
        return true;
    }

    static boolean drag(int id,double x) {
        int i=id-TRACK;
        if (i<0 || i>=LABELS.length) return false;
        double t=Math.clamp((x-AuroraPanel.START)/(AuroraPanel.END-AuroraPanel.START),0.,1.);
        return set(i,MIN[i]+(int)Math.round(t*(MAX[i]-MIN[i])));
    }

    static boolean adjust(int id,int delta) {
        int i=id>=MORE?id-MORE:id>=LESS?id-LESS:id-TRACK;
        if (i<0 || i>=LABELS.length) return false;
        int step=i==0?5:2;
        return set(i,values[i]+delta*step);
    }

    static void reset() {
        chips[0]=chips[1]=chips[2]=chips[3]=true;
        System.arraycopy(INIT,0,values,0,INIT.length);
    }

    private static int read(Properties p,String key,int fallback,int min,int max) {
        String raw=p.getProperty(key);
        if (raw==null) return fallback;
        try { return Math.clamp(Integer.parseInt(raw),min,max); }
        catch (NumberFormatException e) { return fallback; }
    }

    static void load(Properties p) {
        enabled=Boolean.parseBoolean(p.getProperty("nametag","false"));
        for (int i=0;i<CHIPS.length;i++)
            chips[i]=Boolean.parseBoolean(p.getProperty("nametag.chip"+i,"true"));
        for (int i=0;i<LABELS.length;i++)
            values[i]=read(p,"nametag.p"+i,INIT[i],MIN[i],MAX[i]);
    }

    static void save(Properties p) {
        p.setProperty("nametag",Boolean.toString(enabled));
        for (int i=0;i<CHIPS.length;i++) p.setProperty("nametag.chip"+i,Boolean.toString(chips[i]));
        for (int i=0;i<LABELS.length;i++) p.setProperty("nametag.p"+i,Integer.toString(values[i]));
    }

    /** Artwork thread. Returns the width of the tag. */
    private static int paint(Graphics2D g,Look look) {
        boolean light=look.light;
        var nameFont=HudPaint.font(Menu.SEMIBOLD,16f,look.name);
        var healthFont=Menu.SEMIBOLD.deriveFont(15f);
        String health=null;
        if (look.showHealth) {
            int total=look.health+look.absorption;
            health=total%10==0?Integer.toString(total/10):total/10+"."+total%10;
        }
        double name=HudPaint.width(g,nameFont,look.name),content=name;
        if (look.showLogo) content+=33;
        if (health!=null) content+=45+HudPaint.width(g,healthFont,health);
        int w=Math.min(TrackerGlass.Card.TAG.fit((int)Math.ceil(content)+28),MAX_W);

        double at=(w-content)*.5,cy=H*.5;
        if (look.showLogo) {
            NovaMark.draw(g,at+12.5,cy,25,light);
            at+=33;
        }
        HudPaint.text(g,nameFont,look.name,HudPaint.ink(light),at,cy);
        at+=name;
        if (health!=null) {
            HudPaint.slash(g,light,at+12,cy,9.5);
            int color=look.absorption>0?(light?0x986214:0xffdb79)
                    :look.health<=60?HudPaint.warning(light)
                    :look.health<=120?(light?0x915200:0xffca5c)
                    :(light?0x006a38:0x76f896);
            MenuIcon.HEART.draw(g,at+32,cy+.3,15,color);
            HudPaint.text(g,healthFont,health,color,at+45,cy);
        }
        return w;
    }
}
