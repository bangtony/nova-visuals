package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import java.awt.*;
import java.util.ArrayList;
import java.util.Properties;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** Frosted-glass nametag rendered over the player in F5 (third person) and optionally over other players. */
public final class NameTagHud {
    static final String[] CHIPS={"Self (F5)","Players","Logo","Health"};
    static final String[] LABELS={"Scale","Height","Distance"};
    static final int[] MIN={60,0,8};
    static final int[] MAX={160,100,64};
    static final int[] INIT={100,42,32};
    static final String[] UNITS={"%"," cm"," m"};

    static final int DIALOG_H=442, CHIP_Y=150;
    static final int CHIP=7500, TRACK=7510, LESS=7520, MORE=7530;

    static volatile boolean enabled;
    static final boolean[] chips={true,true,true,true}; // 0=self F5, 1=other players, 2=logo, 3=health
    static final int[] values=INIT.clone();

    private static final int H=40, MAX_W=420, MAX_SLOTS=8;

    private static final Matrix4f proj=new Matrix4f(), clip=new Matrix4f();
    private static final Vector4f tmp=new Vector4f();
    private static Vec3 cameraPos=Vec3.ZERO;
    private static boolean hasMatrix;

    /** Everything that affects the pixels. */
    private record Look(String name,int health,int absorption,boolean light,int accent,boolean showLogo,boolean showHealth) {}
    /** One tag with its own picture. It follows its player until that one is out of sight for a while. */
    private static final class Tag {
        int owner;
        PaintedTexture picture;
        Look look;
        long seen;
        float x,y,scale,alpha;
    }
    private static final long KEEP=5_000_000_000L;
    private static final ArrayList<Tag> tags=new ArrayList<>(MAX_SLOTS);

    private NameTagHud() {}

    static int chipX(int i) { return 119+174*i; }
    static int rowY(int i) { return 242+64*i; }
    static boolean isTrack(int id) { return id>=TRACK && id<TRACK+LABELS.length; }

    public static void projection(Matrix4f matrix) {
        if (!enabled) return;
        proj.set(matrix);
    }

    public static void captureView(LevelRenderState state) {
        if (!enabled) { hasMatrix=false; return; }
        var view=RenderSystem.getModelViewMatrixCopy();
        clip.set(proj).mul(view);
        cameraPos=state.cameraRenderState.pos;
        hasMatrix=true;
    }

    public static void render(GuiGraphicsExtractor g,DeltaTracker delta) {
        if (!enabled) {
            if (!tags.isEmpty()) resetRender();
            return;
        }
        if (!hasMatrix) return;
        var mc=Minecraft.getInstance();
        if (mc.level==null || mc.player==null || mc.gameRenderer.gameRenderState().guiRenderState.isHudHidden
                || mc.gui.screen() instanceof NovaScreen || mc.gui.screen() instanceof EnemyEditor) return;

        float partial=delta.getGameTimeDeltaPartialTick(false);
        boolean thirdPerson=!mc.options.getCameraType().isFirstPerson();
        float heightOffset=values[1]*0.01f;
        double maxDistSq=(double)values[2]*values[2];
        int gw=g.guiWidth(), gh=g.guiHeight();
        float baseScale=EnemyHud.unit(gw,gh)*values[0]/100f;

        var style=HudSettings.style();
        boolean light=style.light();
        int accent=style.visibleAccent();
        long now=System.nanoTime();
        int count=0;
        for (Player player:mc.level.players()) {
            if (count>=MAX_SLOTS) break;
            boolean self=player==mc.player;
            if (self) {
                if (!chips[0] || !thirdPerson) continue;
            } else {
                if (!chips[1] || player.isRemoved() || !player.isAlive()
                        || player.isSpectator() || player.isInvisibleTo(mc.player)
                        // The game hides a sneaking player behind blocks, so this tag does not give them away either.
                        || player.isDiscrete()) continue;
            }
            var pos=player.getPosition(partial);
            double wx=pos.x, wy=pos.y+player.getBbHeight()+heightOffset, wz=pos.z;
            double dx=wx-cameraPos.x, dy=wy-cameraPos.y, dz=wz-cameraPos.z;
            double distSq=dx*dx+dy*dy+dz*dz;
            if (!self && distSq>maxDistSq) continue;

            tmp.set((float)dx,(float)dy,(float)dz,1f).mul(clip);
            if (tmp.w<=0.08f) continue;
            float ndcX=tmp.x/tmp.w, ndcY=tmp.y/tmp.w;
            if (Math.abs(ndcX)>1.25f || Math.abs(ndcY)>1.25f) continue;

            float sx=(ndcX*0.5f+0.5f)*gw;
            float sy=(0.5f-ndcY*0.5f)*gh;
            float dist=(float)Math.sqrt(distSq);
            float distScale=self?1f:Math.clamp(4.2f/Math.max(dist,3.5f),0.58f,1.05f);
            float alpha=self?1f:Math.clamp((values[2]-dist)/6f,0f,1f);
            if (alpha<=0.02f) continue;

            int hp=Math.round(player.getHealth()*10f);
            int abs=Math.round(player.getAbsorptionAmount()*10f);
            var tag=tag(player.getId(),now);
            if (tag==null) break;
            count++;
            String name=player.getName().getString();
            var look=tag.look;
            if (look==null || look.health!=hp || look.absorption!=abs || look.light!=light || look.accent!=accent
                    || look.showLogo!=chips[2] || look.showHealth!=chips[3] || !look.name.equals(name))
                tag.look=new Look(name,hp,abs,light,accent,chips[2],chips[3]);
            tag.x=sx;
            tag.y=sy;
            tag.scale=baseScale*distScale;
            tag.alpha=alpha;
        }

        var pose=g.pose();
        for (int i=tags.size()-1;i>=0;i--) {
            var tag=tags.get(i);
            if (tag.seen!=now) {
                if (now-tag.seen>KEEP) {
                    tag.picture.release();
                    tags.remove(i);
                }
                continue;
            }
            var look=tag.look;
            tag.picture.request(look,paper->paint(paper,look));
            if (!tag.picture.ready()) continue;
            int w=tag.picture.result();
            float s=tag.scale;
            pose.pushMatrix();
            pose.translate(tag.x-w*0.5f*s,tag.y-H*s).scale(s,s);
            g.nextStratum();
            TrackerGlass.pill(pose,w,tag.alpha);
            g.nextStratum();
            tag.picture.draw(g,w,H,Math.clamp(Math.round(tag.alpha*255f),0,255));
            pose.popMatrix();
        }
    }

