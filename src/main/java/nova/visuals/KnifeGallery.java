package nova.visuals;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import org.joml.Matrix3x2f;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** One transparent, depth-tested atlas for the live inspection view and three thumbnails. */
final class KnifeGallery {
    static final int ROTATE=4000,SPIN=4001,EQUIP=4002,MODEL=4010;
    static final int LEFT=26,TOP=194,WIDTH=708,STAGE=400,CARD_Y=610,CARD_W=226,CARD_H=178,BTN_Y=808;
    private static final int W=1152,H=768,MAIN=546;
    private static KnifeGallery atlas;
    private static long spinStart;
    private static float yaw,pitch;
    private final TextureTarget target=new TextureTarget("Nova knives",W,H,GpuFormat.RGBA8_UNORM,GpuFormat.D32_FLOAT);
    private final TextureSetup texture=TextureSetup.singleTexture(target.getColorTextureView(),
            RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
    private final Matrix4f projection=new Matrix4f(),view=new Matrix4f();
    private final PoseStack swing=new PoseStack();
    private int tab;
    private boolean pending,hero;
    private long lastUse;

    static int cardX(int i) { return LEFT+(CARD_W+15)*i; }
    static int hit(double x,double y) {
        if (x<LEFT || x>LEFT+WIDTH) return -1;
        if (y>=TOP && y<TOP+STAGE) return ROTATE;
        if (y>=CARD_Y && y<CARD_Y+CARD_H)
            for(int i=0;i<3;i++) if(x>=cardX(i) && x<cardX(i)+CARD_W) return MODEL+i;
        if (y>=BTN_Y && y<BTN_Y+75) return x<306?SPIN:x>=382?EQUIP:-1;
        return -1;
    }
    static void rotate(double dx,double dy) {
        yaw+=(float)dx*.011f;
        pitch=Math.clamp(pitch+(float)dy*.009f,-1.52f,1.52f);
    }
    static void spin() {
        if (KnifeMotion.seconds(spinStart,Hands.style)>=KnifeMotion.duration(Hands.style)) spinStart=System.nanoTime();
    }
    /** The knife in the hand of the studio turns together with the one in this window. */
    static float spinAngle(int i) { return (i==0?-1:1)*KnifeMotion.angle(i,KnifeMotion.seconds(spinStart,i)); }
    static void select(int action) {
        if (action==SPIN) { spin(); return; }
        if (action==EQUIP) Hands.enabled=true;
        else if (action>=MODEL && action<MODEL+Hands.NAMES.length) {
            Hands.style=action-MODEL;
            pitch=yaw=0;
            spinStart=0;
        } else return;
        HudSettings.save();
    }
    static void submit(GuiGraphicsExtractor g,int alpha,int tab,int fold) {
        if (atlas==null) atlas=new KnifeGallery();
        atlas.pending=true;
        atlas.tab=tab;
        var pose=new Matrix3x2f(g.pose());
        if (tab>0) {
            atlas.hero=true;
            atlas.blit(pose,alpha,32,HandsPanel.STAGE_Y,696,HandsPanel.STAGE_H,0,0,W,MAIN);
            return;
        }
        atlas.hero=fold==0;
        if (atlas.hero) atlas.blit(pose,alpha,LEFT+6,TOP+54,WIDTH-12,316,0,0,W,MAIN);
        pose.translate(0,-fold);
        for(int i=0;i<3;i++)
            atlas.blit(pose,alpha,cardX(i)+7,CARD_Y+5,CARD_W-14,122,i*W/3,MAIN,W/3,H-MAIN);
    }
    private void blit(Matrix3x2f pose,int alpha,int x,int y,int w,int h,int u,int v,int sx,int sy) {
        Minecraft.getInstance().gameRenderer.gameRenderState().guiRenderState.addGuiElement(
            new BlitRenderState(TrackerPipelines.text,texture,pose,x,y,x+w,y+h,
                (u+.5f)/W,(u+sx-.5f)/W,(v+sy-.5f)/H,(v+.5f)/H,alpha<<24|0xffffff,null));
    }
    static void renderPending() {
        if(atlas==null) return;
        if (!atlas.pending) {
            if(System.nanoTime()-atlas.lastUse>12_000_000_000L) release();
            return;
        }
        atlas.pending=false;
        atlas.lastUse=System.nanoTime();
        if (Hands.prepare(true)) atlas.render();
    }
    private void render() {
        float phase=(System.nanoTime()%6_283_185_307L)*1e-9f;
        try(var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                ()->"Nova knife gallery",target.getColorTextureView(),Optional.of(new Vector4f(0,0,0,0)),
                target.getDepthTextureView(),OptionalDouble.of(0.))) {
            if (tab>0) { stage(pass,Hands.style); return; }
            if (hero) tile(pass,Hands.style,true,phase);
            for(int i=0;i<3;i++) tile(pass,i,false,phase);
        }
    }
    private void tile(RenderPass pass,int i,boolean hero,float phase) {
        int w=hero?W:W/3, h=hero?MAIN:H-MAIN,x=hero?0:i*w,y=hero?0:MAIN;
        float t=KnifeMotion.seconds(hero?spinStart:0,i);
        float angle=KnifeMotion.angle(i,t);
        float turning=KnifeMotion.ease(.02f,.133f,t)-KnifeMotion.ease(i==0?.347f:.49f,i==0?.48f:.635f,t);
        if(i==0) turning+=KnifeMotion.ease(.61f,.773f,t)-KnifeMotion.ease(1.08f,1.224f,t);
        float tilt=KnifeMotion.ease(.57f,.97f,t)-KnifeMotion.ease(1.1f,1.53f,t);
        float u=hero?yaw:0,v=hero?pitch:0;
        float zoom=(i==0?4.18f:i==1?3.53f:3.36f)*(1-.50f*turning);
        float sx=w*zoom,sy=h*zoom*(hero?(WIDTH-12)/316f:(CARD_W-14)/122f);
        projection.identity().m00(2*sx/W).m11(2*sy/H).m22(.8f)
            .m30((2f*x+w)/W-1).m31((2f*y+h)/H-1).m32(.65f);
        view.identity().rotateY(u-.18f+.27f*(float)Math.sin(phase+i)+(i==0?2.72f*KnifeMotion.closeUp(t):0))
            .rotateX(v+.19f+.13f*(float)Math.sin(2*phase+i)+.28f*turning-.76f*tilt)
            .rotateZ((i==0?.20f:-.26f)+(i==0?-angle:angle))
            .translate(i==0?.017f:i==1?.056f:.062f,i==0?-.026f:0,0);
        pass.enableScissor(x,y,w,h);
        pass.setUniform("Projection",RenderSystem.getDynamicUniforms().writeTransform(projection).slice(0,64));
        Hands.draw(pass,view,i,true);
    }
    /** The knife with the settings of the open tab: its place in the hand, the swing or the way it moves. */
    private void stage(RenderPass pass,int i) {
        double now=System.nanoTime()%60_000_000_000L*1e-9;
        view.identity();
        float angle=0;
        if (tab==1) {
            int base=HandsPanel.handTab==0?0:HandsPanel.POS_COUNT;
            float side=HandsPanel.handTab==0?1:-1;
            var p=HandsPanel.PARAMS;
            view.translate(p[base].value*.0014f*side,p[base+1].value*.00036f,0)
                .rotateY((float)Math.toRadians(p[base+5].value)*side)
                .rotateX((float)Math.toRadians(p[base+4].value))
                .rotateZ((float)Math.toRadians(p[base+6].value)*side)
                .scale(p[base+3].value*.01f*(1+p[base+2].value*.003f));
            if (side<0) view.rotateY((float)Math.PI);
        } else if (tab==2) {
            // Half the speed of a real hit, then a short rest.
            double length=.6/(HandsPanel.Param.SWING_SPEED.value*.01);
            float phase=(float)Math.min(1,now%(length+.9)/length);
            swing.setIdentity();
            HandsPanel.swing(phase>=1?0:phase,swing,1);
            view.set(swing.last().pose());
            view.m30(view.m30()*.16f).m31(view.m31()*.10f).m32(0);
        } else {
            float bob=HandsPanel.walkBobFactor(),sway=HandsPanel.Param.CAMERA_SWAY.value*.01f;
            float run=(float)(.5-.5*Math.cos(now*.9))*HandsPanel.sprintFactor();
            view.translate((float)(Math.sin(now*6)*.012*bob+Math.sin(now*1.7)*.035*sway),
                    (float)(-Math.abs(Math.cos(now*6))*.007*bob),0)
                .rotateZ(-.42f*run).rotateY((float)Math.cos(now*1.7)*.30f*sway);
            long time=System.nanoTime();
            angle=KnifeMotion.angle(i,KnifeMotion.seconds(time-time%5_000_000_000L,i,HandsPanel.inspectSpeed()));
        }
        view.scale(HandsPanel.knifeScale());
        float zoom=(i==0?2.05f:1.80f)*(tab==3?.80f:1);
        projection.identity().m00(2*zoom).m11(2f*MAIN*zoom*696/HandsPanel.STAGE_H/H).m22(.8f).m31((float)MAIN/H-1).m32(.65f);
        view.rotateY(-.18f).rotateX(.19f).rotateZ((i==0?.20f:-.26f)+(i==0?-angle:angle))
            .translate(i==0?.017f:i==1?.056f:.062f,i==0?-.026f:0,0);
        pass.enableScissor(0,0,W,MAIN);
        pass.setUniform("Projection",RenderSystem.getDynamicUniforms().writeTransform(projection).slice(0,64));
        Hands.draw(pass,view,i,true);
    }
    static void release() {
        if(atlas!=null) atlas.target.destroyBuffers();
        atlas=null;
    }
}
