package nova.visuals;

/**
 * How every icon moves: one round that begins and ends exactly at the still icon and runs into the next one, so the icon
 * never stops. An icon without a motion of its own breathes a little.
 */
final class IconMotion {
    private IconMotion() {}

    /** Where a part stands. The width of its lines never changes. */
    static final class Pose {
        double angle,turnX,turnY,dx,dy,growX,growY,fromX,fromY,start,end,opacity;

        Pose rest() {
            angle=dx=dy=start=0;
            turnX=turnY=fromX=fromY=12;
            growX=growY=end=opacity=1;
            return this;
        }
        Pose turn(double angle,double x,double y) { this.angle=angle; turnX=x; turnY=y; return this; }
        Pose move(double x,double y) { dx=x; dy=y; return this; }
        Pose grow(double x,double y,double px,double py) { growX=x; growY=y; fromX=px; fromY=py; return this; }
        Pose grow(double by,double px,double py) { return grow(by,by,px,py); }
        Pose show(double opacity) { this.opacity=Math.clamp(opacity,0,1); return this; }
        /** A gap runs along the line. It is closed at the beginning and at the end of the way. */
        Pose stream(double t,double gap) {
            double half=gap*.5*arch(t);
            // Equal ends mean the whole line.
            if (half<.002) return this;
            start=t+half;
            end=t-half;
            return this;
        }
        Pose stream(double t) { return stream(t,.62); }
        /** The same with a short gap, for an outline that should stay recognizable. */
        Pose shimmer(double t) { return stream(t,.3); }
    }

    // The rounds follow each other without a break: every curve here has the same value and speed at 0 and at 1.
    /** 0, up to 1 and back to 0. */
    static double arch(double t) {
        if (t<=0 || t>=1) return 0;
        double s=Math.sin(Math.PI*t);
        return s*s;
    }
    static double arch(double t,double from,double to) { return arch((t-from)/(to-from)); }
    /** From 0 to 1. For a part of the round, or for something that has faded out. */
    static double glide(double t) {
        t=Math.clamp(t,0,1);
        return t*t*t*(t*(6*t-15)+10);
    }
    static double glide(double t,double from,double to) { return glide((t-from)/(to-from)); }
    /** To one side, to the other and back, again and again. */
    static double sway(double t) { return Math.sin(2*Math.PI*t); }
    /** A whole turn that gets slower and faster, but never stops. */
    static double roll(double t) { return t-.7*Math.sin(2*Math.PI*t)/(2*Math.PI); }
    /** Goes over to 1 and comes back, slower at both ends. */
    static double visit(double t) {
        double a=arch(t);
        return a*a*(3-2*a);
    }

    /** The length of one round in seconds. */
    static double seconds(MenuIcon icon) {
        return switch(icon) {
            case CONFIGS,SEND,SIGN_IN,SCOREBOARD,PLAYER_LIST -> 3.1;
            case HEART,BELL,HANDS,BARS,GRAPHICS_CARD -> 1.9;
            case GLOBE,WORLD,WINGS,DEMON_WINGS,BAT,PIN,EXPAND,CURSOR,CROSS,COPY,SWAP -> 2.4;
            case SIDE_LEFT,SIDE_RIGHT,BEHIND,FRONT,DURABILITY,VIGNETTE,BLIND,BOSS_BAR,SHADOW,BUBBLES,TOTEM,AUCTION,PRICE_TAG,KIT,XP_ORB,AIR_METER,LANGUAGE,SHADER -> 3.3;
            case FIRE -> 1.9;
            case SLOT_TIMER -> 5;
            case CLOCK -> 8;
            case GEAR,SUN,SPIRAL,HEXAGRAM -> 4.4;
            case EMOTE,AIRDROP -> 2.6;
            case RASENGAN,CHIDORI,HOLLOW -> 2.6;
            case ACOUSTICS -> 2.9;
            case VIEW_MODEL,EVENTS,ACCOUNTS,REFILL,ASPECT,EYE_OFF,SHIELD,CHEST,SKULL,SLOT_LOCK -> 3.3;
            case ALTAR,GEYSER,WAYPOINT -> 2.2;
            case RESET,KNIFE,MAP_ROTATE,FOG,CONSTELLATIONS,HOTBAR,EYE,PEARL,WEATHER,MINIMAP,SLIDERS,FREELOOK,FAKE_PLAYER,SPAWNER,BEACON,HOURGLASS,RADIUS -> 3.8;
            case AURAS,NEBULA,POTION,STUDIO,TRAILS,SHATTER,TARGET,CROSSHAIR,TURNTABLE,LOGO,SMOOTH,CHAT,BLOCK,ARMOR,BLOCKED,GEM,FULLBRIGHT,MOTION_BLUR,TARGET_ESP,ZOOM,MACE,ENCHANT,CHUNKS,RISE,DROP,GLIDE,BOW,TRIDENT,MOB,THROW,ANGLE,ARC,HELPER,COIN,REGION,LOCK,HAMMER -> 3.3;
            default -> 2.8;
        };
    }

