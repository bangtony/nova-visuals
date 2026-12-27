package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.nio.ByteOrder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.render.TextureSetup;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.PlayerModelPart;
import org.joml.Matrix3x2f;

/** The compass moves around the rim while its text stays upright. */
final class MapLabels {
    private static final String[] DIRECTIONS={"N","E","S","W"};
    private static final int GOLD=0xffffd521;
    private static final float CENTER=Minimap.W*.5f;
    private static final Identifier ID=Identifier.fromNamespaceAndPath("nova_visuals","map_labels");
    private final Labels font=new Labels();
    private BlockPos last;
    private String coordinates;

    void draw(GuiGraphicsExtractor g,MapTerrain terrain,TextureSetup texture,float delta,int tint) {
        var mc=Minecraft.getInstance();
        var gui=mc.gameRenderer.gameRenderState().guiRenderState;
        var pose=new Matrix3x2f(g.pose());
        var bounds=new ScreenRectangle(-24,-24,Minimap.W+48,Minimap.H+48).transformMaxBounds(pose);
        Batch dots=null;
        if (!ServerPolicy.limited(TrackerDialog.Widget.MINIMAP)) for(var entity:mc.level.entitiesForRendering()) {
            if(!(entity instanceof Mob mob) || !mob.isAlive() || mob.isInvisibleTo(mc.player)) continue;
            var p=mob.getPosition(delta);
            float mx=terrain.screenX(p),my=terrain.screenY(p);
            if(Math.max(Math.abs(mx),Math.abs(my))>121 || mx*mx+my*my<13*13) continue;
            if(!terrain.nearSurface(p)) continue;
            if(dots==null) dots=new Batch(TrackerPipelines.minimap,texture,pose,bounds,GOLD&tint,128);
            dots.add(CENTER+mx-4,CENTER+my-4,8,0,1);
            if(dots.full()) break;
        }
        if(dots!=null) gui.addGuiElement(dots);
        if (!ServerPolicy.limited(TrackerDialog.Widget.MINIMAP)) heads(g,terrain,delta,tint);
        g.nextStratum();
        var pos=mc.player.blockPosition();
        if(!pos.equals(last)) {
            last=pos.immutable();
            coordinates=pos.getX()+", "+pos.getY()+", "+pos.getZ();
        }
        var text=new Batch(TrackerPipelines.text,font.texture,pose,bounds,tint,coordinates.length()+4);
        float unit=pose.m00()*mc.getWindow().getGuiScale();
        float dx=-terrain.sin,dz=-terrain.cos;
        for(String direction:DIRECTIONS) {
            float dy=dz*terrain.tiltCos;
            float radius=(CENTER-4)/Math.max(Math.abs(dx),Math.abs(dy));
            font.draw(text,direction,CENTER+dx*radius,CENTER+dy*radius,unit);
            float old=dx;
            dx=-dz;
            dz=old;
        }
        double glass=HudPiece.MAP.glass.covered();
        if(glass>0 && HudSettings.style().light() && tint>>>24==255) {
            // On a light card dark digits without an outline take their place.
            int ink=(int)Math.round(255*Math.min(1,glass));
            if(ink<255) {
                var bright=new Batch(TrackerPipelines.text,font.texture,pose,bounds,255-ink<<24|tint&0xffffff,coordinates.length());
                font.draw(bright,coordinates,CENTER,Minimap.W+19,unit);
                gui.addGuiElement(bright);
            }
            var dark=new Batch(TrackerPipelines.text,font.texture,pose,bounds,ink<<24|0x2b2d38,coordinates.length());
            dark.row=1;
            font.draw(dark,coordinates,CENTER,Minimap.W+19,unit);
            gui.addGuiElement(dark);
        } else font.draw(text,coordinates,CENTER,Minimap.W+19,unit);
        gui.addGuiElement(text);
    }

    private static final int HEAD=16,MOST_HEADS=48;
    /** The other players, each with the head of the own skin. Upright, like the text. */
    private static void heads(GuiGraphicsExtractor g,MapTerrain terrain,float delta,int tint) {
        var mc=Minecraft.getInstance();
        int left=MOST_HEADS;
        for(var player:mc.level.players()) {
            if(player==mc.player || !player.isAlive() || player.isSpectator() || player.isInvisibleTo(mc.player)) continue;
            var p=player.getPosition(delta);
            float mx=terrain.screenX(p),my=terrain.screenY(p);
            if(Math.max(Math.abs(mx),Math.abs(my))>117 || !terrain.nearSurface(p)) continue;
            if(left==MOST_HEADS) g.nextStratum();
            var skin=player instanceof AbstractClientPlayer client?client.getSkin():DefaultPlayerSkin.get(player.getUUID());
            var pose=g.pose();
            pose.pushMatrix();
            pose.translate(CENTER+mx,CENTER+my);
            // A thin frame keeps a dark head apart from dark ground.
            TrackerGlass.tile(pose,-HEAD/2-1,-HEAD/2-1,HEAD+2,HEAD+2,false,(tint>>>24)*3/4<<24|0x101014);
            // The picture of the face has a margin of its own.
            float s=HEAD/55f;
            pose.scale(s,s);
            g.blit(TrackerPipelines.face,skin.body().texturePath(),-40,-40,player.isModelPartShown(PlayerModelPart.HAT)?40:8,8,80,80,8,8,64,64,tint);
            pose.popMatrix();
            if(--left==0) break;
        }
    }

