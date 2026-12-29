package nova.visuals;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import nova.visuals.HudLinks.Line;
import nova.visuals.HudLinks.Side;

/**
 * What a config brings, before it is applied: the screen with its widgets where they will stand, in front of a valley of blocks, and the icons of all
 * features that it switches on. Read once from the values, then painted on any thread.
 */
record ConfigPreview(List<ConfigPreview.Box> widgets,List<MenuIcon> features,int accent,ConfigScene scene) {
    /** The place in the window: the screen, then the name, the commands and the features. */
    static final int X=776,W=892,H=500,TILES_Y=Menu.STAGE_Y+H+152,END=1016,HEIGHT=END+32;
    private static final int CELL=46,ACROSS=16,DOWN=54;
    /** The screen on which the widgets are laid out, in the units of EnemyHud.unit. */
    private static final double WIDE=1920,HIGH=1080;

    /** A widget with its middle and its size, all as a part of the screen. */
    record Box(String id,MenuIcon icon,double x,double y,double w,double h) {}
    private record Feature(String key,MenuIcon icon) {}
    /** Everything with a switch of its own that is not a Panel. */
    private static final List<Feature> FEATURES=List.of(
            new Feature("ambientParticles",MenuIcon.SPARKLES),new Feature("nebulaSky",MenuIcon.NEBULA),new Feature("fog",MenuIcon.FOG),
            new Feature("timeWeather",MenuIcon.WEATHER),new Feature("fullbright",MenuIcon.FULLBRIGHT),new Feature("motionBlur",MenuIcon.MOTION_BLUR),
            new Feature("spawnerZone",MenuIcon.SPAWNER),new Feature("beaconRange",MenuIcon.BEACON),new Feature("inventory",MenuIcon.INVENTORY),
            new Feature("armorInfo",MenuIcon.ARMOR),new Feature("potions",MenuIcon.POTION),new Feature("minimap",MenuIcon.MINIMAP),
            new Feature("watermark",MenuIcon.WATERMARK),new Feature("smoothUi",MenuIcon.SMOOTH),new Feature("notifications",MenuIcon.BELL),
            new Feature("mediaPlayer",MenuIcon.MUSIC),new Feature("enchantHelper",MenuIcon.ENCHANT),new Feature("nametag",MenuIcon.NAMETAG),
            new Feature("enemyTracker",MenuIcon.TARGET),new Feature("pearlHelper",MenuIcon.PEARL),new Feature("targetEsp",MenuIcon.TARGET_ESP),
            new Feature("blockOutline",MenuIcon.BLOCK),new Feature("playerArrows",MenuIcon.ARROWS),new Feature("crosshair",MenuIcon.CROSSHAIR),
            new Feature("zoom",MenuIcon.ZOOM),new Feature("freelook",MenuIcon.FREELOOK),new Feature("trails",MenuIcon.TRAILS),
            new Feature("auras",MenuIcon.AURAS),new Feature("jumpPulse",MenuIcon.JUMP_PULSE),new Feature("wings",MenuIcon.WINGS),
            new Feature("hands",MenuIcon.HANDS),new Feature("capes.enabled",MenuIcon.CAPE),new Feature("totem.enabled",MenuIcon.TOTEM),
            new Feature("constellations",MenuIcon.CONSTELLATIONS),new Feature("shatter",MenuIcon.SHATTER));

    static ConfigPreview of(Map<String,String> values) {
        var on=new ArrayList<MenuIcon>();
        for (var feature:FEATURES) if (yes(values,feature.key)) on.add(feature.icon);
        Panel panel;
        for (int i=0;(panel=Panels.visual(i))!=null;i++) if (yes(values,panel.id)) on.add(panel.icon);
        return new ConfigPreview(new Layout(values).boxes(),List.copyOf(on),(int)number(values,"style.accent",-1),ConfigScene.of(values));
    }
    static boolean yes(Map<String,String> values,String key) { return "true".equals(values.get(key)); }
    static double number(Map<String,String> values,String key,double fallback) {
        try {
            double n=Double.parseDouble(values.getOrDefault(key,""));
            return Double.isFinite(n)?n:fallback;
        } catch (NumberFormatException e) { return fallback; }
    }