    /** The pose of one part at a moment of the round, from 0 to 1. The parts have the order of MenuIcon.symbol. */
    static void pose(MenuIcon icon,int part,double t,Pose p) {
        p.rest();
        switch (icon) {
            case CHECK -> p.turn(.10*sway(t),12,12).grow(1+.20*arch(t),12,12);
            case BACK -> p.move(-2.2*arch(t),0);
            case INVITE -> { if (part==1) p.grow(1,1-.55*arch(t),12,7.6); }
            case DOWN -> p.move(0,2.2*arch(t));
            case STAR -> {
                p.grow(1+.12*arch(t),12,12.8);
                p.turn(.30*sway(t),12,12.8);
            }
            case ADD_FRIEND -> {
                if (part==0) p.move(0,-.5*arch(t));
                else if (part==2) p.turn(Math.PI/2*roll(t),19,8.6).grow(1+.12*arch(t),19,8.6);
            }
            case SCOREBOARD -> {
                if (part>0) p.grow(1-.34*arch(t,.16*(part-1),.16*(part-1)+.53),1,6,12);
            }
            // The rows step aside one after another.
            case PLAYER_LIST -> {
                if (part>0) p.move(1.9*arch(t,.16*(part-1),.16*(part-1)+.53),0);
            }
            case HOME -> { if (part==1) p.grow(1-.64*arch(t),1,9,21.5); }
            case EYE -> {
                double lid=1-.9*arch(t,.39,.61);
                p.grow(1,lid,12,12);
                if (part==1) p.move(2.7*sway(t),0);
            }
            case GEAR -> { if (part==0) p.turn(Math.PI/2*t,12,12); }
            case WORLD,GLOBE -> {
                // Each meridian goes on to the place of the next one.
                if (part>0) {
                    double from=part==3?-90:part==1?-30:30;
                    p.grow(Math.sin(Math.toRadians(from+60*t))/Math.sin(Math.toRadians(from)),1,12,12);
                }
            }
            case SEARCH -> circle(p,t,1.5);
            case CROSS -> p.turn(.28*sway(t),12,12).grow(1-.13*arch(t),12,12);
            case SWAP -> p.move((part==0?2:-2)*sway(t),0);
            case MAP_ROTATE -> p.turn(Math.PI*roll(t),12,12);
            case OPEN -> { if (part==1) p.turn(Math.PI/2*roll(t),12,12); }
            case CLOSE -> { if (part==1) p.turn(Math.PI*roll(t),12,12); }
            case BELL -> p.turn(part==0?.22*sway(t):.28*sway(t)-.09*sway(2*t),12,3.5);
            case STUDIO -> {
                if (part==0) p.turn(.16*sway(t),10,4.6);
                else twinkle(p,t,19,6.3,.35);
            }
            case TURNTABLE -> {
                if (part==0) p.grow(1+.12*arch(t),12,11.1);
                else if (part==1) p.stream(t);
            }
            case FLIP -> { if (part==1) p.grow(Math.cos(Math.PI*t),1,12,12); }
            // It hangs from the shoulders and swings in the wind, the folds a little later.
            case CAPE -> p.turn(.10*sway(part==0?t:t-.08),12,3.4).grow(1+.05*sway(t-.2),1,12,3.4);
            case WIND -> p.move((part==1?2.2:1.7)*sway(t-.12*part),0);
            case MASK -> { if (part==0) p.turn(.12*sway(t),12,12); else p.turn(.12*sway(t),12,12).grow(1,1-.86*arch(t,.40,.60),12,11.2); }
            case DICE -> p.turn(Math.PI/2*roll(t),12,12).grow(1+.05*arch(t),12,12);
            case CHORUS -> { if (part==1) p.turn(.34*sway(t),12,5.8); else if (part==2) p.turn(.5*sway(t),12,14); else p.grow(1+.09*arch(t),12,14); }
            case QUICK_PEARL -> { if (part==0) p.move(0,1.2*arch(t,0,.34)); else if (part==1) p.stream(t); else p.move(1.3*arch(t,.14,.8),-1.3*arch(t,.14,.8)); }
            case JITTER -> p.shimmer(t);
            case UPLOAD -> { if (part==1) p.move(0,-2.6*arch(t)); }
            case FILL -> { if (part==1) p.grow(1,1-.5*arch(t),12,12); }
            case FIT -> { if (part==1) p.grow(1,1+.8*arch(t),12,12); }
            case STRETCH -> { if (part==2) p.grow(1,1-.3*arch(t),12,12); else p.move(0,(part==0?2:-2)*arch(t)); }
            case TURN -> { if (part==0) p.turn(Math.PI/2*glide(t,.1,.9),8,16); }
            case POWER -> {
                if (part==0) p.shimmer(t);
                else p.move(0,1.4*arch(t));
            }
            case FIR -> {
                if (part==0) p.turn(.05*sway(t),12,22);
                else p.turn(Math.PI/2*glide(t),12,2.9).grow(1+.35*arch(t),12,2.9);
            }
            case FIRE -> { if (part==0) p.turn(.05*sway(t),12,22).grow(1-.04*arch(t),1+.05*arch(t),12,22); else p.grow(1+.10*arch(2*t%1),1+.24*arch(2*t%1),12,22); }
            // The slide goes back and the gun jumps.
            case PISTOL -> { p.turn(-.20*arch(t,.10,.60),5,19); if (part==0) p.move(-1.9*arch(t,.08,.34),0); }
            // The dome swells, its picture in the water trembles, and one cut follows the other.
            case DOMAIN -> {
                if (part==0) p.grow(1+.05*arch(t),1+.13*arch(t),12,17.4);
                else if (part==2) p.grow(1-.45*arch(t),1,12,21.2);
                else if (part>2) p.stream((t-.22*(part-3))/.78,.30);
            }
            case BLOOD -> { if (part==0) p.grow(1-.12*arch(t),1+.10*arch(t),12,21.4); else p.move(.5*arch(t),1.1*arch(t)).show(1-.6*arch(t)); }
            case VIGNETTE -> { if (part==1) p.grow(1-.42*arch(t),12,12); }
            case BLIND -> p.move(0,(part==0?1.4:2.4)*arch(t));
            // The threads race around, and the wind goes the other way.
            case RASENGAN -> { if (part==0) p.grow(1+.05*arch(2*t%1),12,12); else if (part<3) p.turn(2*Math.PI*glide(t),12,12); else p.turn(-Math.PI*glide(t),12,12); }
            // The commas race around, and the lightning beside the eye jumps.
            case CHIDORI -> { if (part==0) p.grow(1+.06*arch(t),12,12); else if (part==1) p.turn(2*Math.PI*glide(t),12,12); else p.move((part==2?-.7:.7)*arch(3*t%1),0).show(1-.65*arch((2*t+.5*part)%1)); }
            // Both drops meet, the light between them flares up, and the waves go out.
            case HOLLOW -> { if (part<2) p.move((part==0?2.6:-2.6)*arch(t),0); else if (part==2) p.grow(1+1.5*arch(2*t%1),12,12); else p.grow(1+.10*arch(t),12,12).show(1-.55*arch(t)); }
            // The source pulses while the bounce ray shimmers and the wavefront arcs expand smoothly.
            case ACOUSTICS -> {
                if (part==0) p.grow(1+.16*arch(t),5.6,12);
                else if (part==1) p.shimmer(t);
                else {
                    double w=arch(t,part==2?0:.18,part==2?.82:1);
                    p.show(1-.65*w).move(1.2*w,0);
                }
            }
            // The block swells and the ring around it turns.
            case VIEW_MODEL -> { if (part==0) p.grow(1+.13*arch(t),12,12); else p.turn(Math.PI*roll(t),12,12); }
            case BOSS_BAR -> { if (part==0) p.move(0,-1.4*arch(2*t%1)); else if (part==2) p.grow(1-.7*arch(t),1,5,19); }
            case SHADOW -> { if (part==0) p.move(0,-1.4*arch(t)); else p.grow(1-.26*arch(t),12,18.7); }
            case BUBBLES -> p.move(.7*sway(t+.2*part),-2*arch(t,.14*part,.14*part+.62));
            case XP_ORB -> { if (part<2) p.move(0,-1.8*arch(t)); else p.grow(1-.7*arch(t,.25*(part-2),.25*(part-2)+.6),part==2?3.2:20.6,part==2?3.9:20.1); }
            // The ray comes in, and the colors leave one after another.
            case SHADER -> { if (part==0) p.shimmer(t); else if (part==1) p.move(1.1*arch(t,0,.4),-.5*arch(t,0,.4)); else p.move(1.3*arch(t,.22+.12*(part-2),.72+.12*(part-2)),(part-3)*.6*arch(t,.22+.12*(part-2),.72+.12*(part-2))); }
            // The sheets rise one after another.
            case LANGUAGE -> { if (part==0) p.move(0,-2.2*arch(t,0,.5)); else p.move(0,-2.2*arch(t,.32,.86)); }
            case AIR_METER -> { if (part>0) p.grow(1-.20*arch(t),part==1?9.4:14.6,12.5); }
            case TOTEM -> { if (part==0) p.move(0,-.6*arch(t)); else p.move(0,-.6*arch(t)).turn((part==1?.42:-.42)*arch(t),part==1?8.4:15.6,12.8); }
            case SLOT_TIMER -> { if (part==2) p.turn(2*Math.PI*glide(t),16.5,16.5); }
            case AUCTION -> { if (part==0) p.turn(-.30*arch(t,0,.42)+.10*arch(t,.42,.6),21,20.2); else p.grow(1+.14*arch(t,.40,.62),1,8,21.4); }
            case PRICE_TAG -> p.turn(.17*sway(t),8.1,8.1);
            case FILTER -> p.turn(.16*sway(t),12,12).grow(1,1+.08*arch(t),12,3.4);
            case KIT -> { if (part==1) p.grow(1,1+.45*arch(t),12,5.6); else if (part==2) p.grow(1,1-.34*arch(t),12,21.8); else if (part==3) p.grow(1-.5*arch(t),1,12,10.6); }
            case ALERT -> { p.turn(.09*sway(2*t)*arch(t),12,13); if (part==1) p.grow(1+.22*arch(2*t%1),12,12.6); }
            case SIDE_LEFT -> { if (part==1) p.move(2*arch(t),0); }
            case SIDE_RIGHT -> { if (part==1) p.move(-2*arch(t),0); }
            case BEHIND -> { if (part==1) p.move(-1.5*arch(t),1.5*arch(t)); }
            case FRONT -> { if (part==1) p.move(-1.5*arch(t),-1.5*arch(t)); }
            case DURABILITY -> { if (part==0) p.turn(.12*sway(t),12,9).move(0,-.9*arch(t)); else if (part==1) p.grow(1-.6*arch(t),1,3,20.6); }
            case PLANET -> { if (part==0) p.grow(1+.08*arch(t),12,12); else p.turn(.22*sway(t),12,12); }
            case PALM -> { if (part==0) p.turn(.18*sway(t),13,8.2); else p.turn(.02*sway(t),9.4,21.4); }
            case SUNSET -> {
                if (part==0) p.move(0,1.9*arch(t));
                else if (part==1) p.move(0,1.5*arch(t)).grow(1+.12*arch(t),12,12);
                else p.move(1.5*sway(t),0);
            }
            case SNOWFLAKE -> p.turn(Math.PI/3*glide(t),12,12);
            case GARLAND -> { if (part>0) p.turn(.22*sway(t-.12*part),6.4*part-.8,4.8+(part==2?4.2:2.2)); }
            case NIGHT -> { if (part==1) twinkle(p,t,12,9.6,.24); }
            case COMET -> {
                if (part==0) p.move(-.7*arch(t),.7*arch(t));
                else p.stream(glide(t,.10*(part-1),.70+.10*(part-1)),.8);
            }
            case TRASH -> { if (part==1) p.turn(-.22*arch(t),2.6,5.8); }
            case SESSION -> { if (part==1) p.turn(2*Math.PI*roll(t),12,12); }
            case LOSS -> { if (part==1) p.turn(Math.PI/2*roll(t),18.2,18).grow(1+.18*arch(t),18.2,18); }
            case WINGS,DEMON_WINGS,BAT -> {
                double flap=arch(2*t%1);
                p.grow(1-.36*flap,1+.05*flap,12,12).move(0,-.9*arch(t));
            }
            case MUSIC -> p.turn(.15*sway(t),12,12).move(0,-1.1*arch(2*t%1));
            case COVER -> {
                if (part==1) p.grow(1+.05*arch(t),12,12);
                else if (part==2) p.turn(2*Math.PI*t,12,12);
            }
            case BARS -> p.grow(1,1+(part%2==0?-.62:.4)*arch(t,part*.07,part*.07+.44)+(part%2==0?.16:-.5)*arch(t,.42+part*.07,.72+part*.07),12,12);
            case VIDEO -> { if (part==1) p.grow(1+.42*arch(t),12,12).move(.7*arch(t),0); }
            case WATERMARK -> {
                if (part==1) p.grow(1+.3*arch(t,0,.55),6.8,12);
                else if (part==2) p.grow(1+.55*arch(t,.15,.8),1,12,12);
                else if (part==3) p.grow(1-.85*arch(t,.35,1),1,19,12);
            }
            case SMOOTH -> {
                if (part==0) p.stream(t);
                else if (part==1) p.grow(1+.32*arch(t,0,.5),4.2,19);
                else p.grow(1+.32*arch(t,.5,1),19.8,5);
            }
            case NAMETAG -> {
                if (part<2) p.move(0,-.9*arch(t));
                if (part==1) p.stream(t);
            }
            case CROSSHAIR -> {
                if (part==0) p.turn(Math.PI/2*roll(t),12,12).grow(1+.14*arch(t),12,12);
                else p.grow(1-.35*arch(t),12,12);
            }
            case WEATHER -> {
                if (part==0) p.move(1.1*sway(t),0);
                else if (part==1) p.grow(1+.06*arch(t),15.5,7.6);
                else {
                    double ray=arch(t,(part-2)*.16,(part-2)*.16+.6);
                    p.move((part-3)*.8*ray,(part==3?-.7:-.4)*ray).show(1-.7*ray);
                }
            }
            case KNIFE,RESET -> p.turn(-2*Math.PI*roll(t),12,12);
            case LOGO -> {
                if (part==0) p.grow(1-.07*arch(t),12,12);
                else p.stream(t);
            }
            case TITLE -> { if (part==1) p.grow(1,1-.45*arch(t),12,4); }
            case PING -> p.grow(1,1-.62*arch(t,part*.12,part*.12+.64),12,20);
            case GAUGE -> { if (part==1) p.turn(-2*arch(t),12,14); }
            case PIN -> {
                p.move(0,-1.9*arch(t));
                if (part==1) p.grow(1-.24*arch(t),12,9.4);
            }
            case SPEED,RING,TAB -> p.shimmer(t);
            case HEART -> p.grow(1+.18*arch(t,0,.5)+.11*arch(t,.36,1),12,12.5);
            case SWITCH -> { if (part==1) p.move(-7.8*visit(t),0); }
            case SWITCH_OFF -> { if (part==1) p.move(8*visit(t),0); }
            case CORNER -> { if (part==1) p.move(4*visit(t),0).show(1-visit(t)); }
            case DOT -> { if (part==1) p.grow(1+.26*arch(t),12,12); }
            case PULSE -> p.grow(part==0?1-.45*arch(t):1+.18*arch(t),12,12);
            case SPEAKER -> {
                // The waves go out one after the other.
                if (part>0) {
                    double gone=arch(t,part==1?0:.2,part==1?.8:1);
                    p.show(1-.85*gone).move(-1.6*gone,0);
                }
            }
            case CURSOR -> p.grow(1-.17*arch(t),5,3.5);
            case HOTBAR -> { if (part==1) p.move(-6.9*sway(t),0); }
            case SEND -> p.move(1.4*arch(t),-1.4*arch(t));
            case SIGN_IN -> { if (part==1) p.move(2.1*arch(t),0); }
            case CHAT -> { if (part==1) p.stream(t/.75); else if (part==2) p.stream((t-.25)/.75); }
            case WALK -> p.move((part==0?1.7:-1.7)*sway(t),0);
            case ARROWS -> p.turn(.32*sway(t),12,13);
            case BLOCK -> { if (part==0) p.shimmer(t); else p.grow(1-.45*arch(t),12,11.5); }
            case NEBULA -> {
                if (part==0) p.turn(.15*sway(t),12,12);
                else twinkle(p,t,17,7,.45);
            }
            case POTION -> {
                if (part==0) p.turn(.13*sway(t),12,20);
                else if (part==1) p.turn(-.05*sway(t),12,20);
                else if (t<.64) p.move(0,-5.5*glide(t,0,.62)).show(1-glide(t,.36,.62));
                else p.show(glide(t,.7,1));
            }
            case PERSON -> { if (part==0) p.move(1.7*sway(t),-.8*arch(t)); }
            case PLAYERS -> {
                if (part==0) p.move(0,-1.7*arch(t,0,.62));
                else if (part==2) p.move(1.6*arch(t,.34,1),0);
            }
            case TRAILS -> {
                if (part==0) twinkle(p,t,17.1,6.8,.28);
                else p.stream((t-.08*(part-1))/.84);
            }
            case AURAS -> {
                if (part==0) p.grow(Math.cos(Math.PI*t),1,12,12);
                else if (part==1) p.grow(1,Math.cos(2*Math.PI*t),12,12.5);
                else p.grow(1+.35*arch(t),12,12.5);
            }
            case HANDS -> p.turn(.17*sway(t),12,21);
            case JUMP_PULSE -> {
                if (part==2) p.move(0,-1.8*arch(t));
                else if (part==0) p.grow(1+.04*arch(t,.2,.8),12,16.5);
                else if (t<.6) p.grow(1+1.05*glide(t,0,.6),12,16.5).show(1-glide(t,.2,.6));
                else p.grow(.35+.65*glide(t,.6,1),12,16.5).show(glide(t,.6,.95));
            }
            case CONSTELLATIONS -> {
                if (part==0) p.stream(t/.84);
                else if (part==1) p.stream((t-.3)/.7);
                else {
                    double[][] stars={{3.5,16.5},{8.5,7},{14.5,12.5},{20.5,4},{18.5,20}};
                    double from=.06+.13*(part-2);
                    p.grow(1+.42*arch(t,from,from+.38),stars[part-2][0],stars[part-2][1]);
                }
            }
            case SHATTER -> {
                if (part==4) p.move(1.6*arch(t),1.1*arch(t)).turn(.55*arch(t),20,15);
                else if (part>0) p.stream(t);
            }
            case PEARL -> {
                if (part==0) p.stream(t/.84);
                else if (part==1) p.grow(1+.07*arch(t,.5,1),16.8,16.4);
                else p.turn(2*Math.PI*t,16.8,16.4);
            }
            case SWORDS -> {
                double open=.13*arch(t);
                if (part==0) p.turn(-open,21.5,21.5);
                else p.turn(open,2.5,21.5);
            }
            case MAP_ZOOM -> {
                if (part==1) p.turn(Math.PI/2*t,9.5,9.5);
                circle(p,t,1.1);
            }
            case MINIMAP -> { if (part==1) p.turn(.75*sway(t)+.3*sway(2*t),12,12); }
            case HUD -> { if (part==1) p.move(6*visit(t),0); }
            case INVENTORY -> {
                if (part==1) p.grow(1,1+.28*arch(t),12,5);
                else if (part==2) p.grow(1,1-.3*arch(t),12,22);
                else if (part==3) p.grow(1-.55*arch(t),1,12,9);
            }
            case ARMOR -> { if (part==0) p.shimmer(t); else p.grow(1,1-.6*arch(t),12,12); }
            case TARGET -> {
                if (part==0) p.grow(1-.09*arch(t),12,12);
                else if (part==1) p.turn(Math.PI/2*t,12,12).grow(1-.12*arch(t),12,12);
                else p.grow(1+.45*arch(t),12,12);
            }
            case MOVE -> p.grow(1+.2*arch(t,part*.14,part*.14+.54),12,12);
            case BRUSH -> p.turn(.22*sway(t),3,20);
            case COPY -> p.move((part==0?-1.4:1.4)*arch(t),(part==0?-1.4:1.4)*arch(t));
            case RINGS -> {
                if (part==1) p.grow(1+.45*arch(t,0,.7),12,12);
                else p.grow(1-.14*arch(t,.2,1),12,12);
            }
            case SPIRAL -> p.turn(Math.PI*2/3*t,12,12);
            case HEXAGRAM -> p.turn(Math.PI/3*t,12,12);
            case KEYBOARD,BOARD -> {
                if (icon==MenuIcon.BOARD) {
                    if (part==6) p.grow(1-.4*arch(t,.5,1),1,12,17);
                    else if (part>0) {
                        double press=arch(t,(part-1)*.1,(part-1)*.1+.42);
                        p.move(0,.9*press).show(1-.6*press);
                    }
                } else if (part==5) p.grow(1-.4*arch(t,.45,1),1,12,15);
                else if (part>0) {
                    double press=arch(t,(part-1)*.11,(part-1)*.11+.42);
                    p.move(0,.8*press).show(1-.6*press);
                }
            }
            case CLOCK -> { if (part>0) p.turn((part==1?4:2)*Math.PI*t,12,12); }
            case RAIN -> {
                if (part==0) p.move(.8*sway(t),0);
                else fall(p,(t-.1*(part-1))/.8,part==2?-3:-2,part==2?6:4);
            }
            case FOG -> p.move(part==0?-.7*sway(t):(part==2?-1.8:1.8)*sway(t),0);
            case SUN -> {
                if (part==0) p.grow(1+.12*arch(t),12,12);
                else p.turn(Math.PI/2*t,12,12);
            }
            case SPARKLES -> {
                if (part==0) twinkle(p,t,10,13,.28);
                else if (part==1) p.grow(1-.68*arch(t,.1,.8),18,5);
                else p.grow(1-.6*arch(t,.3,1),19.5,19.5);
            }
            case LEAF -> p.turn(.15*sway(t),3,21);
            case CONFIGS -> {
                double lift=arch(t,.10*part,.80+.10*part);
                p.move(0,(part-1)*1.7*lift-.65*sway(t))
                        .grow(1+.045*lift,1,12,12);
            }
            case SLIDERS -> {
                int row=part/3,x=row==1?16:8;
                double d=(row==1?-8:6)*arch(t,row*.12,row*.12+.76);
                switch(part%3) {
                    case 0 -> p.grow((x-5+d)/(x-5),1,2,12);
                    case 1 -> p.move(d,0);
                    default -> p.grow((19-x-d)/(19-x),1,22,12);
                }
            }
            case EXPAND -> { double d=(part==0?1.5:-1.5)*arch(t); p.move(-d,d); }
            case ERASER -> { if (part==0) p.move(1.5*sway(t),0); else p.stream(t); }
            case BUCKET -> { if (part==0) p.turn(.16*sway(t),9.6,12); else p.move(0,-1.4*arch(t,0,.55)).grow(1-.3*arch(t,0,.55),20.6,18); }
            case UNDO -> p.move(-2.2*arch(t),0);
            case REDO -> p.move(2.2*arch(t),0);
            case DROPPER -> {
                p.move(-.9*arch(t),.9*arch(t));
                if (part==1) p.stream(t);
            }
            case LINK -> { if (part==2) p.grow(1-.34*arch(t),12,12); else { double d=(part==0?-1.5:1.5)*arch(t); p.move(-d,d); } }
            case UNLINK -> { if (part==2) p.show(1-.75*arch(t)); else { double d=(part==0?1.5:-1.5)*sway(t); p.move(-d,d); } }
            case KEY -> p.turn(.24*sway(t),17,7);
            case FULLBRIGHT -> {
                if (part==0) p.grow(1+.06*arch(t),12,10);
                else if (part==1) p.grow(1+.18*arch(t),12,10).show(.5+.5*arch(t));
            }
            case MOTION_BLUR -> {
                if (part==0) p.move(.9*sway(t),0);
                else p.move(-1.1*arch(t,(part-1)*.14,(part-1)*.14+.72),0).show(.35+.65*(1-arch(t,(part-1)*.14,(part-1)*.14+.72)));
            }
            case TARGET_ESP -> {
                if (part==0) p.grow(1+.08*arch(t),12,12);
                else if (part==1) p.turn(Math.PI/2*t,12,12);
                else p.grow(1-.35*arch(t),12,12);
            }
            case ZOOM -> {
                if (part==1) p.grow(1-.55*arch(t),9.8,9.8);
                circle(p,t,1.1);
            }
            case FREELOOK -> {
                if (part==0) p.grow(1,1-.82*arch(t,.42,.62),12,15);
                else if (part==1) p.move(2.4*sway(t),0).grow(1,1-.82*arch(t,.42,.62),12,15);
                else p.turn(.18*sway(t),12,12);
            }
            case FAKE_PLAYER -> {
                if (part==0) p.move(0,-.6*arch(t));
                else if (part==1) p.grow(1+.04*arch(t),1,11,20);
                else p.turn(Math.PI/2*t,19.6,7.3).grow(1+.18*arch(t),19.6,7.3);
            }
            case SPAWNER -> {
                if (part==2) p.turn(Math.PI/2*roll(t),12,12).grow(1-.14*arch(t),12,12);
            }
            case BEACON -> {
                if (part==1) p.grow(1+.16*arch(t),12,15.9);
                else if (part==2) p.stream(t,.8);
                else if (part==3) p.move(0,-1.3*arch(t)).show(1-.75*arch(t));
            }
            case MACE -> {
                // It swings up and strikes.
                double swing=.26*arch(t,0,.62)-.10*arch(t,.5,.86);
                p.turn(-swing,3.4,20.6);
            }
            case HOURGLASS -> { if (part==0) p.turn(Math.PI*roll(t),12,12); else p.turn(Math.PI*roll(t),12,12).grow(1+.5*arch(t),1,12,18.2); }
            case CHUNKS -> p.move(0,(part==0?-1.3:part==1?.2:1.2)*arch(t,.08*part,.7+.15*part));
            case RISE -> { if (part==0) p.move(0,-1.3*arch(t)); else p.move(0,-1.9*arch(t,.08,.9)); }
            case DROP -> { if (part==0) p.move(0,1.3*arch(t)); else p.move(0,1.9*arch(t,.08,.9)); }
            case GLIDE -> { if (part==0) p.move(1.1*arch(t),0); else p.stream(t); }
            case BOW -> {
                if (part==0) p.grow(1-.04*arch(t),12,12);
                else if (part==1) p.move(-.7*arch(t,0,.6),.7*arch(t,0,.6));
                else p.move(-1.4*arch(t,0,.6)+1.3*arch(t,.5,1),1.4*arch(t,0,.6)-1.3*arch(t,.5,1));
            }
            case TRIDENT -> p.move(1.3*arch(t),-1.3*arch(t));
            case MOB -> {
                p.turn(.12*sway(t),12,12);
                if (part==1) p.grow(1,1-.85*arch(t,.35,.65),12,9.5);
                else if (part==2) p.move(0,.6*arch(t));
            }
            case THROW -> { if (part==0) p.move(.9*arch(t),-.9*arch(t)); else p.stream(t); }
            case ANGLE -> {
                if (part==0) p.grow(1,1-.22*arch(t),3,12);
                else if (part==1) p.grow(1,1-.22*arch(t),12,12);
                else p.move(-1.6*arch(t),0);
            }
            case HIGHLIGHT -> { if (part==1) p.show(1-.75*arch(t)).grow(1-.12*arch(t),12,12); }
            case CUBE -> { if (part==0) p.move(-1*arch(t),arch(t)); else if (part==1) p.move(arch(t),-1*arch(t)); else p.grow(1+.35*arch(t),18.5,5.6); }
            case ARC -> {
                if (part==0) p.stream(t);
                else p.grow(1+.14*arch(t,.45,1),16.4,18);
            }
            case HITBOX -> { if (part==0) p.move(0,-1*arch(t)); else p.grow(1-.17*arch(t),12,12); }
            case TNT -> {
                if (part==1) p.stream(t,.4);
                else if (part==2) p.turn(.5*sway(t),16.4,4.4).grow(1+.25*arch(2*t%1),16.4,4.4);
            }
            case HELPER -> {
                if (part==0) p.turn(.10*sway(t),3,21);
                else if (part==1) p.turn(Math.PI/2*roll(t),18,6);
                else if (part==2) p.grow(1-.7*arch(t,0,.6),6.6,4.8);
                else p.grow(1-.7*arch(t,.4,1),19.4,17.6);
            }
            case COMMAND -> { if (part==1) p.show(1-arch(2*t%1)); }
            case HAMMER -> p.turn(-.30*arch(t,0,.62)+.10*arch(t,.5,.86),3,21);
            case HEAL -> { if (part==0) p.grow(1+.07*arch(2*t%1),12,12); else p.turn(Math.PI/2*roll(t),12,11.8); }
            case COIN -> { if (part==1) p.grow(Math.cos(Math.PI*t),1,12,12); }
            case CART -> {
                if (part==0) p.move(0,-.35*arch(2*t%1));
                else if (part==1) p.move(0,-1.1*arch(2*t%1));
                else p.turn(2*Math.PI*t,part==2?7.6:16.4,20.2);
            }
            case COMBO -> {
                if (part==0) p.move(0,1.5*arch(t,0,.5));
                else p.move(0,-2.2*arch(t,part==1?.25:.1,part==1?.95:.8));
            }
            case RADIUS -> {
                if (part==0) p.grow(1-.10*arch(t),12,12);
                else if (part==2) p.turn(2*Math.PI*t,12,12);
            }
            case LOCK -> { if (part==1) p.move(0,-1.9*arch(t)); else p.grow(1+.05*arch(t),12,16); }
            case REPORT -> { if (part==1) p.grow(1-.14*arch(t),1+.05*sway(t),4,8.6); }
            case REGION -> {
                if (part==0) p.shimmer(t);
                else if (part==1) p.grow(1+.06*arch(t),12,12);
                else p.grow(1+.14*arch(t),12,12);
            }
            case BLOCKED -> { if (part==1) p.turn(Math.PI*roll(t),12,12); }
            case EMOTE -> {
                // The hips stay over the feet, the shoulders lean and the arms wave.
                double lean=.07*sway(t);
                if (part==0) p.move(12*lean,-.7*arch(2*t%1));
                else if (part==1) p.turn(lean,12,21.8);
                else p.turn((part==2?.38:-.42)*sway(t),12,9.8).move(12*lean,0);
            }
            case EVENTS -> {
                if (part==1) p.move(0,-.9*arch(2*t%1));
                else if (part==2) twinkle(p,t,12,15.5,.30);
            }
            case WAYPOINT -> {
                if (part<2) p.move(0,-1.5*arch(t));
                else p.grow(1-.30*arch(t),12,19.6);
                if (part==1) p.grow(1-.20*arch(t),12,7.8);
            }
            case MARKER -> {
                if (part==0) p.move(0,.9*arch(2*t%1));
                else {
                    double gone=arch(t,part==1?0:.18,part==1?.8:1);
                    p.show(1-.85*gone).grow(1-.22*gone,12,10.4);
                }
            }
            case ACCOUNTS -> {
                if (part==0) p.grow(1+.08*arch(t),12,12);
                else p.turn(Math.PI*roll(t),12,12);
            }
            case REFILL -> {
                if (part==0) p.grow(1-.22*arch(t),12,12);
                else p.turn(Math.PI*roll(t),12,12);
            }
            case ASPECT -> {
                if (part==0) p.grow(1+.34*arch(t),1-.16*arch(t),12,12);
                else p.move((part==1?-1.4:1.4)*arch(t),0);
            }
            // It swings up, strikes and comes back from the stone.
            case PICKAXE -> p.turn(-.34*arch(t,0,.62)+.13*arch(t,.5,.86),3.2,20.8);
            case SLOT_LOCK -> {
                if (part==0) p.shimmer(t);
                else if (part==2) p.move(0,-1.1*arch(t));
            }
            case PENCIL -> {
                if (part==0) p.move(1.1*sway(t),-.5*arch(2*t%1));
                else p.stream(t);
            }
            case EYE_OFF -> {
                if (part==0) p.grow(1,1-.30*arch(t),12,12);
                else p.grow(1-.34*arch(t),12,12);
            }
            case SHIELD -> {
                p.turn(.09*sway(t),12,21.8);
                if (part==1) p.grow(1-.20*arch(t),12,10.4);
            }
            // The lid opens a little and falls shut.
            case CHEST -> { if (part>0) p.turn(-.20*arch(t,.05,.75),3,11); }
            case VOLCANO -> {
                if (part>0) {
                    double up=arch(t,.12*(part-1),.12*(part-1)+.76);
                    p.move((part==1?0:part==2?-.8:.8)*up,-1.3*up).show(1-.8*up);
                }
            }
            case THUMB -> p.turn(-.16*arch(t),4,21).move(0,-1.1*arch(t));
            case CIGAR -> {
                if (part==0) p.turn(.05*sway(t),3,19);
                else {
                    double up=arch(t,.12*(part-1),.12*(part-1)+.84);
                    p.move(.7*sway(t+.2*part),-1.2*up).show(1-.65*up);
                }
            }
            case GLASSES -> { p.move(0,1.3*arch(t)); if (part==1) p.stream(t); }
            case AIRDROP -> p.turn((part==0?.11:.15)*sway(part==0?t:t-.05),12,1.6);
            case SKULL -> {
                if (part==0) p.move(0,-.9*arch(t));
                else if (part==1) p.grow(1,1-.86*arch(t,.38,.62),12,10.1).move(0,-.9*arch(t));
                else p.move(0,1.1*arch(2*t%1));
            }
            case ALTAR -> { if (part==1) p.grow(1-.16*arch(2*t%1),1+.20*arch(2*t%1),12,9.8).turn(.18*sway(t),12,9.8); }
            case GEYSER -> {
                if (part==1) p.grow(1,1-.26*arch(t),12,20.4);
                else if (part>1) p.move((part==2?.5:-.5)*arch(t),2.2*arch(t));
            }
            case GEM -> { if (part==1) p.grow(Math.cos(Math.PI*t),1,12,12); }
            case GRAPHICS_CARD -> { if (part>0) p.turn(2*Math.PI*roll(t),part==1?8:17.5,11.1); }
            case ENCHANT -> {
                if (part==0) p.move(0,-.35*arch(t));
                else p.move(0,-.8*arch(t)).turn(Math.PI/2*t,12,3.9).grow(1+.2*arch(t),12,3.9);
            }
            default -> p.grow(1+.16*arch(t),12,12);
        }
    }

    private static void circle(Pose p,double t,double r) {
        double a=2*Math.PI*t;
        p.move(r*Math.sin(a),r*(Math.cos(a)-1));
    }
    /** A star with four rays gives light: a quarter of a turn, smaller in the middle. */
    private static void twinkle(Pose p,double t,double x,double y,double by) {
        p.turn(Math.PI/2*t,x,y).grow(1-by*arch(t),x,y);
    }
    /** Falls out of the picture and comes again from above. */
    private static void fall(Pose p,double t,double x,double y) {
        t=Math.clamp(t,0,1);
        double way=t<.5?glide(t,0,.6)*.9:glide(t,.4,1)-1;
        p.move(x*way,y*way).show(t<.5?1-glide(t,.05,.46):glide(t,.54,.95));
    }
}
