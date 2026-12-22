package nova.visuals;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.ByteOrder;
import java.util.Properties;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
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
    private static final Identifier ID=Identifier.fromNamespaceAndPath("nova_visuals","nametag_atlas");

    private static final Matrix4f proj=new Matrix4f(), clip=new Matrix4f();
    private static final Vector4f tmp=new Vector4f();
    private static Vec3 cameraPos=Vec3.ZERO;
    private static boolean hasMatrix;

    private record Entry(String name,int hpTenths,int absTenths,float sx,float sy,float scale,float alpha) {}
    private static final Entry[] drawn=new Entry[MAX_SLOTS];
    private static final int[] widths=new int[MAX_SLOTS];
    private static TagAtlas atlas;
    private static String lastAtlasKey="";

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
        if (!enabled || !hasMatrix) return;
        var mc=Minecraft.getInstance();
        if (mc.level==null || mc.player==null || mc.gameRenderer.gameRenderState().guiRenderState.isHudHidden
                || mc.gui.screen() instanceof NovaScreen || mc.gui.screen() instanceof EnemyEditor) return;

        float partial=delta.getGameTimeDeltaPartialTick(false);
        boolean thirdPerson=!mc.options.getCameraType().isFirstPerson();
        float heightOffset=values[1]*0.01f;
        double maxDistSq=(double)values[2]*values[2];
        int gw=g.guiWidth(), gh=g.guiHeight();
        float baseScale=EnemyHud.unit(gw,gh)*values[0]/100f;

        int count=0;
        for (Player player:mc.level.players()) {
            if (count>=MAX_SLOTS) break;
            boolean self=player==mc.player;
            if (self) {
                if (!chips[0] || !thirdPerson) continue;
            } else {
                if (!chips[1] || player.isRemoved() || !player.isAlive()
                        || player.isSpectator() || player.isInvisibleTo(mc.player)) continue;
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
            drawn[count++]=new Entry(player.getName().getString(),hp,abs,sx,sy,baseScale*distScale,alpha);
        }
        if (count==0) return;

        var style=HudSettings.style();
        boolean light=style.light();
        int accent=style.visibleAccent();
        boolean showLogo=chips[2], showHp=chips[3];

        var kb=new StringBuilder(128).append(light?'L':'D').append('|').append(accent)
                .append('|').append(showLogo?'1':'0').append(showHp?'1':'0');
        for (int i=0;i<count;i++) {
            var e=drawn[i];
            kb.append('|').append(e.name).append(':').append(e.hpTenths).append(':').append(e.absTenths);
        }
        String key=kb.toString();
        if (atlas==null) atlas=new TagAtlas();
        if (!key.equals(lastAtlasKey)) {
            atlas.repaint(drawn,count,widths,light,accent,showLogo,showHp);
            lastAtlasKey=key;
        }

        var pose=g.pose();
        for (int i=0;i<count;i++) {
            var e=drawn[i];
            int w=widths[i];
            float s=e.scale;
            pose.pushMatrix();
            pose.translate(e.sx-w*0.5f*s,e.sy-H*s).scale(s,s);
            g.nextStratum();
            TrackerGlass.pill(pose,w,e.alpha);
            g.nextStratum();
            int a=Math.clamp(Math.round(e.alpha*255f),0,255);
            g.blit(TrackerPipelines.text,ID,0,0,0,i*H,w,H,w,H,MAX_W,H*MAX_SLOTS,(a<<24)|0xffffff);
            pose.popMatrix();
        }
    }

    public static void resetRender() {
        hasMatrix=false;
        if (atlas!=null) Minecraft.getInstance().getTextureManager().release(ID);
        atlas=null;
        lastAtlasKey="";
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

    private static final class TagAtlas extends DynamicTexture {
        private final BufferedImage image=new BufferedImage(MAX_W*2,H*MAX_SLOTS*2,BufferedImage.TYPE_INT_ARGB_PRE);
        private final int[] abgr=new int[MAX_W*2*H*MAX_SLOTS*2];

        TagAtlas() {
            super("Nova nametags",MAX_W*2,H*MAX_SLOTS*2,false);
            sampler=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
            Minecraft.getInstance().getTextureManager().register(ID,this);
        }

        void repaint(Entry[] entries,int count,int[] outW,boolean light,int accent,boolean showLogo,boolean showHp) {
            var g=image.createGraphics();
            try {
                g.setComposite(AlphaComposite.Clear);
                g.fillRect(0,0,image.getWidth(),image.getHeight());
                g.setComposite(AlphaComposite.SrcOver);
                g.scale(2,2);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);

                Font nameFont=Menu.SEMIBOLD.deriveFont(14.5f);
                Font hpFont=Menu.MEDIUM.deriveFont(13f);
                FontMetrics fmName=g.getFontMetrics(nameFont);
                FontMetrics fmHp=g.getFontMetrics(hpFont);
                int nameInk=light?0x1c1e2c:0xf4f5fa;
                int divInk=light?0x669aa0b8:0x55787e99;

                for (int i=0;i<count;i++) {
                    var e=entries[i];
                    int y0=i*H;
                    String hpStr=null;
                    if (showHp) {
                        int total=e.hpTenths+e.absTenths;
                        hpStr=(total%10==0?Integer.toString(total/10):(total/10)+"."+(total%10))+" HP";
                    }
                    int w=14*2+fmName.stringWidth(e.name);
                    if (showLogo) w+=28;
                    if (hpStr!=null) w+=18+fmHp.stringWidth(hpStr);
                    w=Math.clamp((w+1)&~1,60,MAX_W);
                    outW[i]=w;

                    float cursor=14f;
                    if (showLogo) {
                        float cx=cursor+10f, cy=y0+H*0.5f;
                        g.setPaint(new RadialGradientPaint(cx,cy,18f,new float[]{0f,1f},
                                new Color[]{new Color(0x66000000|(accent&0xffffff),true),new Color(accent&0xffffff,true)}));
                        g.fillOval((int)(cx-18),(int)(cy-18),36,36);
                        NovaMark.draw(g,cx,cy,21,light);
                        cursor+=28f;
                    }

                    g.setFont(nameFont);
                    g.setColor(new Color(nameInk));
                    int nameBase=y0+Math.round((H+fmName.getAscent()-fmName.getDescent())*0.5f);
                    g.drawString(e.name,cursor,nameBase);
                    cursor+=fmName.stringWidth(e.name);

                    if (hpStr!=null) {
                        float dx=cursor+9f;
                        g.setColor(new Color(divInk,true));
                        g.setStroke(new BasicStroke(1.2f));
                        g.drawLine(Math.round(dx),y0+12,Math.round(dx),y0+H-12);
                        cursor+=18f;

                        int hpInk=e.absTenths>0?(light?0xb87600:0xffd35c)
                                :e.hpTenths<=60?(light?0xb41932:0xff777a)
                                :e.hpTenths<=120?(light?0x915200:0xffca5c)
                                :(light?0x006a38:0x76f896);
                        g.setFont(hpFont);
                        g.setColor(new Color(hpInk));
                        int hpBase=y0+Math.round((H+fmHp.getAscent()-fmHp.getDescent())*0.5f);
                        g.drawString(hpStr,cursor,hpBase);
                    }
                }
            } finally { g.dispose(); }

            int[] pixels=((DataBufferInt)image.getRaster().getDataBuffer()).getData();
            for (int i=0;i<pixels.length;i++) {
                int c=pixels[i];
                int a=(c>>>24)&255, r=(c>>>16)&255, gr=(c>>>8)&255, b=c&255;
                abgr[i]=(a<<24)|(b<<16)|(gr<<8)|r;
            }
            getPixels().getPixelBytes().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer().put(abgr);
            upload();
        }
    }
}