    // A separate GUI node for each overlapping glyph forces extra strata.
    // All quads in a batch use the same pose, colour, pipeline and texture.
    private static final class Batch implements GuiElementRenderState {
        private final RenderPipeline pipeline;
        private final TextureSetup texture;
        private final Matrix3x2f pose;
        private final ScreenRectangle bounds;
        private final int tint;
        private final int capacity;
        private float[] quads;
        private int used;
        /** Of the letters: with a dark outline or without one. */
        int row;

        Batch(RenderPipeline pipeline,TextureSetup texture,Matrix3x2f pose,ScreenRectangle bounds,int tint,int count) {
            this.pipeline=pipeline;
            this.texture=texture;
            this.pose=pose;
            this.bounds=bounds;
            this.tint=tint;
            capacity=count*5;
            quads=new float[Math.min(capacity,80)];
        }
        boolean full() { return used==capacity; }
        void add(float x,float y,float size,float u0,float u1) {
            if(used==quads.length) quads=java.util.Arrays.copyOf(quads,Math.min(capacity,used*2));
            quads[used++]=x;
            quads[used++]=y;
            quads[used++]=size;
            quads[used++]=u0;
            quads[used++]=u1;
        }
        public RenderPipeline pipeline() { return pipeline; }
        public TextureSetup textureSetup() { return texture; }
        public ScreenRectangle bounds() { return bounds; }
        public ScreenRectangle scissorArea() { return null; }
        public void buildVertices(VertexConsumer out) {
            boolean letters=pipeline!=TrackerPipelines.minimap;
            float v=letters?row*.5f:1,low=letters?v+.5f:0;
            for(int i=0;i<used;i+=5) {
                float x=quads[i],y=quads[i+1],s=quads[i+2],u=quads[i+3],end=quads[i+4];
                out.addVertexWith2DPose(pose,x,y).setUv(u,v).setColor(tint);
                out.addVertexWith2DPose(pose,x,y+s).setUv(u,low).setColor(tint);
                out.addVertexWith2DPose(pose,x+s,y+s).setUv(end,low).setColor(tint);
                out.addVertexWith2DPose(pose,x+s,y).setUv(end,v).setColor(tint);
            }
        }
    }

    /** Any thread. */
    static void warmUp() { Labels.Painted.GLYPHS.advance.clone(); }

    void close() { Minecraft.getInstance().getTextureManager().release(ID); }

    // Both the preview and HUD use the same atlas, including negative coordinates.
    private static final class Labels extends DynamicTexture {
        private static final String SYMBOLS="0123456789-,NEWS ";
        private static final int CELL=32,WIDTH=CELL*SYMBOLS.length(),SAMPLES=3;
        private final float[] advance=Painted.GLYPHS.advance;

        private final TextureSetup texture;

        // The glyphs never change. The first picture is painted while the game starts.
        private record Glyphs(int[] pixels,float[] advance) {}
        private static final class Painted { static final Glyphs GLYPHS=paint(); }

        private static Glyphs paint() {
            var advance=new float[SYMBOLS.length()];
            var image=new BufferedImage(WIDTH*SAMPLES,2*CELL*SAMPLES,BufferedImage.TYPE_INT_ARGB_PRE);
            var g=image.createGraphics();
            try {
                g.scale(SAMPLES,SAMPLES);
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
                g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL,RenderingHints.VALUE_STROKE_PURE);
                g.setFont(Menu.SEMIBOLD.deriveFont(20f));
                g.setStroke(new BasicStroke(3.6f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                for(int i=0;i<SYMBOLS.length();i++) {
                    var glyph=g.getFont().createGlyphVector(g.getFontRenderContext(),SYMBOLS.substring(i,i+1));
                    advance[i]=glyph.getGlyphMetrics(0).getAdvance();
                    var shape=glyph.getOutline(i*CELL+(CELL-advance[i])*.5f,CELL*.5f+7);
                    g.setColor(new Color(0,0,0,170));
                    g.draw(shape);
                    g.setColor(Color.WHITE);
                    g.fill(shape);
                    g.translate(0,CELL);
                    g.fill(shape);
                    g.translate(0,-CELL);
                }
            } finally { g.dispose(); }
            int[] pixels=((DataBufferInt)image.getRaster().getDataBuffer()).getData();
            for(int i=0;i<pixels.length;i++) pixels[i]=Integer.rotateLeft(pixels[i],8);
            return new Glyphs(pixels,advance);
        }

        Labels() {
            super("Nova map labels",WIDTH*SAMPLES,2*CELL*SAMPLES,false);
            sampler=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
            getPixels().getPixelBytes().order(ByteOrder.BIG_ENDIAN).asIntBuffer().put(Painted.GLYPHS.pixels);
            Minecraft.getInstance().getTextureManager().register(ID,this);
            upload();
            texture=TextureSetup.singleTexture(getTextureView(),sampler);
        }

        void draw(Batch batch,String text,float x,float y,float unit) {
            float width=0;
            for(int i=0;i<text.length();i++) width+=advance[SYMBOLS.indexOf(text.charAt(i))];
            float scale=Math.min(1.42f,Math.max(1,.68f/unit));
            scale=Math.min(scale,(Minimap.W-8)/width);
            x-=width*.5f*scale;
            y-=CELL*.5f*scale;
            for(int i=0;i<text.length();i++) {
                int index=SYMBOLS.indexOf(text.charAt(i));
                if(text.charAt(i)!=' ')
                    batch.add(x+(advance[index]-CELL)*.5f*scale,y,CELL*scale,
                            (float)(index*CELL)/WIDTH,(float)((index+1)*CELL)/WIDTH);
                x+=advance[index]*scale;
            }
        }
    }
}
