package nova.visuals;

import java.util.function.BooleanSupplier;
import org.joml.Matrix3x2f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The first page of the Studio: four panes of glass over the landing of StudioLake, one for each page behind it. They lean to the pointer,
 * and the camera follows it. A click opens the card: it grows until it is the page behind it, and the way back closes the page into its card
 * again. HubStage draws the scene, HubPaint the words.
 */
final class StudioHub {
    private static final int X=Studio.X,Y=Studio.Y,W=Studio.W,H=Studio.H;
    static final int COSMETICS=0,KILLS=1,EMOTES=2,TOTEMS=3,CARDS=4;
    static final String[] NAMES={"Cosmetics","Kill Effects","Emotes","Totems"},
            WORDS={"Wings, capes, trails and auras for your player","What happens when an enemy falls","Gestures and dances for the wheel in the game","Ready ones, your own picture or a drawing"};
    static final MenuIcon[] ICONS={MenuIcon.CAPE,MenuIcon.SWORDS,MenuIcon.EMOTE,MenuIcon.TOTEM};
    /** Of a card, in units of the page where it stands. HALF_W and HALF_H are the same in blocks. */
    static final int CARD_W=360,CARD_H=764;
    static final double LENS=TotemStudio.LENS,AWAY=8.2,UNIT=LENS*H*.5/AWAY,HALF_W=CARD_W*.5/UNIT,HALF_H=CARD_H*.5/UNIT;
    private static final double GAP=(CARD_W+24)/UNIT,CENTER=H*.492;

    /** One card, and what it does right now. */
    static final class Card {
        double hot,there,leanX,leanY,hit,near;
        /** Where the light under the pointer is on the card, and its tail that comes after it. How far it steps back for another one. */
        double spotX,spotY,tailX,tailY,aside;
        /** Where the pointer came in, and how long ago. */
        double cameX,cameY,came=9;
        /** How much wider it is than a card while it becomes the page. */
        double wide=1;
        /** Since when the pointer is on it, or it was left. */
        double since=9;
        final Matrix4f model=new Matrix4f();
        /** From the units of the card, around its middle, to the page. */
        final Matrix3x2f words=new Matrix3x2f();
        /** Its middle on the page, and how much larger it looks. */
        double px,py,size=1;
    }
    /** What stands in front of a card moves to the middle a little, so that it looks as if it stood on it. */
    static double toMiddle(int card,double before) { return -(card-(CARDS-1)*.5)*GAP*before/AWAY; }
    final Card[] cards={new Card(),new Card(),new Card(),new Card()};
    int hover=-1;
    private int pressed=-1;
    double time,pullX,pullY,tilt,pan;
    /** The card that opens or closes, how far it is open, and how far the others have given way to it. */
    int into=-1;
    private double fly,gone,held;
    private boolean enters;
    final Vector3f at=new Vector3f();
    double away=AWAY;
    private long last;
    private double seen;

    /** From one of its pages the way begins in its card. */
    StudioHub(int from) {
        into=from;
        fly=gone=from<0?0:1;
        if (from>=0) {
            seen=9;
            for (var c:cards) c.there=1;
        }
    }

    private static double follow(double from,double to,double dt,double rate) { return to+(from-to)*Math.exp(-dt*rate); }
    static double smooth(double u) { return TotemStudio.smooth(u); }
    private static double settle(double u) {
        u=1-Math.clamp(u,0.,1.);
        return 1-u*u*u*u;
    }
    private static double ease(double u) { return smooth(1-Math.pow(1-u,1.6)); }
    /** From 0, where it is a card, to 1, where it is the page. */
    double open() {
        return into<0?0:enters?ease(fly):1-ease(1-fly);
    }
    /** How much of the page is in the card already, and how much of its controls. One turns into the other while the card is still growing. */
    double page() { return smooth(open()/.62); }
    /** The words of a card go when the one that opens reaches them: they lie above the picture and it cannot cover them. */
    double words(Card c) {
        if (into<0 || c==cards[into]) return 1;
        double[] f=frame();
        double half=(CARD_W*.5-22)*c.size,over=Math.min(c.px+half,f[0]+f[2])-Math.max(c.px-half,f[0]);
        return 1-smooth(over/40+.5);
    }
    double controls() { return smooth((fly-.66)/.34); }
    /** Where the page is now: left, top, width, height, its radius, and how much of it lies below the header. */
    double[] frame() {
        var c=cards[into];
        double p=open(),q=1-p,w=CARD_W*c.size,h=CARD_H*c.size;
        return new double[]{(c.px-w*.5)*q+X*p,(c.py-h*.5)*q+Y*p,w*q+W*p,h*q+H*p,46*c.size*q+Studio.RADIUS*p,Studio.OVER*p};
    }