    /** The places of the widgets as HudPiece and HudLinks find them, without the game. */
    private static final class Layout {
        private final Map<String,String> values;
        private final Map<String,Box> placed=new HashMap<>();
        Layout(Map<String,String> values) {
            this.values=values;
            if (yes(values,"minimap")) put("minimap",MenuIcon.MINIMAP,Minimap.W,Minimap.H,"minimap.size","minimap.x","minimap.y",0,0,17);
            if (yes(values,"inventory")) put("inventory",MenuIcon.INVENTORY,InventoryHud.W,InventoryHud.H,"inventoryScale","inventoryX","inventoryY",HudSettings.INVENTORY_X,HudSettings.INVENTORY_Y,17);
            if (yes(values,"enemyTracker") && !yes(values,"enemy.onTarget")) put("enemy",MenuIcon.TARGET,EnemyHud.WIDTH,EnemyHud.HEIGHT,"scale","x","y",.5,.68,17);
            if (yes(values,"watermark")) put("watermark",MenuIcon.WATERMARK,Math.min(WatermarkHud.MAX_W,60+92*count("watermark.chip")),WatermarkHud.H,"watermark.size","watermark.x","watermark.y",.5,0,12);
            if (yes(values,"cooldowns")) put("cooldowns",MenuIcon.HOURGLASS,240,WatermarkHud.H,"cooldowns.size","cooldowns.x","cooldowns.y",.5,.8,12);
            if (yes(values,"mediaPlayer")) put("media",MenuIcon.MUSIC,MediaHud.Card.WIDE,MediaHud.Card.HIGH,"mediaPlayer.size","mediaPlayer.x","mediaPlayer.y",MediaHud.DEFAULT_X,MediaHud.DEFAULT_Y,12);
            if (yes(values,"notifications")) {
                boolean above=yes(values,"notifications.chip2");
                put("notifications",MenuIcon.BELL,NotificationsHud.CARD_W,NotificationsHud.CARD_H,"notifications.p2","notifications.x","notifications.y",1,above?0:1,values.containsKey("notifications.x")?0:16);
            }
            if (yes(values,"armorInfo")) stack("armor",MenuIcon.ARMOR,4,number(values,"armorScale",100),number(values,"armorX",.76),number(values,"armorY",.5),values.getOrDefault("armorDock","BOTTOM"));
            String[] group=values.getOrDefault("potions.group","").split(",");
            if (yes(values,"potions") && group.length==4) {
                var own=Map.of("x",group[0],"y",group[1],"size",group[3]);
                stack("potions",MenuIcon.POTION,3,number(own,"size",100),number(own,"x",.04),number(own,"y",.5),group[2]);
            }
        }
        private int count(String key) {
            int n=0;
            for (int i=0;values.containsKey(key+i);i++) if (yes(values,key+i)) n++;
            return n;
        }
        private void put(String id,MenuIcon icon,double w,double h,String size,String x,String y,double firstX,double firstY,double edge) {
            double s=Math.clamp(number(values,size,100),HudSettings.MIN,HudSettings.MAX)/100;
            int pins=(int)number(values,"screenPin."+id,0);
            w*=s;
            h*=s;
            add(id,icon,inside(number(values,x,firstX)*WIDE,w,WIDE,(pins&(HudPiece.LEFT|HudPiece.RIGHT))!=0?0:edge),
                    inside(number(values,y,firstY)*HIGH,h,HIGH,(pins&(HudPiece.TOP|HudPiece.BOTTOM))!=0?0:edge),w,h);
        }
        private void stack(String id,MenuIcon icon,int count,double size,double x,double y,String dock) {
            double s=Math.clamp(size,HudSettings.MIN,HudSettings.MAX)/100,w=ArmorHud.W*s,h=ArmorHud.height(count)*s;
            add(id,icon,inside(x*WIDE,w,WIDE,0),inside(dock.equals("TOP")?0:dock.equals("BOTTOM")?HIGH:y*HIGH,h,HIGH,0),w,h);
        }
        private static double inside(double middle,double size,double end,double edge) {
            double half=size/2+edge;
            return Math.clamp(middle,Math.min(half,end/2),Math.max(end-half,end/2));
        }
        private void add(String id,MenuIcon icon,double x,double y,double w,double h) { placed.put(id,new Box(id,icon,x,y,w,h)); }

        List<Box> boxes() {
            var found=new ArrayList<Box>();
            for (String id:List.copyOf(placed.keySet())) attach(id,0);
            // Always the same order, so that equal previews are equal.
            placed.keySet().stream().sorted().forEach(id->{
                var b=placed.get(id);
                found.add(new Box(id,b.icon,b.x/WIDE,b.y/HIGH,b.w/WIDE,b.h/HIGH));
            });
            return List.copyOf(found);
        }
        private Box attach(String id,int depth) {
            var own=placed.get(id);
            String[] link=values.getOrDefault("attach."+id,"").split(",");
            if (own==null || link.length!=4 || depth>8) return own;
            var parent=attach(link[0],depth+1);
            if (parent==null) return own;
            try {
                var side=Side.valueOf(link[1]);
                double gap="false".equals(values.get("widgetMerge"))?HudLinks.GAP:0,offset=Double.parseDouble(link[3]);
                boolean upright=side.upright();
                double way=side==Side.ABOVE || side==Side.LEFT?-1:1;
                double across=way*((upright?parent.h+own.h:parent.w+own.w)/2+gap);
                double spare=upright?(parent.w-own.w)/2:(parent.h-own.h)/2,apart=upright?(parent.w+own.w)/2:(parent.h+own.h)/2;
                double along=offset+switch(Line.valueOf(link[2])) {
                    case START -> -spare;
                    case CENTER -> 0;
                    case END -> spare;
                    case BEFORE -> -apart;
                    case AFTER -> apart;
                };
                own=new Box(id,own.icon,parent.x+(upright?along:across),parent.y+(upright?across:along),own.w,own.h);
                placed.put(id,own);
            } catch (IllegalArgumentException e) { /* It stands alone. */ }
            return own;
        }
    }

