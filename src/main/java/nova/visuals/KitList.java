package nova.visuals;

import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.item.ItemStack;

/** Inventory and storage share a scrollable summary. Counts are shortages across the entire kit. */
final class KitList {
    static final int SAVE=1,ARRANGE=2;
    private static final int WIDTH=252,ROW=36,HEADER=42,ACTIONS=48,LIMIT=8;
    private final HudItems icons=new HudItems(LIMIT);
    private final Quads pen=new Quads();
    private final ItemStack[] seen=new ItemStack[LIMIT];
    private final String[] names=new String[LIMIT],counts=new String[LIMIT];
    private float x,y,scale;
    private int first,visible,size,height;
    private boolean own,saved;

    void clear() {
        first=height=0;
        java.util.Arrays.fill(seen,null);
        icons.clear();
    }
    int at(double mx,double my) {
        if (height==0 || mx<x || mx>=x+WIDTH*scale || my<y || my>=y+height*scale) return -1;
        float px=(float)(mx-x)/scale,py=(float)(my-y)/scale;
        if (own && py>=HEADER && py<HEADER+ACTIONS-6 && px>=8 && px<WIDTH-8) {
            if (!saved || px<WIDTH/2-3) return SAVE;
            if (px>=WIDTH/2+3) return ARRANGE;
        }
        return 0;
    }
    boolean scroll(double mx,double my,double delta) {
        if (at(mx,my)<0) return false;
        first=Math.clamp(first-(int)Math.signum(delta),0,size-visible);
        return true;
    }

    void draw(AbstractContainerScreen<?> screen,GuiGraphicsExtractor g,String label,List<ItemStack> missing,
              boolean details,boolean inventory,boolean hasKit,boolean running,boolean confirm) {
        own=inventory;
        saved=hasKit;
        int left=Slots.left(screen),right=left+Slots.width(screen);
        int room=g.guiWidth()-right-9;
        boolean onRight=room>=80 || room>=left-9;
        if (!onRight) room=left-9;
        scale=Math.min(EnemyHud.unit(g.guiWidth(),g.guiHeight()),room/(float)WIDTH);
        if (scale<.20f) { height=0; return; }
        int head=HEADER+(own?ACTIONS:0);
        size=details?missing.size():0;
        visible=Math.min(size,Math.clamp((int)((g.guiHeight()-12)/scale-head-8)/ROW,0,LIMIT));
        first=Math.clamp(first,0,size-visible);
        height=head+visible*ROW+6;
        x=onRight?right+6:left-6-WIDTH*scale;
        y=Math.clamp((float)Slots.top(screen),5,Math.max(5,g.guiHeight()-height*scale-5));
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(x,y).scale(scale,scale);
        var style=HudSettings.style();
        boolean light=style.light();
        int ink=HudPaint.ink(light),accent=HudTag.accent(style),dim=HudPaint.dim(light);
        g.nextStratum();
        TrackerGlass.sheet(pose,WIDTH,height,18,1,light);
        g.nextStratum();
        pen.clear();
        HudText.put(pen,label,14,21,16,Quads.fade(ink,1));
        String title=!saved?"Empty":missing.isEmpty()?"Complete":size>visible?(first+1)+"-"+(first+visible)+" / "+size:"Missing "+missing.size();
        HudText.put(pen,title,WIDTH-14-HudText.width(title,14),21,14,Quads.fade(accent,1));
        if (own) {
            int hover=at(Slots.mouseX(),Slots.mouseY());
            int w=saved?WIDTH/2-11:WIDTH-16;
            button(pose,8,w,confirm?"Confirm":saved?"Replace":"Save kit",hover==SAVE,ink,accent);
            if (saved) button(pose,WIDTH/2+3,w,running?"Stop":"Arrange",hover==ARRANGE,ink,accent);
        }
        for (int i=0;i<visible;i++) {
            var stack=missing.get(first+i);
            int cy=head+ROW*i+ROW/2;
            Slots.item(g,icons,i,stack,12,cy-12,1.5f,1);
            if (seen[i]!=stack) {
                seen[i]=stack;
                counts[i]="x"+stack.getCount();
                String name=stack.getHoverName().getString();
                float textWidth=WIDTH-67-HudText.width(counts[i],15);
                if (HudText.width(name,15)>textWidth) {
                    int n=0;
                    while (n<name.length() && n<28 && HudText.width(name.substring(0,n+1),15)<textWidth-12) n++;
                    name=name.substring(0,n)+"..";
                }
                names[i]=name;
            }
            HudText.put(pen,names[i],44,cy,15,Quads.fade(ink,1));
            HudText.put(pen,counts[i],WIDTH-14-HudText.width(counts[i],15),cy,15,Quads.fade(dim,1));
        }
        HudText.draw(g,pen.shape(),0,0,WIDTH,height,1);
        pose.popMatrix();
    }
    private void button(org.joml.Matrix3x2f pose,int x,int w,String text,boolean hover,int ink,int accent) {
        TrackerGlass.tile(pose,x,HEADER,w,ACTIONS-6,true,Quads.fade(accent,hover?.45:.22));
        HudText.put(pen,text,x+(w-HudText.width(text,15))*.5f,HEADER+21,15,Quads.fade(ink,1));
    }
}