    /** The tag of this player. A new one replaces the tag of somebody who is not on the screen. */
    private static Tag tag(int owner,long now) {
        Tag free=null;
        for (int i=0;i<tags.size();i++) {
            var tag=tags.get(i);
            if (tag.owner==owner) {
                tag.seen=now;
                return tag;
            }
            if (tag.seen!=now && (free==null || tag.seen<free.seen)) free=tag;
        }
        if (tags.size()<MAX_SLOTS) {
            free=new Tag();
            tags.add(free);
        } else if (free==null) return null;
        else free.picture.release();
        free.picture=new PaintedTexture("nametag",MAX_W,H);
        free.owner=owner;
        free.look=null;
        free.seen=now;
        return free;
    }

    public static void resetRender() {
        hasMatrix=false;
        for (var tag:tags) tag.picture.release();
        tags.clear();
    }

    static int hit(double x,double y) {
        if (Math.abs(y-CHIP_Y)<=28) {
            for (int i=0;i<CHIPS.length;i++) if (Math.abs(x-chipX(i))<82) return CHIP+i;
        }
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
        int accent=look.accent&0xffffff;
        Font nameFont=Menu.SEMIBOLD.deriveFont(14.5f);
        Font hpFont=Menu.MEDIUM.deriveFont(13f);
        FontMetrics fmName=g.getFontMetrics(nameFont);
        FontMetrics fmHp=g.getFontMetrics(hpFont);
        String hpStr=null;
        if (look.showHealth) {
            int total=look.health+look.absorption;
            hpStr=(total%10==0?Integer.toString(total/10):(total/10)+"."+(total%10))+" HP";
        }
        int w=14*2+fmName.stringWidth(look.name);
        if (look.showLogo) w+=28;
        if (hpStr!=null) w+=18+fmHp.stringWidth(hpStr);
        w=Math.clamp((w+1)&~1,60,MAX_W);

        float cursor=14f;
        if (look.showLogo) {
            float cx=cursor+10f, cy=H*0.5f;
            g.setPaint(new RadialGradientPaint(cx,cy,18f,new float[]{0f,1f},
                    new Color[]{new Color(0x66000000|accent,true),new Color(accent,true)}));
            g.fillOval((int)(cx-18),(int)(cy-18),36,36);
            NovaMark.draw(g,cx,cy,21,light);
            cursor+=28f;
        }

        g.setFont(nameFont);
        g.setColor(new Color(light?0x1c1e2c:0xf4f5fa));
        g.drawString(look.name,cursor,Math.round((H+fmName.getAscent()-fmName.getDescent())*0.5f));
        cursor+=fmName.stringWidth(look.name);

        if (hpStr!=null) {
            float dx=cursor+9f;
            g.setColor(new Color(light?0x669aa0b8:0x55787e99,true));
            g.setStroke(new BasicStroke(1.2f));
            g.drawLine(Math.round(dx),12,Math.round(dx),H-12);
            cursor+=18f;
            g.setFont(hpFont);
            g.setColor(new Color(look.absorption>0?(light?0xb87600:0xffd35c)
                    :look.health<=60?(light?0xb41932:0xff777a)
                    :look.health<=120?(light?0x915200:0xffca5c)
                    :(light?0x006a38:0x76f896)));
            g.drawString(hpStr,cursor,Math.round((H+fmHp.getAscent()-fmHp.getDescent())*0.5f));
        }
        return w;
    }
}
