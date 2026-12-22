package nova.visuals;

import java.awt.image.BufferedImage;

/** The minus and the plus of every slider light up under the cursor, and nothing else lights them up. */
public final class SliderHoverTest {
    private static BufferedImage paint(TrackerDialog d,int hover,Appearance style) {
        d.hover=hover;
        var image=new BufferedImage(d.textureWidth(),d.textureHeight(),BufferedImage.TYPE_INT_ARGB);
        Menu.paintTrackerDialog(image,d,style);
        return image;
    }
    private static boolean differs(BufferedImage a,BufferedImage b,int cx,int cy) {
        for (int y=cy-24;y<=cy+24;y++) for (int x=cx-24;x<=cx+24;x++) if (a.getRGB(x,y)!=b.getRGB(x,y)) return true;
        return false;
    }
    public static void main(String[] args) {
        var style=new Appearance(100,0xFF299D,false);
        var problems=new java.util.ArrayList<String>();
        int buttons=0;
        for (var widget:TrackerDialog.Widget.values()) for (int tab=0;tab<4;tab++) {
            var d=new TrackerDialog();
            if (widget==TrackerDialog.Widget.POTIONS) continue; // needs a player
            d.show(widget);
            if (d.hands()) d.handsTab=tab;
            else if (d.aurora()) d.auroraTab=Math.min(tab,1);
            else if (tab>0) continue;
            BufferedImage plain;
            // The widgets with a size read the settings of a running game.
            try { plain=paint(d,-1,style); }
            catch (LinkageError e) { System.out.println("skipped "+widget); continue; }
            // Every place that reacts, with its first point.
            var places=new java.util.LinkedHashMap<Integer,int[]>();
            for (int y=TrackerDialog.HEADER;y<d.height();y+=4) for (int x=4;x<d.width();x+=4) {
                int id=d.hitLocal(x,y);
                if (id>=0) {
                    var box=places.computeIfAbsent(id,k->new int[]{9999,9999,0,0});
                    box[0]=Math.min(box[0],x); box[1]=Math.min(box[1],y); box[2]=Math.max(box[2],x); box[3]=Math.max(box[3],y);
                }
            }
            for (var a:places.entrySet()) {
                int[] box=a.getValue();
                if (box[2]-box[0]>56 || box[3]-box[1]>56) continue; // only the small round buttons
                int cx=(box[0]+box[2])/2,cy=(box[1]+box[3])/2;
                if (cx<24 || cy<24 || cx+24>=plain.getWidth() || cy+24>=plain.getHeight()) continue;
                buttons++;
                boolean lit=differs(plain,paint(d,a.getKey(),style),cx,cy);
                for (var other:places.keySet()) {
                    if (other.equals(a.getKey()) || !differs(plain,paint(d,other,style),cx,cy)) continue;
                    // At its limit the button is off, and the thumb of its own slider reaches it.
                    if (!lit && (a.getKey()-other==10 || a.getKey()-other==20)) lit=true;
                    else problems.add(widget+" tab "+tab+": "+other+" lights up "+a.getKey()+" at "+cx+","+cy);
                }
                if (!lit) problems.add(widget+" tab "+tab+": "+a.getKey()+" at "+cx+","+cy+" does not light up");
            }
        }
        for (var p:problems) System.out.println(p);
        System.out.println(buttons+" buttons, "+problems.size()+" problems");
        assert buttons>0;
        System.exit(problems.isEmpty()?0:1);
    }
}
