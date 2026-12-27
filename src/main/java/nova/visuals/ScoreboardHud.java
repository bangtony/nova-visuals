package nova.visuals;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** Only the two sidebar fills belong to Nova. Minecraft lays out and draws every glyph. */
final class ScoreboardHud extends Panel {
    private final Slider padding=add(new Slider("padding","Padding"," px",0,10,5,1));
    private final Slider radius=add(new Slider("radius","Corner radius"," px",2,12,7,1));

    ScoreboardHud() {
        super("scoreboard","Scoreboard",MenuIcon.SCOREBOARD,
                "Use widget glass behind the server sidebar. Keep the original text, colors and position.",
                "sidebar score board points stats табло таблиця рахунок очки статистика скорборд");
    }

    void background(GuiGraphicsExtractor g,int left,int top,int right,int bottom,double opacity) {
        int pad=padding.value;
        // The last score ends one pixel from the edge. Only expand into available space.
        int w=right-left+pad+Math.min(1,pad),h=bottom-top+2*pad;
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(left-pad,top-pad);
        TrackerGlass.scoreboard(pose,w,h,radius.value,opacity);
        pose.popMatrix();
        g.nextStratum();
    }

    // A local sample works in the main menu too, without creating a scoreboard in the level.
    private static final class Example {
        static final Component title=Component.literal("DUELS").withColor(0xffaa00);
        static final Component rank=Component.literal("Bronze III").withColor(0xffaa00);
        static final Component coins=Component.literal("Coins ").append(Component.literal("125").withColor(0xffff55));
    }
    private int second=-1;
    private Component timer;
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        var font=Minecraft.getInstance().font;
        int now=59-Math.floorMod(System.nanoTime()/1_000_000_000L,50);
        if (second!=now) {
            second=now;
            timer=Component.literal(Lang.of("Queue")+" ").append(Component.literal("0:"+now).withColor(0x55ff55));
        }
        int line=font.lineHeight,w=94,h=5*line+1;
        float s=(STAGE_H-12f)/(h+2*padding.max);
        int color=(int)Math.round(opacity*255)<<24|0xffffff;
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate((TrackerDialog.W-w*s)*.5f,Menu.STAGE_Y+(STAGE_H-h*s)*.5f).scale(s,s);
        background(g,0,0,w,h,opacity);
        g.text(font,Example.title,2+(w-4)/2-font.width(Example.title)/2,1,color,false);
        g.text(font,Example.rank,2,line+1,color,false);
        g.text(font,Example.coins,2,2*line+1,color,false);
        g.text(font,timer,2,4*line+1,color,false);
        pose.popMatrix();
    }
}