    // ---- The picture ----
    /** With tiles the features leave room for the commands. */
    void paint(Menu m,String name,String note,boolean code,boolean tiles) {
        m.stroke(1.6f,m.light?0xdde0eb:0x2a2a2e);
        m.g.drawLine(X-24,Menu.STAGE_Y,X-24,END);
        screen(m,X,Menu.STAGE_Y);
        int line=Menu.STAGE_Y+H+36;
        RowList.write(m,name,X+4,line,32,Menu.SEMIBOLD,m.text,W-8);
        if (code) MenuIcon.LINK.draw(m.g,X+15,line+38,22,m.gearColor(false));
        RowList.write(m,note,code?X+36:X+4,line+38,21,Menu.MEDIUM,code?m.text:m.secondary,W-40);
        int top=tiles?TILES_Y+Menu.OPTION_H/2+34:line+88,room=ACROSS*((END-top-22-CELL)/DOWN+1),count=features.size(),shown=count>room?room-1:count;
        RowList.write(m,Lang.count(count,"{0} feature on","{0} features on"),X+4,top,21,Menu.SEMIBOLD,m.secondary,W-8);
        for (int i=0;i<Math.min(count,room);i++) {
            int x=X+i%ACROSS*(W-CELL)/(ACROSS-1),y=top+22+i/ACROSS*DOWN;
            m.box(x,y,CELL,CELL,13,m.tile());
            m.zone(x,y,CELL,CELL);
            if (i<shown) features.get(i).draw(m.g,x+CELL/2.,y+CELL/2.,27,tint(m));
            else m.centeredControl("+"+(count-shown),x+CELL/2,y+CELL/2,19,m.text,CELL-4);
        }
    }
    /** The accent that the config brings. */
    private int tint(Menu m) { return accent<0?m.style.visibleAccent():m.style.withAccent(accent).visibleAccent(); }

    private void screen(Menu m,int x,int y) {
        var g=m.g;
        var frame=new RoundRectangle2D.Double(x,y,W,H,40,40);
        // A hole. The valley is drawn below the window, so that the widgets stand in front of it.
        var solid=g.getComposite();
        g.setComposite(AlphaComposite.Src);
        g.setColor(new Color(m.light?0x00fafafd:0x00141416,true));
        g.fill(frame);
        g.setComposite(solid);
        var clip=g.getClip();
        g.clip(frame);
        // What is always there: the hotbar and the middle of the screen.
        int cx=x+W/2,cy=y+H/2,slot=20;
        g.setColor(new Color(0x7a101114,true));
        g.fillRect(cx-9*slot/2-2,y+H-slot-6,9*slot+4,slot+4);
        g.setColor(new Color(0x38ffffff,true));
        for (int i=0;i<9;i++) g.fillRect(cx-9*slot/2+i*slot+1,y+H-slot-3,slot-2,slot-2);
        g.setColor(new Color(0xd8ffffff,true));
        g.fillRect(cx-9,cy-1,18,2);
        g.fillRect(cx-1,cy-9,2,8);
        g.fillRect(cx-1,cy+1,2,8);
        for (var b:widgets) {
            double w=b.w*W,h=b.h*H;
            var old=g.getTransform();
            g.translate(x+Math.clamp(b.x*W-w/2,0,Math.max(0,W-w)),y+Math.clamp(b.y*H-h/2,0,Math.max(0,H-h)));
            new Widget(m,b,w,h,tint(m)).paint();
            g.setTransform(old);
        }
        g.setClip(clip);
    }

