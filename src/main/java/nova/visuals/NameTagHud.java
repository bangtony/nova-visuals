package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.Properties;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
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

    static final MenuIcon[] ICONS={MenuIcon.PERSON,MenuIcon.PLAYERS,MenuIcon.LOGO,MenuIcon.HEART};

    static final int STAGE_H=264, TILE_Y=438, DIALOG_H=710;
    static final int CHIP=7500, TRACK=7510, LESS=7520, MORE=7530;

    static volatile boolean enabled;
    static final boolean[] chips={true,true,true,true}; // 0=self F5, 1=other players, 2=logo, 3=health
    static final int[] values=INIT.clone();

    private static final int H=40, MAX_W=420, MAX_SLOTS=8;

    private static final Matrix4f proj=new Matrix4f(), clip=new Matrix4f(), bob=new Matrix4f();
    private static final Vector4f tmp=new Vector4f();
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

    static int rowY(int i) { return 532+64*i; }
    static boolean isTrack(int id) { return id>=TRACK && id<TRACK+LABELS.length; }

    static boolean hidesVanilla(AvatarRenderState state) {
        if (!enabled || state==null) return false;
        var mc=Minecraft.getInstance();
        if (mc.player==null) return false;
        if (state.id==mc.player.getId()) return chips[0];
        return chips[1] && !state.isDiscrete;
    }

    public static void projection(Matrix4f matrix) {
        if (!enabled) return;
        proj.set(matrix);
    }

    public static void captureView(LevelRenderState state) {
        if (!enabled) { hasMatrix=false; return; }
        // The bobbing alone. It is added while the world is drawn, after the HUD of the same frame.
        state.cameraRenderState.projectionMatrix.invert(bob).mul(proj);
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

        // The camera of this very frame. With the previous one the tag would trail behind the head on every turn.
        var camera=mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState;
        if (!camera.initialized) return;
        clip.set(camera.projectionMatrix).mul(bob).mul(camera.viewRotationMatrix);
        var cameraPos=camera.pos;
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
        var look=new Look(Minecraft.getInstance().getUser().getName(),200,0,style.light(),style.visibleAccent(),chips[2],chips[3]);
        sample.request(look,paper->paint(paper,look));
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
        releasePreview();
        for (var tag:tags) tag.picture.release();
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
