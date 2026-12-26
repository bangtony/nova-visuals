package nova.visuals;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import static nova.visuals.EnemyEvents.Event;

/**
 * The window of the enemy tracker. The settings are in TargetCard and HudSettings, where the card, the layout editor and the
 * chat change them as well. The parts here only show them and hand a click over.
 */
final class EnemyPanel extends Panel {
    private static final int SCREEN=0,TARGET=1,SECOND_ROW=4;
    /** The parts of the card in the order of the two rows. */
    private static final int[] ORDER={TargetCard.FACE,TargetCard.NAME,TargetCard.HEALTH,TargetCard.GEAR,
            TargetCard.RANGE,TargetCard.PING,TargetCard.WEAR,TargetCard.EVENT};

    private final Choice where=add(new Choice("where",names("On screen","On target"),icons(MenuIcon.HUD,MenuIcon.TARGET),SCREEN));
    private final Choice side=add(only(this::anchored,new Choice("side",names("Left","Free","Right"),icons(MenuIcon.SIDE_LEFT,MenuIcon.MOVE,MenuIcon.SIDE_RIGHT),1)));
    private final Choice order=add(only(this::anchored,new Choice("order",names("Behind player","In front"),icons(MenuIcon.BEHIND,MenuIcon.FRONT),0)));
    private final Options first=add(new Options("first",names("Face","Name","Health","Gear"),
            icons(MenuIcon.PERSON,MenuIcon.NAMETAG,MenuIcon.HEART,MenuIcon.ARMOR),true,true,true,true));
    private final Options second=add(new Options("second",names("Distance","Ping","Durability","Events"),
            icons(MenuIcon.RADIUS,MenuIcon.PING,MenuIcon.DURABILITY,MenuIcon.SWORDS),true,true,true,true));
    private final Slider size=add(new Slider("size","Size","%",HudSettings.MIN,HudSettings.MAX,100,HudSettings.STEP));
    private final Slider turn=add(only(this::anchored,new Slider("turn","Rotation","\u00b0",TargetCard.MIN[TargetCard.TURN],TargetCard.MAX[TargetCard.TURN],0,1)));
    private final Slider tilt=add(only(this::anchored,new Slider("tilt","Tilt","\u00b0",TargetCard.MIN[TargetCard.TILT],TargetCard.MAX[TargetCard.TILT],0,1)));
    private final Action place=add(Action.layout());

    EnemyPanel() { super("enemy","Enemy tracker",MenuIcon.TARGET,"",""); }

    private boolean anchored() { return where.value==TARGET; }

    /** The parts show the settings of now. */
    void sync() {
        where.value=TargetCard.anchored?TARGET:SCREEN;
        side.value=TargetCard.dock+1;
        order.value=TargetCard.behind?0:1;
        for (int i=0;i<ORDER.length;i++) options(i).on[i%SECOND_ROW]=TargetCard.show[ORDER[i]];
        size.value=TargetCard.scale();
        turn.value=TargetCard.values[TargetCard.TURN];
        tilt.value=TargetCard.values[TargetCard.TILT];
    }
    private Options options(int i) { return i<SECOND_ROW?first:second; }
    @Override void changed() {
        boolean on=anchored();
        if (TargetCard.anchored!=on) TargetCard.anchored=on;
        else TargetCard.scale(size.value);
        TargetCard.dock=side.value-1;
        TargetCard.behind=order.value==0;
        for (int i=0;i<ORDER.length;i++) if (options(i).on[i%SECOND_ROW]!=TargetCard.show[ORDER[i]]) TargetCard.toggle(ORDER[i]);
        TargetCard.set(TargetCard.TURN,turn.value);
        TargetCard.set(TargetCard.TILT,tilt.value);
        // Another place has another size, and the last part of the card cannot be switched off.
        sync();
    }
    @Override void restored() {
        TargetCard.reset();
        TargetCard.anchored=false;
        HudSettings.scale(100);
        HudSettings.position(TrackerLayout.ENEMY_X,TrackerLayout.ENEMY_Y);
        HudLinks.free(HudPiece.ENEMY.id);
        sync();
    }

    // ---- The preview ----
    /** The stage of the window, and how large its card is when the figure is as far away as a player in a fight. */
    static final float RIVAL_X=20.5f,RIVAL_Z=17.6f;
    private final HudSpace.Spot spot=new HudSpace.Spot();
    @Override MiniWorld.Scene scene() { return MiniWorld.Scene.RIVAL; }
    /** Where the figure stands on the stage, so that there is room for the card. */
    static float figureX() {
        if (!TargetCard.anchored) return 168;
        boolean left=TargetCard.dock==0?TargetCard.values[TargetCard.SIDE]<0:TargetCard.dock<0;
        return MiniWorld.W*.5f+(left?112:-112);
    }
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        if (!MiniWorld.place(RIVAL_X,MiniWorld.GROUND+.9,RIVAL_Z,4,spot)) return;
        Sample.advance();
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(32,Menu.STAGE_Y);
        if (TargetCard.anchored) {
            TargetCard.stage(MiniWorld.W,MiniWorld.H,spot.x-32,spot.y-Menu.STAGE_Y,spot.block,spot.depth,1.8f,spot.block/235);
            EnemyHud.sample(g,TargetCard.x,TargetCard.y,TargetCard.zoom,opacity);
        } else {
            float s=Math.min(1.02f*TargetCard.scale()*.01f,Math.min(404f/EnemyHud.WIDTH,(MiniWorld.H-12f)/(EnemyHud.HEIGHT+EnemyHud.TAG)));
            EnemyHud.sample(g,476,MiniWorld.H*.5f+EnemyHud.TAG*.5f*s,s,opacity);
        }
        pose.popMatrix();
        // The arm of the figure lies over the card, as in the game.
        if (TargetCard.anchored && TargetCard.behind) MiniWorld.front(g,opacity);
    }
    @Override void previewClosed() { EnemyHud.endPreview(); }

    /** A short fight that begins again and again, for the window and the layout editor. */
    static final class Sample {
        private static final double ROUND=13.6;
        private static final double[] HITS={1.3,2.0,2.7,3.4};
        private static final float[] DAMAGE={3.5f,4,3.5f,5};
        static float hp=20,shield;
        static int hits;
        static float dealt;
        static Event event=Event.IDLE;
        /** The seconds since the last blow. */
        static double struck=9;
        private static double time;
        private static long last;

        static void still() {
            hp=20;
            shield=0;
            event=Event.IDLE;
        }
        static void rest() {
            time=0;
            last=0;
        }
        static void advance() {
            long now=System.nanoTime();
            if (last==0 || now-last>400_000_000L) time=0;
            else time+=Math.min(.05,(now-last)*1e-9);
            last=now;
            double t=time%ROUND;
            hits=0;
            hp=20;
            dealt=0;
            struck=9;
            for (int i=0;i<HITS.length;i++) if (t>=HITS[i]) {
                hits++;
                hp-=DAMAGE[i];
                dealt+=DAMAGE[i];
                struck=t-HITS[i];
            }
            // It eats a golden apple, gets well again and throws a pearl.
            shield=t<7.2?0:t<11.8?4:0;
            if (t>=7.2) hp=(float)Math.min(20,hp+Math.floor((t-7.2)/.3));
            event=t<HITS[0]?Event.IDLE:t<HITS[1]?Event.FIGHT:t<4.9?Event.COMBO:t<5.7?Event.LOW:t<7.2?Event.APPLE:t<9.6?Event.HEAL:t<11.6?Event.PEARL:Event.IDLE;
        }
    }
}