    void enter(int card) {
        into=card;
        enters=true;
        fly=held=0;
        hover=-1;
    }
    /** Back to the cards, also when it was not open yet. */
    void leave() {
        enters=false;
        held=0;
    }
    boolean entered() { return enters; }
    /** The page behind it lies in this card right now. */
    boolean between() { return into>=0; }
    boolean opened() { return enters && fly>=1; }

    /** What comes next has to be there first: the blocks before the cards, and the page before its card opens. */
    void advance(long now,double px,double py,boolean over,BooleanSupplier ready) {
        double dt=last==0?0:Math.clamp((now-last)*1e-9,0.,.05);
        last=now;
        time+=dt;
        boolean go=ready.getAsBoolean();
        if (into>=0) {
            held+=dt;
            if (go || held>.8) fly=Math.clamp(fly+(enters?dt/.52:-dt/.50),0.,1.);
            gone=enters?Math.min(1,gone+dt/.34):Math.max(Math.min(1,fly/.8),gone-dt/.34);
            if (fly==0 && gone==0 && !enters) into=-1;
        }
        boolean inside=!over && px>=X && py>=Y;
        pullX=follow(pullX,inside?Math.clamp((px-X-W*.5)/(W*.5),-1.,1.):0,dt,3.6);
        pullY=follow(pullY,inside?Math.clamp((py-Y-H*.5)/(H*.5),-1.,1.):0,dt,3.6);
        if (go && !enters) seen+=dt;
        hover=over || enters || fly>.12?-1:hit(px,py);
        double open=open(),moved=smooth(gone),calm=1-moved;
        pan=(.105*pullX+.014*Math.sin(time*.21))*calm;
        tilt=(.052+.040*pullY+.006*Math.sin(time*.17+1))*calm;
        for (int i=0;i<CARDS;i++) {
            var c=cards[i];
            boolean on=i==hover;
            c.since=on==(c.near>.5)?c.since+dt:0;
            c.near=on?1:0;
            c.hot=follow(c.hot,on || enters && i==into?1:0,dt,8);
            if (on) {
                double sx=Math.clamp((px-c.px)/(CARD_W*.5*c.size),-1.,1.),sy=Math.clamp((py-c.py)/(CARD_H*.5*c.size),-1.,1.);
                if (c.hot<.03) {
                    // It begins where the pointer came in.
                    c.spotX=c.tailX=c.cameX=sx;
                    c.spotY=c.tailY=c.cameY=sy;
                    c.came=0;
                }
                c.spotX=follow(c.spotX,sx,dt,14);
                c.spotY=follow(c.spotY,sy,dt,14);
            }
            c.came=Math.min(9,c.came+dt);
            c.tailX=follow(c.tailX,c.spotX,dt,3.4);
            c.tailY=follow(c.tailY,c.spotY,dt,3.4);
            c.aside=follow(c.aside,hover<0 || on?0:Math.signum(i-hover)/Math.abs(i-hover),dt,6);
            // From the middle, -1.5 to 1.5. They come out of the depth like a hand of cards that opens: the inner ones first.
            double side=i-(CARDS-1)*.5,far=Math.abs(side)-.5;
            if (seen>.05*far) c.there=Math.min(1,c.there+dt/.62);
            double late=1-settle(c.there),x=side*GAP*(1-.72*late),push=i==into || into<0?0:Math.signum(i-into)*moved,own=i==into?calm:1;
            c.leanX=follow(c.leanX,on?Math.clamp((px-c.px)/(CARD_W*.5),-1.,1.):.35*pullX,dt,7);
            c.leanY=follow(c.leanY,on?Math.clamp((py-c.py)/(CARD_H*.5),-1.,1.):.35*pullY,dt,7);
            double bob=.035*Math.sin(time*.85+i*2.1);
            // The one that opens looks straight ahead, the others swing to their sides.
            c.model.translation((float)(x+.135*c.aside+.42*push),(float)(bob*own-.30*late),(float)(.05*side*side+.46*c.hot-.16*Math.abs(c.aside)-3.4*late-.55*Math.abs(push)))
                    .rotateY((float)((-side*.062+c.leanX*(.055+.115*c.hot))*own-Math.signum(side)*(1.05-.18*far)*late-.16*push))
                    .rotateX((float)(c.leanY*(.035+.065*c.hot)*own)).scale((float)(1+.025*c.hot));
        }
        // The camera only goes along a little.
        at.set(0,0,0);
        away=AWAY+.75*(1-settle(Math.min(1,seen/1.1)));
        if (into>=0) {
            var t=cards[into].model.getTranslation(new Vector3f());
            at.lerp(t,(float)(.22*open));
            away-=1.1*open;
        }
        for (var c:cards) {
            c.wide=1;
            project(c);
        }
        if (into>=0) stretch(cards[into]);
    }
    /** The card that opens has the size of the page on its way, so that both can turn into each other. It stands before all others then. */
    private void stretch(Card c) {
        double[] f=frame();
        double grown=f[3]/(CARD_H*c.size),unit=2*HALF_H/(CARD_H*c.size),dx=f[0]+f[2]*.5-c.px,dy=f[1]+f[3]*.5-c.py,near=1-.20*smooth(open()*8);
        c.wide=f[2]/(CARD_W*c.size)/grown;
        spot.set((float)(-Math.sin(pan)*Math.cos(tilt)),(float)Math.sin(tilt),(float)(Math.cos(pan)*Math.cos(tilt))).mul((float)away).add(at);
        // Closer to the eye and smaller by as much looks the same.
        c.model.scale((float)grown).translateLocal((float)(dx*unit),(float)(-dy*unit),0)
                .translateLocal(-spot.x,-spot.y,-spot.z).scaleLocal((float)near).translateLocal(spot.x,spot.y,spot.z);
        float s=(float)grown,mx=(float)(c.px+dx-c.px*s),my=(float)(c.py+dy-c.py*s);
        c.words.set(c.words.m00*s,c.words.m01*s,c.words.m10*s,c.words.m11*s,c.words.m20*s+mx,c.words.m21*s+my);
    }
    private double[] project(double x,double y,double z) {
        double cp=Math.cos(pan),sp=Math.sin(pan);
        x-=at.x;
        y-=at.y;
        z-=at.z;
        double a=x*cp+z*sp,b=z*cp-x*sp,c=Math.cos(tilt),s=Math.sin(tilt),deep=Math.max(.2,away-(y*s+b*c)),unit=LENS*H*.5/deep;
        return new double[]{X+W*.5+a*unit,Y+center()-(y*c-b*s)*unit};
    }
    double center() { return CENTER; }
    private final Vector3f spot=new Vector3f();
    private double[] project(Card c,double x,double y) {
        c.model.transformPosition(spot.set((float)x,(float)y,0));
        return project(spot.x,spot.y,spot.z);
    }
    /** The words lie on the lower part of the pane, so they are fitted to it there. */
    private void project(Card c) {
        double low=-.60*HALF_H,step=.30*HALF_H;
        double[] m=project(c,0,low),r=project(c,HALF_W*.9,low),l=project(c,-HALF_W*.9,low),d=project(c,0,low-step),u=project(c,0,low+step),middle=project(c,0,0),top=project(c,0,HALF_H),end=project(c,0,-HALF_H);
        double wide=CARD_W*.9,high=2*.30*CARD_H*.5;
        double ax=(r[0]-l[0])/wide,ay=(r[1]-l[1])/wide,bx=(d[0]-u[0])/high,by=(d[1]-u[1])/high,cy=.60*CARD_H*.5;
        c.words.set((float)ax,(float)ay,(float)bx,(float)by,(float)(m[0]-bx*cy),(float)(m[1]-by*cy));
        c.px=middle[0];
        c.py=(top[1]+end[1])*.5;
        c.size=(end[1]-top[1])/CARD_H;
    }