    /** One widget from its upper left corner, with what it usually shows. */
    private record Widget(Menu m,Box box,double w,double h,int tint) {
        private void fill(double x,double y,double w,double h,double round,int argb) {
            m.g.setColor(new Color(argb,true));
            m.g.fill(new RoundRectangle2D.Double(x,y,w,h,round,round));
        }
        /** Something that looks like words. */
        private void words(double x,double middle,double w,double thick,boolean strong) {
            fill(x,middle-thick/2,w,thick,thick,strong?m.light?0xb0404552:0xd8ffffff:m.light?0x60555764:0x60ffffff);
        }
        private int well() { return m.light?0x16202840:0x18ffffff; }
        void paint() {
            fill(0,0,w,h,Math.min(18,Math.min(w,h)*.5),m.light?0xeaf6f7fb:0xe617181c);
            switch(box.id) {
                case "minimap" -> minimap();
                case "inventory" -> slots();
                case "armor","potions" -> column(box.id.equals("armor")?4:3);
                case "media" -> media();
                case "enemy" -> enemy();
                case "watermark" -> chips();
                default -> line();
            }
        }
        private void minimap() {
            double e=w*.03,s=w-2*e,p=s/12;
            int[] tones={0xff4d7a3f,0xff5b8a49,0xff6b9a55,0xff3f6da8,0xffa89a6c};
            for (int i=0;i<144;i++) {
                int px=i%12,py=i/12;
                double wave=Math.sin(px*.7+py*.25)+Math.cos(py*.8-px*.3);
                m.g.setColor(new Color(tones[wave>1.2?3:wave>.95?4:wave>.2?0:wave>-.8?1:2]));
                m.g.fill(new Rectangle2D.Double(e+px*p,e+py*p,p+.3,p+.3));
            }
            MenuIcon.SEND.draw(m.g,w/2,e+s/2,w*.15,0xffffff);
            words(w*.2,(e+s+h)/2,w*.6,Math.max(2,h*.02),true);
        }
        private void slots() {
            double gap=w*.012,s=Math.min((w-10*gap)/9,(h-4*gap)/3),left=(w-9*s-8*gap)/2,up=h-3*s-3.5*gap;
            int[] things={0,0,0x8a6a45,0,0x7d7d80,0,0,0x6fb7c9,0,0x5f8f4a,0,0,0xc9a34e,0,0,0x8a6a45,0,0,0,0x7d7d80,0,0,0,0x9b5dc4,0,0,0xb84e45};
            words(left,up/2,w*.3,Math.max(2,h*.035),true);
            for (int i=0;i<27;i++) {
                double x=left+i%9*(s+gap),y=up+i/9*(s+gap);
                fill(x,y,s,s,s*.3,well());
                if (things[i]!=0) fill(x+s*.24,y+s*.24,s*.52,s*.52,0,0xff000000|things[i]);
            }
        }
        private void column(int count) {
            double pad=h*.03,step=(h-2*pad)/count,s=Math.min(w*.56,step*.62);
            for (int i=0;i<count;i++) {
                double y=pad+i*step;
                fill((w-s)/2,y+step*.06,s,s,s*.3,well());
                box.icon.draw(m.g,w/2,y+step*.06+s/2,s*.72,tint);
                fill(w*.2,y+step*.8,w*.6,step*.07,step*.07,well());
                fill(w*.2,y+step*.8,w*.6*(1-.2*i),step*.07,step*.07,0xff000000|tint);
            }
        }
        private void media() {
            double p=h*.13,s=h-2*p,x=p+s+p*1.2,room=w-x-p*1.5;
            fill(p,p,s,s,s*.25,0x60000000|tint&0xffffff);
            MenuIcon.MUSIC.draw(m.g,p+s/2,h/2,s*.55,tint);
            words(x,h*.27,room*.7,h*.08,true);
            words(x,h*.47,room*.45,h*.065,false);
            fill(x,h*.71,room,h*.06,h*.06,well());
            fill(x,h*.71,room*.4,h*.06,h*.06,0xff000000|tint);
        }
        private void enemy() {
            double p=h*.13,s=h-2*p,x=p+s+p*1.2,room=w-x-p*1.5;
            fill(p,p,s,s,s*.2,0xff8d6248);
            fill(p,p,s,s*.3,s*.2,0xff4a3020);
            fill(p+s*.2,p+s*.46,s*.18,s*.12,0,0xff3b4fa0);
            fill(p+s*.62,p+s*.46,s*.18,s*.12,0,0xff3b4fa0);
            words(x,h*.3,room*.55,h*.09,true);
            fill(x,h*.6,room,h*.12,h*.12,well());
            fill(x,h*.6,room*.72,h*.12,h*.12,0xff000000|tint);
        }
        private void chips() {
            box.icon.draw(m.g,h*.62,h/2,h*.62,tint);
            double from=h*1.1,room=w-from-h*.4;
            int count=Math.max(1,(int)Math.round(room/(h*2)));
            for (int i=0;i<count;i++) words(from+i*room/count,h/2,room/count*.7,h*.17,i==0);
        }
        private void line() {
            double s=Math.min(h*.62,w*.6),at=h*.6,from=at+s/2+h*.18,room=w-from-h*.35;
            box.icon.draw(m.g,at,h/2,s,tint);
            words(from,h*.38,room*.6,h*.13,true);
            words(from,h*.64,room,h*.1,false);
        }
    }
}