    int hit(double px,double py) {
        for (int i=0;i<CARDS;i++) {
            var c=cards[i];
            if (c.there>.6 && Math.abs(px-c.px)<=CARD_W*.5*c.size && Math.abs(py-c.py)<=CARD_H*.5*c.size) return i;
        }
        return -1;
    }
    boolean press(double px,double py) {
        if (enters || fly>.12) return false;
        pressed=hit(px,py);
        return pressed>=0;
    }
    /** The card that was clicked, or -1. */
    int release(double px,double py) {
        int was=pressed;
        pressed=-1;
        return was>=0 && was==hit(px,py)?was:-1;
    }

    // ---- What stands on the cards ----
    record Face(int card,boolean hot,String now,boolean on,Appearance style) {}
    Face face(int card,Appearance style) {
        String now="";
        boolean on=false;
        switch(card) {
            case COSMETICS -> {
                int n=(Trails.enabled?1:0)+(Auras.enabled?1:0)+(JumpPulse.enabled?1:0)+(Wings.enabled?1:0)+(Capes.enabled?1:0)+(Hands.enabled?1:0);
                on=n>0;
                now=on?Lang.with("{0} on",n):Lang.of("Off");
            }
            case KILLS -> {
                now=Lang.of("Off");
                for (int i=0;i<KillStudio.NAMES.length;i++) if (KillStudio.enabled(i)) {
                    on=true;
                    now=KillStudio.NAMES[i];
                }
            }
            case EMOTES -> {
                int n=0;
                for (int i=0;i<Panels.EMOTES.slotCount();i++) if (Panels.EMOTES.slot(i)!=EmoteWheel.NONE) n++;
                on=Panels.EMOTES.enabled && n>0;
                now=on?Lang.with("{0} in the wheel",n):Lang.of("Off");
            }
            default -> {
                var t=Totems.chosen();
                on=Totems.enabled && t!=null;
                now=on?t.name:Lang.of("Off");
            }
        }
        return new Face(card,card==hover || enters && card==into,now,on,style);
    }
}
