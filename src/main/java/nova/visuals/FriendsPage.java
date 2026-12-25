package nova.visuals;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.resources.Identifier;
import nova.visuals.FriendsApi.Contact;
import nova.visuals.FriendsAtlas.Tile;
import nova.visuals.HomePage.Place;
import org.joml.Matrix3x2f;
import static nova.visuals.FriendsAtlas.*;

/**
 * Friends: living cards like the ones of Home. What the cards say is laid out anew only when Friends has changed, and friends.fsh
 * draws everything that moves. All cards of a theme are one element with one draw call. Render thread only.
 */
final class FriendsPage {
    /** Loaded together with the other pipelines. */
    static final class Pipeline {
        private static final Identifier SHADER=Identifier.fromNamespaceAndPath("nova_visuals","core/friends");
        static final RenderPipeline CARDS=RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/friends"))
                .withVertexShader(SHADER).withFragmentShader(SHADER)
                .withBindGroupLayout(BindGroupLayouts.PROJECTION)
                .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
                .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
                .withBindGroupLayout(BindGroupLayouts.SAMPLER1)
                .withBindGroupLayout(BindGroupLayouts.SAMPLER2)
                .withVertexBinding(0,VertexFormat.builder(0)
                        .addAttribute("Position",GpuFormat.RGB32_FLOAT)
                        .addAttribute("Color",GpuFormat.RGBA8_UNORM)
                        .addAttribute("UV0",GpuFormat.RG32_FLOAT)
                        .addAttribute("UV1",GpuFormat.RG16_SINT)
                        .addAttribute("UV2",GpuFormat.RG16_SINT)
                        .addAttribute("UV3",GpuFormat.RG32_FLOAT)
                        .addAttribute("LineWidth",GpuFormat.R32_FLOAT).build())
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
                .withCull(false).build();
    }

    // ---- The layout, in units of the menu. friends.fsh knows some of the sizes. ----
    /** Everything opens at the right side of the lobby. The wide cards leave room for the players on the left. */
    private static final int MAIN=982,SIDE=480,END=Studio.X+Studio.W-42,WIDE_X=END-MAIN,SIDE_X=END-SIDE,TOP=Studio.Y+130;
    private static final Place HERO_AT=new Place(WIDE_X,TOP,MAIN,430),TALK_AT=new Place(WIDE_X,Studio.Y+37,MAIN,150),ME_AT=new Place(SIDE_X,TOP,SIDE,430),
            LIST_AT=new Place(SIDE_X,TOP,SIDE,738),RECENT_AT=new Place(WIDE_X,TOP,MAIN,436),ALERTS_AT=new Place(WIDE_X,TOP,MAIN,280),
            FORM_AT=new Place(WIDE_X,TOP,MAIN,738),CHAT_AT=new Place(WIDE_X,Studio.Y+209,MAIN,1018),
            LOBBY_AT=new Place(Studio.X,Studio.Y,Studio.W,Studio.H),DECK_AT=new Place(Studio.X+60,Studio.Y+997,1484,232);
    private static final int ROW=76,ROW_H=72,TILE_W=221,TILE_H=156,FRIEND_W=298,FRIEND_H=330;

    // The kinds of friends.fsh.
    private static final int WORDS=0,PICTURE=1,HERO=2,CARD=3,ME=4,LOBBY=5,SWITCH=6,BOX=7,FRAME=8,FRIEND=9,ROUND=10,DOT=11,SPINNER=12,RING=13;

    // The colors by what they mean. Everything from FIXED on is a color itself.
    private static final int TEXT=0,SECOND=1,MUTED=2,ACCENT=3,WARN=4,INK=5,FIXED=1<<24,WHITE=FIXED|0xf6f3fa,SNOW=FIXED|0xb7b0bd;
    private int rgb(int role) {
        boolean light=theme==1;
        return role>=FIXED?role&0xffffff:switch(role) {
            case TEXT -> light?0x202129:0xeeeeee;
            case SECOND -> light?0x555764:0xa5a5a5;
            case MUTED -> light?0x696b77:0x919191;
            case ACCENT -> accent;
            // Small words in the accent have to be readable on white too.
            case INK -> light?mix(accent,0x202129,.36):accent;
            default -> light?0xb41932:0xff777a;
        };
    }
    private int tileRgb(double hover) { return theme==1?mix(0xeceef6,0xdfe3f0,hover):mix(0x222226,0x303036,hover); }
    private static int mix(int a,int b,double t) { return t<=0?a:t>=1?b:Wings.mix(a,b,t)&0xffffff; }
    private static int statusRgb(String status) {
        return switch(status) { case "Online" -> 0x3cbf90; case "Away" -> 0xe7ac46; case "Busy" -> 0xe86378; default -> 0x85868f; };
    }

    // ---- What is on the page ----
    private enum Part { LOBBY,DECK,HERO,CIRCLE,BANNER,ME,LIST,RECENT,ALERTS,CHAT,FORM }
    private static final Part[] PARTS=Part.values();
    /** When a card begins to appear on a fresh page, in milliseconds. */
    private static int delay(Part part) {
        return switch(part) {
            case LOBBY -> 0; case DECK -> 420; default -> 120;
        };
    }

    private record Label(Tile tile,double x,double cy,int role) {}
    /** An icon, where it is, and what makes it play. */
    private record Spot(MenuIcon symbol,double x,double y,double size,int role,double left,double top,double w,double h) {}
    /** The icons of a card for both themes. They stay the same objects as long as nothing about them has changed. */
    private final class Icons {
        final IconStage.Clock clock;
        ArrayList<Spot> spots=new ArrayList<>(),before=new ArrayList<>();
        private final IconLayer.Icon[][] sets=new IconLayer.Icon[2][];
        private final int[] inks=new int[2];
        Icons(double lead) { clock=new IconStage.Clock(lead); }
        void restart() {
            before=spots;
            spots=new ArrayList<>();
        }
        void finish() {
            if (spots.equals(before)) return;
            sets[0]=sets[1]=null;
        }
        IconLayer.Icon[] get() {
            if (sets[theme]!=null && inks[theme]==accent) return sets[theme];
            inks[theme]=accent;
            var all=sets[theme]=new IconLayer.Icon[spots.size()];
            for (int i=0;i<all.length;i++) {
                var s=spots.get(i);
                float size=(float)s.size/24;
                all[i]=new IconLayer.Icon(s.symbol,(float)s.x,(float)s.y,size,size,rgb(s.role),1,null,
                        (float)s.left,(float)s.top,(float)(s.left+s.w),(float)(s.top+s.h));
            }
            return all;
        }
    }
    private record Job(Icons set,int left,int top,int w,int h,double x,double y,double scale,double opacity) {}
    private final ArrayList<Job> jobs=new ArrayList<>();

    /** A part of a card that scrolls. The one of a conversation starts at its lower end. */
    private static final class Area {
        final Place view;
        final boolean up;
        double length,target,at,grab;
        float heat;
        boolean held;
        Area(Place view,boolean up) { this.view=view; this.up=up; }
        double limit() { return Math.max(0,length-view.h()); }
        /** Where the zero of the content is on the page. */
        double origin() { return up?view.y()+view.h()+at:view.y()-at; }
        double barH() { return Math.max(56,(double)view.h()*view.h()/length); }
        double barY() {
            double part=limit()==0?0:at/limit();
            return view.y()+(up?1-part:part)*(view.h()-barH());
        }
        void drag(double py) {
            double part=Math.clamp((py-grab-view.y())/(view.h()-barH()),0.,1.);
            target=at=(up?1-part:part)*limit();
        }
        void advance(double dt) {
            target=Math.clamp(target,0.,limit());
            at=near(at,target,dt,16,.05);
        }
    }

    private enum Look { NONE,SOFT,LIT,GLASS,BOWL,DISC,SWITCH,GHOST }
    /** Something to press. It keeps its light while the page around it is laid out anew. */
    private static final class Button {
        final String command;
        Look look;
        double x,y,w,h;
        boolean area,icon,lit,warn,off;
        float hover,press,on,pulse;
        Tile word,second,picture;
        double wordX,wordY;
        Toggle toggle;
        /** Somebody to play with: the head, the state and its color. */
        boolean seat;
        int color;
        Button(String command) { this.command=command; }
    }
    /** A line for text on the page. */
    private static final class Field {
        final FriendsField model;
        double x,y,w,h,inset,scroll;
        boolean icon;
        Tile hint;
        float focus;
        Field(FriendsField model) { this.model=model; }
    }

    private final class Card {
        final Part part;
        final Icons icons,rows;
        Place at;
        String key="";
        long since,changed,gone;
        double height;
        float hover;
        int seen;
        ArrayList<Label> labels=new ArrayList<>();
        ArrayList<Button> buttons=new ArrayList<>();
        ArrayList<Field> fields=new ArrayList<>();
        /** The icons that belong to no button. */
        ArrayList<Place> marks=new ArrayList<>();
        Card(Part part) {
            this.part=part;
            icons=new Icons(.35+delay(part)*.001);
            rows=new Icons(.4);
        }
    }
    private final Card[] cards=new Card[PARTS.length];
    private final HashMap<String,Button> buttons=new HashMap<>();
    private final IdentityHashMap<FriendsField,Field> fields=new IdentityHashMap<>();
    private final Area list=new Area(new Place(LIST_AT.x()+8,LIST_AT.y()+222,464,502),false);
    private final Area talk=new Area(new Place(CHAT_AT.x()+16,CHAT_AT.y()+20,950,814),true);

    final FriendsAtlas atlas;
    private final Friends friends=Friends.get();
    private final long created=System.nanoTime();
    private long start,now,last;
    private int built=-1,round;

    FriendsPage(FriendsAtlas atlas) { this.atlas=atlas; }

    // ---- Laying out ----
    private Card card(Part part,Place at,String key) {
        var c=cards[part.ordinal()];
        if (c==null || c.gone!=0) {
            c=cards[part.ordinal()]=new Card(part);
            // What was there before leaves first.
            c.since=now+(part==Part.LOBBY?0:part==Part.DECK?120_000_000L:40_000_000L);
            c.height=at.h();
        } else if (!c.key.equals(key)) c.changed=now;
        c.at=at;
        c.key=key;
        c.seen=round;
        c.labels=new ArrayList<>();
        c.buttons=new ArrayList<>();
        c.fields=new ArrayList<>();
        c.marks=new ArrayList<>();
        c.icons.restart();
        c.rows.restart();
        return c;
    }
    private float label(Card c,String text,double x,double cy,int size,int face,int role,int room) {
        var tile=atlas.text(text,face,size,room);
        c.labels.add(new Label(tile,x,cy,role));
        return tile.wide;
    }
    private void middle(Card c,String text,double cx,double cy,int size,int face,int role,int room) {
        var tile=atlas.text(text,face,size,room);
        c.labels.add(new Label(tile,cx-tile.wide*.5,cy,role));
    }
    private void mark(Card c,MenuIcon icon,double x,double y,double size,int role,Place zone) {
        c.icons.spots.add(new Spot(icon,x,y,size,role,zone.x(),zone.y(),zone.w(),zone.h()));
        c.marks.add(zone);
    }
    private void heading(Card c,MenuIcon icon,String title,int role) {
        mark(c,icon,c.at.x()+44,c.at.y()+45,33,role,new Place(c.at.x()+20,c.at.y()+15,320,60));
        label(c,title,c.at.x()+73,c.at.y()+45,31,SEMIBOLD,role,0);
    }
    private Button button(Card c,String command,Look look,double x,double y,double w,double h) {
        var b=buttons.computeIfAbsent(c.part.name()+' '+command,k->new Button(command));
        b.look=look;
        b.x=x;
        b.y=y;
        b.w=w;
        b.h=h;
        b.area=b.icon=b.lit=b.warn=b.off=b.seat=false;
        b.word=b.second=b.picture=null;
        c.buttons.add(b);
        return b;
    }
    /** The icon and the word of a button, both together in its middle. Either can be missing. */
    private void fill(Card c,Button b,MenuIcon icon,String word,int size) {
        double wide=0,room=icon==null?0:size+6;
        if (word!=null) {
            b.word=atlas.text(word,SEMIBOLD,size,(int)(b.w-room-(b.look==Look.NONE?6:24)));
            wide=b.word.wide+(icon==null?0:11);
        }
        double x=b.x+(b.w-room-wide)*.5;
        b.wordX=x-b.x+(icon==null?0:room+11);
        b.wordY=b.h*.5;
        if (icon!=null) spot(c,b,icon,word==null?b.x+b.w*.5:x+room*.5,b.y+b.h*.5,room,ink(b,true));
    }
    private void spot(Card c,Button b,MenuIcon icon,double x,double y,double size,int role) {
        b.icon=true;
        (b.area?c.rows:c.icons).spots.add(new Spot(icon,x,y,size,role,b.x,b.y,b.w,b.h));
    }
    private static int ink(Button b,boolean icon) {
        if (b.look==Look.GLASS || b.look==Look.BOWL) return b.warn?FIXED|0xff8f92:WHITE;
        return b.warn?WARN:icon?b.lit || b.look==Look.LIT?ACCENT:SECOND:TEXT;
    }
    private Button disc(Card c,String command,Look look,MenuIcon icon,double cx,double cy,double r,boolean lit) {
        var b=button(c,command,look,cx-r,cy-r,2*r,2*r);
        b.lit=lit;
        return discIcon(c,b,icon,r);
    }
    private Button discIcon(Card c,Button b,MenuIcon icon,double r) {
        spot(c,b,icon,b.x+r,b.y+r,r*1.03,ink(b,true));
        return b;
    }
    private Field field(Card c,FriendsField model,MenuIcon icon,String hint,double x,double y,double w,double h) {
        var f=fields.computeIfAbsent(model,Field::new);
        f.x=x;
        f.y=y;
        f.w=w;
        f.h=h;
        f.inset=icon==null?26:h>70?76:58;
        f.icon=icon!=null;
        f.hint=atlas.text(hint,REGULAR,h>70?27:24,0);
        if (icon!=null) c.icons.spots.add(new Spot(icon,x+f.inset*.5,y+h*.5,h>70?35:28,friends.focused()==model?ACCENT:SECOND,x,y,w,h));
        c.fields.add(f);
        return f;
    }

    private void build() {
        built=friends.revision;
        round++;
        var page=friends.page();
        var other=friends.other();
        stage(page,page==Friends.Page.LOBBY?other:null);
        if (page==Friends.Page.LOBBY && other!=null) deck(other);
        else if (page==Friends.Page.LOGIN) welcome();
        else if (!page.outside() && page!=Friends.Page.CHAT) seats();
        switch(page) {
            case LOGIN -> {}
            case GOOGLE,MICROSOFT,NICKNAME -> sign(page);
            case ADD,PROFILE,PERSON -> form(page,other);
            case CHAT -> {
                card(Part.HERO,TALK_AT,"");
                banner(other);
                chat(other);
            }
            default -> {
                switch(friends.panel()) {
                    case LIST -> list();
                    case CHATS -> recent();
                    case ALERTS -> alerts();
                    case ME -> me();
                    case CIRCLE -> {
                        card(Part.HERO,HERO_AT,"");
                        circle();
                    }
                    case NONE -> {}
                }
            }
        }
        room=page==Friends.Page.LOGIN?0:page!=Friends.Page.HUB && page!=Friends.Page.LOBBY?2:switch(friends.panel()) { case NONE -> 0; case LIST,ME -> 1; default -> 2; };
        notice=friends.notice().isEmpty()?notice:atlas.text(friends.notice(),MEDIUM,23,820);
        noticeOn=!friends.notice().isEmpty();
        noticeBad=friends.bad();
        for (var c:cards) {
            if (c==null) continue;
            if (c.seen!=round && c.gone==0) c.gone=now;
            if (c.seen==round) {
                c.icons.finish();
                c.rows.finish();
            }
        }
        if (buttons.size()>3000) buttons.clear();
    }
    private Tile notice;
    private boolean noticeOn,noticeBad;
    private float noticeShown;
    private double noticeX,noticeY;

    // ---- The circle around you ----
    /** Has to be the same as in friends.fsh. */
    private static final double SUN_X=738,SUN_Y=206,SQUASH=.40,LEAN_X=.97815,LEAN_Y=-.20791,ORBIT=112,ORBIT_STEP=51;
    private static final int[] SEATS={3,5,7};
    private static final double[] SPIN={.115,.082,.058};
    private static final class Head {
        final String name;
        Tile face,title,state;
        int orbit,unread,color;
        boolean here;
        double seat,angle,r,x,y,depth;
        float hover,shown,dim;
        Head(String name) { this.name=name; }
    }
    private final ArrayList<Head> heads=new ArrayList<>(),order=new ArrayList<>();
    private double spin,calm;
    private Tile own;
    private final HomePage.Count[] counts={new HomePage.Count(),new HomePage.Count(),new HomePage.Count()};

    private void circle() {
        var c=card(Part.CIRCLE,HERO_AT,"");
        int x=HERO_AT.x(),y=HERO_AT.y();
        int online=friends.online(),unread=friends.unread(),all=friends.count("friends"),requests=friends.count("requests");
        String title=!friends.known()?"Connecting":unread>0?unread==1?"1 new message":Math.min(unread,999)+" new messages"
                :requests>0?requests==1?"1 friend request":requests+" friend requests":all==0?"Start your circle"
                :online>0?online==1?"1 friend online":online+" friends online":"All quiet now";
        label(c,"Your circle",x+40,y+66,28,MEDIUM,SNOW,0);
        label(c,title,x+38,y+128,(int)Math.min(62,62*448/width(title,SEMIBOLD,62)),SEMIBOLD,WHITE,0);
        String[] names={"Friends","Online","Unread"};
        for (int i=0;i<3;i++) label(c,names[i],x+40+i*142,y+385,22,MEDIUM,SNOW,0);
        own=friends.name().isEmpty()?null:atlas.picture(FACE,friends.name(),64);
        seat(friends.circle());
    }
    /** Whoever is online sits close to the star, the others go around farther away. */
    private void seat(List<Contact> circle) {
        var before=new ArrayList<>(heads);
        heads.clear();
        int[] taken=new int[3];
        for (int pass=0;pass<2;pass++) for (var c:circle) {
            if (c.online()!=(pass==0) || heads.size()==15) continue;
            int orbit=pass==0?0:2;
            while (taken[orbit]==SEATS[orbit]) orbit+=pass==0?1:-1;
            taken[orbit]++;
            sit(before,c.name(),orbit,c);
        }
        for (int orbit=0;orbit<3;orbit++) {
            int n=0,i=0;
            for (var h:heads) if (h.orbit==orbit) n++;
            for (var h:heads) if (h.orbit==orbit) h.seat=2*Math.PI*i++/n+orbit*1.9+.4;
        }
        for (var h:heads) if (h.r==0) {
            h.angle=h.seat;
            h.r=ORBIT+ORBIT_STEP*h.orbit-34;
        }
        order.clear();
        order.addAll(heads);
    }
    private void sit(List<Head> before,String name,int orbit,Contact c) {
        Head h=null;
        for (var old:before) if (old.name.equals(name)) h=old;
        if (h==null) h=new Head(name);
        h.here=c.online();
        h.orbit=orbit;
        h.unread=c.unread();
        h.face=atlas.picture(FACE,name,50);
        h.color=statusRgb(c.status());
        h.title=atlas.text(name,SEMIBOLD,20,220);
        h.state=atlas.text(about(c),REGULAR,17,240);
        heads.add(h);
    }

    // ---- What is said about somebody ----
    private static final ZoneId ZONE=ZoneId.systemDefault();
    private static final DateTimeFormatter CLOCK=DateTimeFormatter.ofPattern("HH:mm",Locale.ENGLISH).withZone(ZONE),
            DAY=DateTimeFormatter.ofPattern("d MMMM",Locale.ENGLISH).withZone(ZONE);
    private static String ago(long stamp) {
        long s=Math.max(0,System.currentTimeMillis()/1000-stamp);
        return s<60?"just now":s<3600?s/60+" min ago":s<86400?s/3600+" h ago":s<172800?"yesterday":s/86400+" days ago";
    }
    private static String about(Contact c) {
        return switch(c.kind()) {
            case "requests" -> "Wants to be friends";
            case "sent" -> "Request sent";
            case "blocked" -> "Blocked";
            default -> !c.online()?c.seen()>0?"Seen "+ago(c.seen()):"Offline":!c.server().isEmpty()?"On "+c.server():c.world()?"In a world":
                    c.note().isBlank()?c.status():c.note();
        };
    }
    private static String latest(Contact c) {
        if (c.last()==null) return c.unread()>0?"New message":"Say hello";
        String server=Friends.invitation(c.last().text());
        return (c.last().mine()?"You: ":"")+(server==null?c.last().text():"Join me on a server");
    }

    // ---- Your own card ----
    private static final MenuIcon[] STATUS_ICONS={MenuIcon.PING,MenuIcon.CLOCK,MenuIcon.BLOCKED,MenuIcon.EYE};
    final HomeStage.Figure figure=new HomeStage.Figure();
    private int mood;

    private void me() {
        var c=card(Part.ME,ME_AT,"");
        int x=ME_AT.x(),y=ME_AT.y();
        label(c,friends.name(),x+30,y+46,31,SEMIBOLD,TEXT,352);
        mood=statusRgb(friends.status());
        label(c,friends.note().isBlank()?friends.status():friends.note(),x+56,y+84,22,REGULAR,SECOND,320);
        disc(c,"profile",Look.DISC,MenuIcon.SLIDERS,x+SIDE-46,y+48,25,friends.page()==Friends.Page.PROFILE);
        for (int i=0;i<4;i++) {
            String status=Friends.STATUSES.get(i);
            disc(c,"status:"+status,Look.DISC,STATUS_ICONS[i],x+240+(i-1.5)*92,y+377,31,friends.status().equals(status));
        }
    }

    // ---- The list ----
    private static final class Row {
        final String name;
        Contact contact;
        String title,detail;
        double y=-1,to;
        float shown;
        boolean chosen,pinned;
        Tile face,name_,detail_,badge;
        int unread;
        Button open;
        Row(String name) { this.name=name; }
    }
    private ArrayList<Row> rows=new ArrayList<>();
    private float segment;

    private void list() {
        var c=card(Part.LIST,LIST_AT,"");
        int x=LIST_AT.x(),y=LIST_AT.y();
        heading(c,MenuIcon.PLAYERS,"Friends",TEXT);
        disc(c,"add",Look.DISC,MenuIcon.ADD_FRIEND,x+SIDE-46,y+46,25,friends.page()==Friends.Page.ADD);
        field(c,friends.search,MenuIcon.SEARCH,"Find in the list",x+20,y+84,440,60);
        int requests=friends.count("requests");
        String[] names={"Friends",requests>0?"Requests "+Math.min(99,requests):"Requests","Blocked"};
        for (int i=0;i<3;i++) {
            var b=button(c,"tab:"+Friends.Tab.values()[i],Look.NONE,x+24+i*144,y+160,144,48);
            b.lit=friends.tab().ordinal()==i;
            fill(c,b,null,names[i],22);
        }

        var before=new HashMap<String,Row>();
        for (var r:rows) before.put(r.name,r);
        rows=new ArrayList<>();
        var page=friends.page();
        var other=page==Friends.Page.CHAT || page==Friends.Page.PERSON?friends.other():null;
        for (var contact:friends.rows()) {
            var r=before.get(contact.name());
            if (r==null) r=new Row(contact.name());
            String detail=contact.friend() && contact.unread()>0?latest(contact):about(contact);
            if (r.contact==null || !detail.equals(r.detail)) r.detail_=null;
            if (r.unread!=contact.unread()) r.badge=null;
            if (r.pinned!=(contact.friend() && friends.pinned(contact.name()))) r.name_=null;
            r.contact=contact;
            r.detail=detail;
            r.unread=contact.unread();
            r.pinned=contact.friend() && friends.pinned(contact.name());
            r.chosen=other!=null && other.name().equals(contact.name());
            r.to=rows.size()*ROW+2;
            if (r.y<0) r.y=r.to;
            r.open=button(c,"open:"+r.name,Look.NONE,LIST_AT.x()+20,r.to,438,ROW_H);
            r.open.area=true;
            if (r.pinned) spot(c,r.open,MenuIcon.STAR,LIST_AT.x()+386,r.to+22,20,MUTED);
            if (contact.kind().equals("requests")) {
                round(c,"accept:"+r.name,MenuIcon.CHECK,LIST_AT.x()+372,r.to+36,true);
                round(c,"decline:"+r.name,MenuIcon.CROSS,LIST_AT.x()+426,r.to+36,false);
            } else if (contact.kind().equals("sent")) round(c,"decline:"+r.name,MenuIcon.CROSS,LIST_AT.x()+426,r.to+36,false);
            else if (contact.online() && contact.unread()==0) round(c,"lobby:"+r.name,MenuIcon.SIGN_IN,LIST_AT.x()+426,r.to+36,false);
            else if (contact.kind().equals("blocked")) round(c,"unblock:"+r.name,MenuIcon.UNLINK,LIST_AT.x()+426,r.to+36,false);
            rows.add(r);
        }
        list.length=rows.size()*ROW+4;
        if (rows.isEmpty() && friends.known()) {
            boolean search=!friends.search.empty();
            var tab=friends.tab();
            mark(c,search?MenuIcon.SEARCH:tab==Friends.Tab.FRIENDS?MenuIcon.PLAYERS:tab==Friends.Tab.REQUESTS?MenuIcon.BELL:MenuIcon.BLOCKED,
                    x+240,y+400,64,MUTED,new Place(x+140,y+330,200,150));
            middle(c,search?"Nobody found":tab==Friends.Tab.FRIENDS?"No friends yet":tab==Friends.Tab.REQUESTS?"No requests":"Nobody is blocked",
                    x+240,y+476,25,MEDIUM,SECOND,0);
        }
    }
    private void round(Card c,String command,MenuIcon icon,double cx,double cy,boolean lit) {
        var b=button(c,command,Look.DISC,cx-23,cy-23,46,46);
        b.area=true;
        b.lit=lit;
        b.off=friends.busy(command.substring(command.indexOf(':')+1));
        spot(c,b,icon,cx,cy,25,lit?ACCENT:SECOND);
    }

    // ---- The last conversations ----
    private static final class Friendly {
        Button open,join;
        Tile face,name,state,said,time,badge;
        boolean waits,pinned;
        int color;
        float here,news;
        boolean online;
    }
    private final HashMap<String,Friendly> met=new HashMap<>();
    private ArrayList<Friendly> recent=new ArrayList<>();

    private void recent() {
        var c=card(Part.RECENT,RECENT_AT,"");
        heading(c,MenuIcon.CHAT,"Recent chats",TEXT);
        var found=friends.recent(3);
        recent=new ArrayList<>();
        int x=RECENT_AT.x()+24,y=RECENT_AT.y()+82;
        for (var contact:found) {
            var f=met.computeIfAbsent(contact.name(),k->new Friendly());
            f.open=button(c,"open:"+contact.name(),Look.NONE,x,y,FRIEND_W,FRIEND_H);
            f.face=atlas.picture(FACE,contact.name(),92);
            f.name=atlas.text(contact.name(),SEMIBOLD,27,254);
            f.state=atlas.text(about(contact),REGULAR,20,244);
            f.said=atlas.text(latest(contact),contact.unread()>0?MEDIUM:REGULAR,21,250);
            f.online=contact.online();
            f.color=statusRgb(contact.status());
            f.waits=contact.unread()>0;
            f.badge=f.waits?atlas.text(contact.unread()>99?"99+":""+contact.unread(),SEMIBOLD,20,0):null;
            f.pinned=friends.pinned(contact.name());
            if (f.pinned) spot(c,f.open,MenuIcon.STAR,x+32,y+34,24,MUTED);
            f.join=null;
            f.time=null;
            if (contact.online()) {
                boolean plays=contact.world() || !contact.server().isEmpty();
                f.join=button(c,"lobby:"+contact.name(),plays?Look.LIT:Look.SOFT,x+20,y+268,FRIEND_W-40,46);
                fill(c,f.join,plays?MenuIcon.SIGN_IN:MenuIcon.PLAYERS,plays?"Join":"Lobby",21);
            } else if (contact.last()!=null) f.time=atlas.text(ago(contact.last().stamp()),REGULAR,18,240);
            recent.add(f);
            x+=FRIEND_W+20;
        }
        if (!friends.known()) return;
        // The free places say what one can do next.
        String[] commands={"add","mine","tab:REQUESTS"},titles={"Add a friend","Share your name","See requests"},
                texts={"All you need is a nickname","Copy it for your friends","Who wants to join you"};
        MenuIcon[] icons={MenuIcon.ADD_FRIEND,MenuIcon.COPY,MenuIcon.BELL};
        for (int i=0;i<3-found.size();i++) {
            var b=button(c,commands[i],Look.GHOST,x,y,FRIEND_W,FRIEND_H);
            spot(c,b,icons[i],x+149,y+118,58,i==0 && found.isEmpty()?ACCENT:SECOND);
            b.word=atlas.text(titles[i],SEMIBOLD,26,260);
            b.second=atlas.text(texts[i],REGULAR,20,270);
            x+=FRIEND_W+20;
        }
    }

    // ---- The cards beside the game ----
    private static final String[] HINTS={"A card shows every new message","A card shows who wants to be your friend",
            "A card shows who has just come online","Friends see your world or server and can join"};
    private static final String HINT="What you see while you play";
    private final Tile[] hints=new Tile[5];
    private void alerts() {
        var c=card(Part.ALERTS,ALERTS_AT,"");
        heading(c,MenuIcon.BELL,"Notifications",TEXT);
        for (int i=0;i<5;i++) hints[i]=atlas.text(i==4?HINT:HINTS[i],REGULAR,21,0);
        for (int i=0;i<4;i++) {
            var b=button(c,"alert:"+i,Look.SWITCH,ALERTS_AT.x()+24+(int)Math.round(i*237.67),ALERTS_AT.y()+94,TILE_W,TILE_H);
            boolean on=friends.alerts[i];
            if (b.toggle==null) b.toggle=new Toggle(on);
            else if (b.toggle.isOn()!=on) b.toggle.flip();
            spot(c,b,Friends.ALERT_ICONS[i],b.x+42,b.y+44,42,on?ACCENT:SECOND);
            b.word=atlas.text(Friends.ALERTS[i],MEDIUM,24,190);
            b.wordX=22;
            b.wordY=118;
        }
    }

    // ---- A conversation ----
    private static final int LINE=33,WIDEST=640;
    private static final class Bubble {
        final String text,server;
        final boolean mine;
        final long stamp;
        final String time;
        final LocalDate date;
        final List<String> lines;
        final int w,h;
        Tile[] tiles;
        long born;
        // Its upper edge, up from the end of the conversation.
        double y;
        String foot,day;
        Tile foot_,day_;
        Button join,retry;
        boolean waits,failed,read;
        Bubble(String text,boolean mine,long stamp) {
            this.text=text;
            this.mine=mine;
            this.stamp=stamp;
            var moment=Instant.ofEpochSecond(stamp);
            time=CLOCK.format(moment);
            date=moment.atZone(ZONE).toLocalDate();
            server=Friends.invitation(text);
            lines=server==null?lines(text,REGULAR,25,WIDEST):List.of();
            float wide=0;
            for (String line:lines) wide=Math.max(wide,FriendsAtlas.width(line,REGULAR,25));
            w=server!=null?400:(int)Math.ceil(wide)+44;
            h=server!=null?164:lines.size()*LINE+23;
        }
    }
    private final HashMap<Object,Bubble> known=new HashMap<>();
    private ArrayList<Bubble> bubbles=new ArrayList<>();
    private String partner="";
    private long newestId;

    private void banner(Contact other) {
        var c=card(Part.BANNER,TALK_AT,other.name());
        int x=TALK_AT.x(),y=TALK_AT.y();
        disc(c,"back",Look.BOWL,MenuIcon.BACK,x+58,y+75,29,false);
        label(c,other.name(),x+218,y+54,37,SEMIBOLD,WHITE,430);
        String remove="remove:"+other.name(),block="block:"+other.name();
        boolean one=friends.confirming(remove),two=friends.confirming(block);
        String state=other.online() && !other.note().isBlank() && other.server().isEmpty()?other.status()+"  ·  "+other.note():about(other);
        label(c,one?"Press again to remove this friend":two?"Press again to block this player":state,one||two?x+218:x+242,y+101,23,REGULAR,
                one||two?FIXED|0xff8f92:SNOW,one||two?440:416);
        if (other.online()) disc(c,"lobby:"+other.name(),Look.BOWL,MenuIcon.PLAYERS,x+MAIN-286,y+75,29,false);
        disc(c,"pin:"+other.name(),Look.BOWL,MenuIcon.STAR,x+MAIN-210,y+75,29,friends.pinned(other.name()));
        warn(c,remove,MenuIcon.UNLINK,x+MAIN-134,y+75,one);
        warn(c,block,MenuIcon.BLOCKED,x+MAIN-58,y+75,two);
        bannerFace=atlas.picture(FACE,other.name(),86);
        bannerColor=one||two?-1:statusRgb(other.status());
        bannerHere=other.online();
    }
    private Tile bannerFace;
    private int bannerColor;
    private boolean bannerHere;
    private void warn(Card c,String command,MenuIcon icon,double cx,double cy,boolean asked) {
        var b=button(c,command,Look.BOWL,cx-29,cy-29,58,58);
        b.warn=asked;
        discIcon(c,b,icon,29);
    }

    private void chat(Contact other) {
        var c=card(Part.CHAT,CHAT_AT,other.name());
        int x=CHAT_AT.x(),y=CHAT_AT.y(),h=CHAT_AT.h();
        boolean fresh=!partner.equals(other.name());
        if (fresh) {
            partner=other.name();
            known.clear();
            talk.at=talk.target=0;
            newestId=0;
        }
        var next=new ArrayList<Bubble>();
        var said=friends.talk();
        Bubble anchor=fresh || bubbles.isEmpty()?null:bubbles.getLast();
        double stood=anchor==null?0:anchor.y;
        long latest=newestId;
        if (said!=null) for (var m:said.messages) {
            var b=known.get(m.id());
            if (b==null) {
                known.put(m.id(),b=new Bubble(m.text(),m.mine(),m.stamp()));
                // The own ones have been here already, as drafts.
                if (!fresh && latest>0 && m.id()>latest && !m.mine()) b.born=now;
            }
            b.read=m.read();
            newestId=Math.max(newestId,m.id());
            next.add(b);
        }
        for (var d:friends.drafts()) {
            var b=known.get(d.nonce);
            if (b==null) {
                known.put(d.nonce,b=new Bubble(d.text,true,d.stamp));
                b.born=now;
            }
            b.waits=true;
            b.failed=d.failed;
            next.add(b);
        }
        // From the newest one upwards.
        var today=LocalDate.now(ZONE);
        double at=0;
        for (int i=next.size()-1;i>=0;i--) {
            var b=next.get(i);
            var after=i+1<next.size()?next.get(i+1):null;
            var prior=i>0?next.get(i-1):null;
            boolean last=after==null || after.mine!=b.mine || after.stamp-b.stamp>300 || b.failed || after.waits!=b.waits;
            if (last) at+=after==null?30:40;
            else at+=7;
            foot(b,!last?null:b.failed?"Not sent. Press to try again":b.waits?"Sending":!b.mine?b.time:b.read?b.time+"  ·  Read":b.time+"  ·  Sent");
            at+=b.h;
            b.y=-at;
            var day=b.date;
            if (prior==null || !prior.date.equals(day)) {
                String name=day.equals(today)?"Today":day.equals(today.minusDays(1))?"Yesterday":DAY.format(Instant.ofEpochSecond(b.stamp));
                if (!name.equals(b.day)) b.day_=null;
                b.day=name;
                at+=58;
            } else b.day=null;
            b.join=b.retry=null;
            double left=b.mine?x+MAIN-34-b.w:x+34;
            if (b.server!=null) {
                b.join=button(c,"join:"+b.server,Look.LIT,left+20,b.y+102,b.w-40,46);
                b.join.area=true;
                boolean asked=friends.confirming(b.join.command);
                fill(c,b.join,asked?null:MenuIcon.SIGN_IN,asked?"Press again to join":"Join",21);
                c.rows.spots.add(new Spot(MenuIcon.GLOBE,left+42,b.y+50,36,ACCENT,left,b.y,b.w,b.h));
            }
            if (b.failed) {
                b.retry=button(c,"retry:"+draftOf(b),Look.NONE,left,b.y,b.w,b.h+28);
                b.retry.area=true;
            }
        }
        bubbles=next;
        talk.length=at+16;
        // Whoever reads old messages stays where they are.
        if (anchor!=null && talk.at>30 && next.contains(anchor)) {
            talk.at+=stood-anchor.y;
            talk.target+=stood-anchor.y;
        }
        if (next.isEmpty() && said!=null) {
            mark(c,MenuIcon.CHAT,x+491,y+372,82,ACCENT,new Place(x+391,y+280,200,180));
            middle(c,"Say hello to "+other.name(),x+491,y+466,30,SEMIBOLD,TEXT,800);
            middle(c,"Pick a greeting below or write your own",x+491,y+510,23,REGULAR,SECOND,0);
        }

        double chip=x+24;
        for (int i=0;i<Friends.QUICK.length;i++) chip=chip(c,"quick:"+i,null,Friends.QUICK[i],chip,y+h-166);
        if (Friends.here(Minecraft.getInstance())!=null) chip(c,"invite",MenuIcon.GLOBE,"Invite to my server",chip,y+h-166);
        field(c,friends.message,null,"Write a message",x+24,y+h-98,MAIN-48-94,74);
        var send=button(c,"submit",Look.LIT,x+MAIN-24-78,y+h-98,78,74);
        fill(c,send,MenuIcon.SEND,null,30);
        var down=button(c,"newest",Look.DISC,x+MAIN-24-56,y+h-242,56,56);
        spot(c,down,MenuIcon.DOWN,down.x+28,down.y+28,28,SECOND);
    }
    private String draftOf(Bubble b) {
        for (var d:friends.drafts()) if (known.get(d.nonce)==b) return d.nonce;
        return "";
    }
    private static void foot(Bubble b,String text) {
        if (!Objects.equals(text,b.foot)) b.foot_=null;
        b.foot=text;
    }
    private double chip(Card c,String command,MenuIcon icon,String text,double x,double y) {
        double w=FriendsAtlas.width(text,SEMIBOLD,21)+(icon==null?0:38)+40;
        fill(c,button(c,command,Look.SOFT,x,y,w,50),icon,text,21);
        return x+w+12;
    }

    // ---- Forms ----
    private Tile preview,previewNext;
    private double previewX,previewY;
    private void preview(String name) {
        previewX=FORM_AT.x()+MAIN-44-88;
        previewY=FORM_AT.y()+210;
        previewNext=atlas.picture(FACE,name.isEmpty()?"?":name,176);
        if (preview==null) preview=previewNext;
    }
    private void line(Card c,double y) { rules.add(new double[]{c.at.x()+44,y,MAIN-88}); }
    private ArrayList<double[]> rules=new ArrayList<>();
    private boolean spinning;
    private Tile code;

    private void form(Friends.Page page,Contact other) {
        var c=card(Part.FORM,FORM_AT,page+(other==null || page!=Friends.Page.PERSON?"":other.name()));
        int x=FORM_AT.x()+44,y=FORM_AT.y();
        rules=new ArrayList<>();
        spinning=false;
        code=null;
        noticeX=x;
        noticeY=y+568;
        heading(c,page==Friends.Page.ADD?MenuIcon.ADD_FRIEND:page==Friends.Page.PROFILE?MenuIcon.SLIDERS:MenuIcon.PERSON,
                page==Friends.Page.ADD?"Add friend":page==Friends.Page.PROFILE?"Edit profile":"Player",TEXT);
        fill(c,button(c,"back",Look.SOFT,FORM_AT.x()+MAIN-24-136,y+20,136,54),MenuIcon.BACK,"Back",22);
        switch(page) {
            case ADD -> {
                preview(friends.nickname.text);
                label(c,"Find a friend",x,y+168,45,SEMIBOLD,TEXT,0);
                label(c,"Enter the exact Nova nickname.",x,y+230,27,REGULAR,SECOND,0);
                field(c,friends.nickname,MenuIcon.NAMETAG,"Nickname",x,y+340,894,84);
                action(c,"submit",MenuIcon.SEND,friends.waiting()?"Sending":"Send request",x,y+452,350,false);
                line(c,y+606);
                label(c,"Your nickname",x,y+642,21,MEDIUM,MUTED,0);
                label(c,friends.name(),x,y+680,31,SEMIBOLD,TEXT,560);
                fill(c,button(c,"mine",Look.SOFT,FORM_AT.x()+MAIN-44-170,y+632,170,68),MenuIcon.COPY,"Copy",24);
            }
            case PROFILE -> {
                preview(friends.name());
                label(c,friends.name(),x,y+168,45,SEMIBOLD,TEXT,640);
                label(c,"Friends see the note below your name.",x,y+230,27,REGULAR,SECOND,0);
                field(c,friends.about,MenuIcon.CHAT,"What are you up to?",x,y+340,894,84);
                action(c,"submit",MenuIcon.CHECK,"Save",x,y+452,290,false);
                boolean asked=friends.confirming("logout");
                var b=button(c,"logout",Look.SOFT,FORM_AT.x()+MAIN-44-290,y+452,290,84);
                b.warn=asked;
                fill(c,b,MenuIcon.UNLINK,asked?"Press again":"Sign out",26);
                tip(c,MenuIcon.LOCK,"You stay signed in on this computer until you sign out.",x,y);
            }
            default -> {
                String name=other.name(),kind=other.kind();
                preview(name);
                label(c,name,x,y+168,45,SEMIBOLD,TEXT,640);
                label(c,kind.equals("requests")?"Wants to be your friend.":kind.equals("sent")?"Your request is waiting for an answer."
                        :"Blocked. This player cannot write to you.",x,y+230,27,REGULAR,SECOND,640);
                boolean busy=friends.busy(name);
                if (kind.equals("requests")) {
                    action(c,"accept:"+name,MenuIcon.CHECK,"Accept",x,y+400,284,busy);
                    var no=button(c,"decline:"+name,Look.SOFT,x+305,y+400,284,84);
                    no.off=busy;
                    fill(c,no,MenuIcon.CROSS,"Decline",26);
                    boolean asked=friends.confirming("block:"+name);
                    var block=button(c,"block:"+name,Look.SOFT,x+610,y+400,284,84);
                    block.off=busy;
                    block.warn=asked;
                    fill(c,block,MenuIcon.BLOCKED,asked?"Press again":"Block",26);
                } else if (kind.equals("sent")) {
                    var no=button(c,"decline:"+name,Look.SOFT,x,y+400,370,84);
                    no.off=busy;
                    fill(c,no,MenuIcon.CROSS,"Take it back",26);
                } else action(c,"unblock:"+name,MenuIcon.UNLINK,"Unblock",x,y+400,370,busy);
                boolean asks=kind.equals("requests"),sent=kind.equals("sent");
                tip(c,asks?MenuIcon.CHAT:sent?MenuIcon.BELL:MenuIcon.ADD_FRIEND,asks?"As friends you can chat and join each other on a server."
                        :sent?"A card beside the game tells you about the answer.":"You can become friends again after that.",x,y);
            }
        }
    }
    /** A line below everything else that says what comes next. */
    private void tip(Card c,MenuIcon icon,String text,int x,int y) {
        line(c,y+606);
        mark(c,icon,x+17,y+662,32,SECOND,new Place(x,y+630,894,64));
        label(c,text,x+54,y+662,24,MEDIUM,SECOND,0);
    }
    private void action(Card c,String command,MenuIcon icon,String word,double x,double y,double w,boolean off) {
        var b=button(c,command,Look.LIT,x,y,w,84);
        b.off=off;
        fill(c,b,icon,word,26);
    }

    private void sign(Friends.Page page) {
        var c=card(Part.FORM,FORM_AT,page.name());
        int x=FORM_AT.x()+44,y=FORM_AT.y();
        rules=new ArrayList<>();
        code=null;
        spinning=page==Friends.Page.GOOGLE || page==Friends.Page.MICROSOFT;
        noticeX=x;
        noticeY=y+572;
        heading(c,page==Friends.Page.NICKNAME?MenuIcon.PERSON:MenuIcon.LOCK,page==Friends.Page.NICKNAME?"Your profile":"Sign in",TEXT);
        switch(page) {
            case GOOGLE -> {
                label(c,"Continue in your browser",x,y+190,45,SEMIBOLD,TEXT,0);
                label(c,"Come back here once you have signed in.",x,y+252,27,REGULAR,SECOND,0);
                action(c,"browser",MenuIcon.SIGN_IN,"Open browser",x,y+360,440,false);
                fill(c,button(c,"cancel",Look.SOFT,x+462,y+360,250,84),MenuIcon.CROSS,"Cancel",26);
                tip(c,MenuIcon.LOCK,"Nova never sees your password.",x,y);
            }
            case MICROSOFT -> {
                label(c,"Enter your code",x,y+160,45,SEMIBOLD,TEXT,0);
                label(c,"Use it at microsoft.com/link in your browser.",x,y+222,27,REGULAR,SECOND,0);
                code=friends.code().isEmpty()?null:atlas.text(friends.code(),SEMIBOLD,46,0);
                if (code!=null) {
                    var copy=button(c,"copy",Look.SOFT,FORM_AT.x()+MAIN-44-190,y+308,170,76);
                    copy.lit=true;
                    fill(c,copy,MenuIcon.COPY,"Copy",25);
                }
                action(c,"browser",MenuIcon.SIGN_IN,"Open browser",x,y+444,440,false);
                fill(c,button(c,"cancel",Look.SOFT,x+462,y+444,250,84),MenuIcon.CROSS,"Cancel",26);
                tip(c,MenuIcon.LOCK,"Nova never sees your password.",x,y);
            }
            default -> {
                preview(friends.nickname.text);
                label(c,"Choose a nickname",x,y+168,45,SEMIBOLD,TEXT,0);
                label(c,"3–20 letters, numbers or underscores.",x,y+230,27,REGULAR,SECOND,0);
                field(c,friends.nickname,MenuIcon.NAMETAG,"Nickname",x,y+340,894,84);
                action(c,"submit",MenuIcon.CHECK,friends.waiting()?"Creating":"Create profile",x,y+452,370,false);
                fill(c,button(c,"logout",Look.SOFT,FORM_AT.x()+MAIN-44-250,y+452,250,84),MenuIcon.UNLINK,"Sign out",26);
                tip(c,MenuIcon.ADD_FRIEND,"You can add your friends right after this.",x,y);
            }
        }
    }

    // ---- The lobby ----
    /** The feet of the players, the names below them and the picture of a world, in units from the corner of the page. */
    private static final int FEET=LobbyStage.FEET,NAMES=FEET+61,ICON=152;
    private static final double MID=Studio.W*.5;
    private static final long LEAVE=190_000_000L;
    private static final Friends.Panel[] PANELS={Friends.Panel.LIST,Friends.Panel.CHATS,Friends.Panel.ALERTS,Friends.Panel.ME,Friends.Panel.CIRCLE};
    private static final String[] PANEL_NAMES={"Friends","Chats","Notifications","Profile","Circle"};
    private static final MenuIcon[] PANEL_ICONS={MenuIcon.PLAYERS,MenuIcon.CHAT,MenuIcon.BELL,MenuIcon.PERSON,MenuIcon.RINGS};
    private final LobbyStage.Actor me=new LobbyStage.Actor(-1);
    private LobbyStage.Actor mate=new LobbyStage.Actor(1);
    private String guest="";
    private long paired;
    private Tile myName,myState,mateName,mateState,worldIcon;
    private int mateColor;
    private double waitX,link,present,second,opened,pan,panSpeed;
    private boolean mateHere,waits,greeted,mateGreeted,boxed;
    /** What is open beside the players: 0 nothing, 1 a narrow card, 2 a wide one. */
    private int room;

    /** What is always there: the title, the buttons for everything else, and the names of the players. */
    private void stage(Friends.Page page,Contact other) {
        var c=card(Part.LOBBY,LOBBY_AT,other==null?"":other.name());
        int x=LOBBY_AT.x(),y=LOBBY_AT.y();
        boolean pair=other!=null,out=page.outside();
        if (pair) disc(c,"back",Look.BOWL,MenuIcon.BACK,x+66,y+68,29,false);
        int online=friends.online();
        label(c,"Lobby",x+(pair?116:40),y+54,37,SEMIBOLD,WHITE,0);
        label(c,pair?"You and "+other.name():out?"Meet your friends here":!friends.known()?"Connecting":online==0?"Nobody else is online":online==1?"1 friend online":online+" friends online",
                x+(pair?117:41),y+95,23,REGULAR,SNOW,420);
        if (!out && page!=Friends.Page.CHAT) {
            var open=page==Friends.Page.ADD || page==Friends.Page.PERSON?Friends.Panel.LIST:page==Friends.Page.PROFILE?Friends.Panel.ME:friends.panel();
            double right=END;
            for (int i=PANELS.length-1;i>=0;i--) {
                double w=FriendsAtlas.width(PANEL_NAMES[i],SEMIBOLD,23)+82;
                right-=w;
                var b=button(c,"panel:"+PANELS[i],Look.BOWL,right,y+39,w,58);
                b.lit=open==PANELS[i];
                fill(c,b,PANEL_ICONS[i],PANEL_NAMES[i],23);
                int waiting=PANELS[i]==Friends.Panel.LIST?friends.count("requests"):PANELS[i]==Friends.Panel.CHATS?friends.unread():0;
                if (waiting>0) b.second=atlas.text(waiting>99?"99+":""+waiting,SEMIBOLD,18,0);
                right-=12;
            }
        }
        String name=friends.name().isEmpty()?Minecraft.getInstance().getUser().getName():friends.name();
        boolean narrow=pair && page==Friends.Page.LOBBY && friends.panel()!=Friends.Panel.NONE && friends.panel()!=Friends.Panel.LIST && friends.panel()!=Friends.Panel.ME;
        myName=atlas.text(name,SEMIBOLD,31,narrow?250:380);
        myState=atlas.text(pair || out?"You":friends.note().isBlank()?friends.status():friends.note(),REGULAR,22,narrow?230:360);
        if (!pair) {
            if (!guest.isEmpty()) mate.leave();
            guest="";
            return;
        }
        String his=other.name();
        if (!guest.equals(his)) {
            guest=his;
            mate=new LobbyStage.Actor(1);
            mateGreeted=false;
            paired=now;
            link=0;
            present=other.online()?1:0;
        }
        var place=friends.lobby.place();
        mateName=atlas.text(his,SEMIBOLD,31,narrow?250:380);
        mateState=atlas.text(other.online() && place!=null && !place.player().isEmpty() && !place.player().equals(his)?other.status()+"  ·  "+place.player():other.status(),
                REGULAR,22,narrow?230:360);
        mateHere=other.online();
        mateColor=statusRgb(other.status());
    }

    /** Whoever is online can come into the lobby with one click. */
    private void seats() {
        var c=card(Part.DECK,DECK_AT,"");
        boxed=waits=false;
        double y=DECK_AT.y()+146,middle=LOBBY_AT.x()+MID;
        if (!friends.known()) return;
        var around=friends.around();
        if (around.isEmpty()) {
            boolean alone=friends.count("friends")==0;
            middle(c,alone?"Your friends meet you here":"Nobody is online right now",middle,y-32,23,MEDIUM,WHITE,0);
            fill(c,button(c,alone?"add":"panel:LIST",Look.GLASS,middle-150,y,300,84),alone?MenuIcon.ADD_FRIEND:MenuIcon.PLAYERS,alone?"Add a friend":"Show friends",26);
            return;
        }
        middle(c,"Play together",middle,y-32,23,MEDIUM,WHITE,0);
        int shown=around.size()>5?4:around.size(),w=256,more=around.size()>5?176:0;
        double x=middle-(shown*w+(shown-1)*14+(more>0?more+14:0))*.5;
        for (int i=0;i<shown;i++) {
            var friend=around.get(i);
            var b=button(c,"lobby:"+friend.name(),Look.BOWL,x,y,w,84);
            b.seat=true;
            b.color=statusRgb(friend.status());
            b.picture=atlas.picture(FACE,friend.name(),50);
            b.word=atlas.text(friend.name(),SEMIBOLD,23,w-100);
            b.second=atlas.text(about(friend),REGULAR,18,w-100);
            b.wordX=84;
            b.wordY=29;
            x+=w+14;
        }
        if (more==0) return;
        var b=button(c,"panel:LIST",Look.BOWL,x,y,more,84);
        fill(c,b,MenuIcon.PLAYERS,(around.size()-shown)+" more",23);
    }
    private void welcome() {
        var c=card(Part.DECK,DECK_AT,"login");
        boxed=true;
        waits=false;
        worldIcon=null;
        int dx=DECK_AT.x(),dy=DECK_AT.y();
        mark(c,MenuIcon.PLAYERS,dx+40+ICON*.5,dy+40+ICON*.5,70,WHITE,new Place(dx+40,dy+40,ICON,ICON));
        label(c,"Nova Friends",dx+226,dy+58,23,MEDIUM,SNOW,0);
        label(c,"Sign in to play together",dx+225,dy+106,42,SEMIBOLD,WHITE,0);
        label(c,"You stay signed in, also after updates",dx+226,dy+165,24,REGULAR,SNOW,0);
        for (int i=0;i<2;i++) {
            var b=button(c,i==0?"google":"microsoft",Look.BOWL,dx+DECK_AT.w()-40-2*240-16+i*256,dy+46,240,92);
            b.picture=atlas.picture(i==0?GOOGLE:MICROSOFT,"",54);
            b.word=atlas.text(i==0?"Google":"Microsoft",SEMIBOLD,27,0);
            b.wordX=84;
            b.wordY=46;
        }
        middle(c,"Your browser opens for it",dx+DECK_AT.w()-40-248,dy+176,23,MEDIUM,SNOW,0);
    }

    /** Where the friend is, and the way there. */
    private void deck(Contact other) {
        var lobby=friends.lobby;
        var place=lobby.place();
        var state=lobby.state();
        var game=Minecraft.getInstance();
        String kind=place==null?"":place.kind(),name=other.name();
        boolean world=kind.equals("world"),server=kind.equals("server");
        var c=card(Part.DECK,DECK_AT,name);
        boxed=true;
        int dx=DECK_AT.x(),dy=DECK_AT.y();
        boolean missing=lobby.missing();
        String title=!other.online()?"Offline":missing?other.server().isEmpty()?"Playing Minecraft":other.server():place==null?"Looking around"
                :!place.title().isEmpty()?place.title():world?"Own world":server?"A server":kind.equals("private")?"Private game":kind.equals("menu")?"In the menu":"Not in the game";
        String label=other.online() && missing && !other.server().isEmpty()?"Server":!other.online() || place==null || kind.isEmpty()?name:world && !place.title().isEmpty()?"Own world":server && !place.title().isEmpty()?"Server":"Now playing";
        if (kind.equals("menu")) label="Not in a world";
        worldIcon=!other.online() || place==null || place.icon().isEmpty()?null:atlas.picture(FriendsAtlas.WORLD,place.icon(),ICON);
        if (worldIcon==null) mark(c,!other.online()?MenuIcon.PERSON:world?MenuIcon.WORLD:server || missing?MenuIcon.GLOBE:kind.equals("private")?MenuIcon.LOCK:MenuIcon.HOME,dx+40+ICON*.5,dy+40+ICON*.5,66,WHITE,
                new Place(dx+40,dy+40,ICON,ICON));
        label(c,label,dx+226,dy+58,23,MEDIUM,SNOW,600);
        label(c,title,dx+225,dy+106,(int)Math.clamp(46*620/Math.max(1,width(title,SEMIBOLD,46)),34,46),SEMIBOLD,WHITE,640);
        if (other.online() && place!=null && !place.version().isEmpty()) {
            String count=world && place.most()>0?place.count()+" of "+place.most()+" players  ·  ":server && place.count()>0?place.count()==1?"1 player  ·  ":place.count()+" players  ·  ":"";
            label(c,count+"Minecraft "+place.version(),dx+226,dy+165,24,REGULAR,SNOW,640);
        }

        String obstacle=lobby.obstacle(game),first=name.length()>16?"your friend":name;
        waits=state==Lobby.State.WAITING || state==Lobby.State.OPENING;
        double right=dx+DECK_AT.w()-40;
        // The conversation is one step away.
        var talk=button(c,"open:"+name,Look.BOWL,right-380-16-92,dy+46,92,92);
        spot(c,talk,MenuIcon.CHAT,talk.x+46,talk.y+46,38,WHITE);
        if (other.unread()>0) talk.second=atlas.text(other.unread()>99?"99+":""+other.unread(),SEMIBOLD,18,0);
        var b=button(c,"connect",state==Lobby.State.WAITING?Look.BOWL:Look.GLASS,right-380,dy+46,380,92);
        b.off=state==Lobby.State.OPENING || state!=Lobby.State.WAITING && obstacle!=null;
        fill(c,b,state==Lobby.State.WAITING?MenuIcon.CROSS:MenuIcon.SIGN_IN,state==Lobby.State.WAITING?"Cancel":state==Lobby.State.OPENING?"Connecting":"Connect",29);
        String say=switch(state) {
            case WAITING -> "Waiting for "+first;
            case OPENING -> "Approved, on the way";
            case DECLINED -> (first.equals("your friend")?"Your friend":first)+" declined";
            case FAILED -> lobby.problem();
            default -> obstacle!=null?obstacle:missing || server && !place.address().isEmpty()?"You go there at once":(first.equals("your friend")?"Your friend":first)+" has to approve";
        };
        var line=atlas.text(say,MEDIUM,23,waits?330:380);
        double wide=line.wide+(waits?40:0),from=b.x+(b.w-wide)*.5;
        waitX=from+13;
        c.labels.add(new Label(line,from+(waits?40:0),dy+176,state==Lobby.State.DECLINED || state==Lobby.State.FAILED?FIXED|0xff8f92:SNOW));
    }

    /** What the players do in this frame. */
    private void play(double dt,boolean here) {
        var lobby=friends.lobby;
        double age=(now-start)*1e-9;
        boolean pair=!guest.isEmpty(),ready=LobbyStage.shown()>.55;
        opened=follow(opened,ready?1:0,dt,2.4);
        me.skin=Lobby.mine(Minecraft.getInstance());
        if (age>.35 && ready) me.arrive();
        if (!greeted && me.here() && age>1.9) {
            greeted=true;
            me.wave();
        }
        if (pair) {
            double since=(now-paired)*1e-9;
            var skin=lobby.friendSkin();
            mate.skin=skin!=null?skin:net.minecraft.client.resources.DefaultPlayerSkin.get(net.minecraft.core.UUIDUtil.createOfflinePlayerUUID(guest));
            if (ready && since>.40 && (lobby.place()!=null || since>.95)) mate.arrive();
            if (!mateGreeted && mate.here() && since>1.8) {
                mateGreeted=true;
                if (mateHere) mate.wave();
                me.wave();
            }
            present=near(present,mateHere?1:0,dt,4,.004);
        }
        second=near(second,pair?1:0,dt,5,.004);
        var state=lobby.state();
        link=near(link,!pair?0:state==Lobby.State.OPENING?1:state==Lobby.State.WAITING?.62:0,dt,3.5,.004);

        // They always stand in the free place beside what is open.
        double glide=room==2?pair?-503:-521:room==1?-215:0,apart=room==2?138:231,to=.31*glide;
        for (int i=0;i<2;i++) {
            panSpeed+=(46*(to-pan)-13.6*panSpeed)*dt*.5;
            pan+=panSpeed*dt*.5;
        }
        me.go(pair?glide-apart:glide,dt);
        if (mate.here()) {
            if (pair) mate.go(glide+apart,dt);
        } else if (pair) mate.x=glide+apart;
        double x=px-LOBBY_AT.x(),y=py-LOBBY_AT.y();
        boolean aim=here && over==null && y>240 && y<FEET+20 && (room==0 || free(px,py));
        me.advance(dt,x,y,here,aim && Math.abs(x-MID-me.x)<115,waits,second,room>0);
        mate.advance(dt,x,y,here,aim && Math.abs(x-MID-mate.x)<115,waits,1,false);
    }
    private void drawNames() {
        double left=LOBBY_AT.x()+MID+me.x,y=LOBBY_AT.y()+NAMES,step=Math.clamp(1-Math.abs(me.speed)/900,.35,1.);
        centered(myName,left,y,0xf6f3fa,step);
        boolean state=guest.isEmpty() && !friends.name().isEmpty();
        centered(myState,left+(state?13:0),y+37,0xb7b0bd,step);
        if (state) dot(left-myState.wide*.5-7,y+37,statusRgb(friends.status()),!friends.status().equals("Invisible"),step,0);
        if (second<=0 || mateName==null) return;
        double right=LOBBY_AT.x()+MID+mate.x,alpha=second*Math.clamp(1-Math.abs(mate.speed)/900,.35,1.);
        centered(mateName,right,y,0xf6f3fa,alpha);
        centered(mateState,right+13,y+37,0xb7b0bd,alpha);
        dot(right-mateState.wide*.5-7,y+37,mateColor,mateHere,alpha,3);
    }
    private void drawDeck() {
        if (!boxed) return;
        double x=DECK_AT.x(),y=DECK_AT.y();
        box(0x1c1a22,.88,x,y,DECK_AT.w(),DECK_AT.h(),30);
        frame(0x3a3742,.8,x,y,DECK_AT.w(),DECK_AT.h(),30);
        box(0x2b2832,1,x+40,y+40,ICON,ICON,23);
        if (worldIcon!=null) picture(worldIcon,x+40+ICON*.5,y+40+ICON*.5,ICON,0,1);
        if (waits) put(SPINNER,0,11,0,0,accent,1,waitX-16,y+160,32,32,-16,-16,16,16);
    }

    // ---- One frame ----
    private static double follow(double from,double to,double dt,double rate) { return to+(from-to)*Math.exp(-dt*rate); }
    /** The same, but it arrives. */
    private static double near(double from,double to,double dt,double rate,double close) {
        double next=follow(from,to,dt,rate);
        return Math.abs(next-to)<close?to:next;
    }
    private static float light(float from,boolean on,double dt,double rate) { return (float)near(from,on?1:0,dt,rate,.004); }
    private static double fade(double t) {
        t=Math.clamp(t,0.,1.);
        return t*t*(3-2*t);
    }
    private static double glide(double t) {
        double r=1-Math.clamp(t,0.,1.);
        return 1-r*r*r*(4-3*r);
    }

    private double cursorX=1300,cursorY=700,lookX,lookY,px,py;
    private Button over,pressed;
    private boolean beside;
    private Head overHead,pressedHead;
    private Area dragging;
    private Field selecting;

    /** Once per frame. The cursor is far away while something else is open. */
    void advance(long time,double x,double y) {
        now=time;
        double dt=last==0?0:Math.clamp((now-last)*1e-9,0.,.05);
        last=now;
        friends.visible();
        if (!friends.ready()) return;
        if (built!=friends.revision) build();
        if (start==0) {
            atlas.frame(now);
            // The words come together with the cards. They take a few milliseconds.
            if (!atlas.settled() && now-created<300_000_000L) return;
            start=now;
            for (var c:cards) if (c!=null) c.since=now+delay(c.part)*1_000_000L;
        }
        px=x;
        py=y;
        boolean here=px>0;
        if (here) {
            cursorX=follow(cursorX,px,dt,14);
            cursorY=follow(cursorY,py,dt,14);
        }
        lookX=follow(lookX,here?Math.clamp((px-1200)/900,-1.,1.):0,dt,3.2);
        lookY=follow(lookY,here?Math.clamp((py-600)/700,-1.,1.):0,dt,3.2);
        overHead=here?headAt(px,py):null;
        over=here && overHead==null && dragging==null?at(px,py):null;
        for (var c:cards) {
            if (c==null) continue;
            boolean mine=c.gone==0 && here && px>=c.at.x() && px<c.at.x()+c.at.w() && py>=c.at.y() && py<c.at.y()+c.at.h();
            c.hover=light(c.hover,mine,dt,9);
            c.height=near(c.height,c.at.h(),dt,14,.3);
            for (var b:c.buttons) {
                boolean hot=b==over && !b.off;
                b.hover=light(b.hover,hot,dt,14);
                b.press=light(b.press,b==pressed && hot,dt,26);
                b.on=light(b.on,b.lit,dt,11);
                b.pulse=(float)Math.max(0,b.pulse-dt*1.9);
                if (b.toggle!=null && dt>0) b.toggle.advance(dt,hot);
            }
            for (var f:c.fields) f.focus=light(f.focus,friends.focused()==f.model,dt,16);
        }
        heads(dt);
        for (var r:rows) {
            r.y=near(r.y,r.to,dt,13,.3);
            r.shown=light(r.shown,true,dt,12);
        }
        segment=(float)near(segment,friends.tab().ordinal(),dt,16,.002);
        for (var f:recent) {
            f.here=light(f.here,f.online,dt,4);
            f.news=light(f.news,f.waits,dt,6);
        }
        for (var area:new Area[]{list,talk}) {
            area.advance(dt);
            boolean bar=area.held || here && dragging==null && overBar(area,px,py);
            area.heat=light(area.heat,bar,dt,14);
        }
        if (shows(Part.CHAT) && talk.limit()-talk.at<260) friends.older();
        noticeShown=light(noticeShown,noticeOn,dt,14);
        if (previewNext!=null && previewNext.ready()) preview=previewNext;
        if (shows(Part.CIRCLE) && friends.known() && now>cards[Part.CIRCLE.ordinal()].since+80_000_000L) {
            int[] values={friends.count("friends"),friends.online(),friends.unread()};
            for (int i=0;i<3;i++) counts[i].show(values[i],now,counts[i].empty()?.8:.26);
        }
        if (shows(Part.ME)) {
            // The head of the figure looks up when the cursor is below it, so the height is turned around here.
            double eyes=ME_AT.y()+215;
            figure.advance(dt,px,here?2*eyes-py:py,ME_AT.has(px,py) && py<ME_AT.y()+322);
        }
        if (cards[Part.LOBBY.ordinal()]!=null) play(dt,here);
        atlas.frame(now);
    }
    /** Whether there is something to draw. */
    boolean ready() { return start!=0; }
    /** The atlas, and the player as long as the own card is there. */
    TextureSetup pictures(Appearance style,double unit) {
        var own=atlas.setup();
        if (cards[Part.ME.ordinal()]!=null) own=HomeStage.submit(figure,own,style,unit);
        boolean both=own.texure1()!=null;
        LobbyStage.submit(me,mate,style,unit,lookX,lookY,link,present,second,opened,pan);
        return LobbyStage.setup(new TextureSetup(own.texure0(),both?own.texure1():own.texure0(),null,own.sampler0(),both?own.sampler1():own.sampler0(),null));
    }
    private boolean shows(Part part) {
        var c=cards[part.ordinal()];
        return c!=null && c.gone==0;
    }

    private void heads(double dt) {
        if (!shows(Part.CIRCLE)) return;
        calm=follow(calm,overHead==null?0:1,dt,8);
        // It goes slower while somebody aims at a head.
        spin=(spin+dt*(1-.9*calm))%(2*Math.PI*1000);
        for (var h:heads) {
            h.angle+=Math.IEEEremainder(h.seat-h.angle,2*Math.PI)*(1-Math.exp(-dt*2.5));
            h.r=follow(h.r,ORBIT+ORBIT_STEP*h.orbit,dt,2.5);
            h.hover=light(h.hover,h==overHead,dt,14);
            h.shown=light(h.shown,true,dt,5);
            h.dim=light(h.dim,!h.here,dt,4);
            double a=h.angle+spin*SPIN[h.orbit],qx=Math.cos(a)*h.r,qy=Math.sin(a)*h.r*SQUASH;
            h.depth=Math.sin(a);
            h.x=HERO_AT.x()+SUN_X+look(18)+qx*LEAN_X-qy*LEAN_Y;
            h.y=HERO_AT.y()+SUN_Y+lookY*-11+qx*LEAN_Y+qy*LEAN_X;
        }
        // The near ones stand in front. Two neighbours are enough to compare, the order hardly changes.
        for (int i=1;i<order.size();i++) for (int j=i;j>0 && order.get(j-1).depth>order.get(j).depth;j--) Collections.swap(order,j-1,j);
    }
    private double look(double by) { return -by*lookX; }

    // ---- What the cursor is on ----
    private Head headAt(double x,double y) {
        if (start==0 || !shows(Part.CIRCLE)) return null;
        for (int i=order.size()-1;i>=0;i--) {
            var h=order.get(i);
            if (Math.hypot(x-h.x,y-h.y)<=27) return h;
        }
        return null;
    }
    private Button at(double x,double y) {
        if (start==0) return null;
        for (var c:cards) {
            if (c==null || c.gone!=0) continue;
            var area=c.part==Part.LIST?list:talk;
            for (int i=c.buttons.size()-1;i>=0;i--) {
                var b=c.buttons.get(i);
                double top=b.y;
                if (b.area) {
                    if (!area.view.has(x,y)) continue;
                    top+=area.origin();
                }
                if (x<b.x || x>=b.x+b.w || y<top || y>=top+b.h) continue;
                if (b.command.equals("newest") && newest<.5) continue;
                return b;
            }
        }
        return null;
    }
    private Field fieldAt(double x,double y) {
        for (var c:cards) if (c!=null && c.gone==0) for (var f:c.fields) if (x>=f.x && x<f.x+f.w && y>=f.y && y<f.y+f.h) return f;
        return null;
    }
    private boolean overBar(Area area,double x,double y) {
        if (area.limit()<=0 || !shows(area==list?Part.LIST:Part.CHAT)) return false;
        double right=area.view.x()+area.view.w();
        return x>=right-16 && x<right+6 && y>=area.view.y() && y<area.view.y()+area.view.h();
    }

    /** The place of the line in which somebody writes, for the keyboard of the system. */
    Place typing() {
        var model=friends.focused();
        var f=model==null?null:fields.get(model);
        return f==null?null:new Place((int)f.x,(int)f.y,(int)f.w,(int)f.h);
    }
    boolean wheel(double x,double y,double by) {
        var area=shows(Part.CHAT) && CHAT_AT.has(x,y)?talk:shows(Part.LIST) && LIST_AT.has(x,y)?list:null;
        if (area!=null) area.target=Math.clamp(area.target+(area.up?by:-by)*ROW*1.5,0.,area.limit());
        return area!=null;
    }
    void press(double x,double y,boolean twice) {
        for (var area:new Area[]{list,talk}) if (overBar(area,x,y)) {
            boolean on=y>=area.barY() && y<area.barY()+area.barH();
            area.grab=on?y-area.barY():area.barH()*.5;
            area.held=true;
            dragging=area;
            area.drag(y);
            return;
        }
        var f=fieldAt(x,y);
        if (f!=null) {
            friends.focus(f.model);
            f.model.move(caretAt(f,x),false);
            if (twice) f.model.selectWord();
            else selecting=f;
            return;
        }
        pressedHead=headAt(x,y);
        pressed=pressedHead==null?at(x,y):null;
        beside=pressed==null && pressedHead==null && free(x,y);
        // The line for a message stays open while one clicks around in the conversation.
        if (pressed==null && pressedHead==null && friends.page()!=Friends.Page.CHAT) friends.blur();
    }
    void drag(double x,double y) {
        if (dragging!=null) dragging.drag(y);
        else if (selecting!=null) selecting.model.move(caretAt(selecting,x),true);
    }
    void release(double x,double y,Minecraft game) {
        if (dragging!=null) {
            dragging.held=false;
            dragging=null;
            return;
        }
        selecting=null;
        var b=pressed;
        var h=pressedHead;
        pressed=null;
        pressedHead=null;
        if (h!=null) {
            if (h==headAt(x,y)) run("open:"+h.name,game,null);
        } else if (b!=null && !b.off && b==at(x,y)) run(b.command,game,b);
        else if (beside && free(x,y)) close(game);
        beside=false;
    }
    /** Closes what is open beside the players. False when there is nothing. */
    boolean close(Minecraft game) {
        String command=friends.closing();
        if (command==null) return false;
        run(command,game,null);
        return true;
    }
    /** Only the clearing is there. */
    private boolean free(double x,double y) {
        for (var c:cards) if (c!=null && c.gone==0 && c.part!=Part.LOBBY && c.at.has(x,y)) return false;
        return at(x,y)==null;
    }
    private void run(String command,Minecraft game,Button b) {
        switch(command) {
            case "newest" -> {
                talk.target=0;
                UiSounds.play(UiSounds.Kind.CLICK);
                return;
            }
            default -> {}
        }
        if (!friends.click(command,game)) return;
        if (command.startsWith("alert:")) UiSounds.play(friends.alerts[command.charAt(6)-'0']?UiSounds.Kind.TOGGLE_ON:UiSounds.Kind.TOGGLE_OFF);
        else if (command.startsWith("open:") || command.startsWith("panel:") || command.startsWith("tab:") || command.startsWith("lobby:") || command.equals("back") || command.equals("add") || command.equals("profile"))
            UiSounds.play(UiSounds.Kind.TAB);
        else UiSounds.play(UiSounds.Kind.CLICK);
        if (b!=null && b.look==Look.DISC && command.startsWith("status:")) {
            b.pulse=1;
            figure.turn();
        }
    }

    // ---- Drawing ----
    private static final int SIZE=11,CODES=3;
    // The corners, the places at the corners, one packed number and the two ends of a list. The color, the kind and a pair.
    private float[] numbers_=new float[400*SIZE];
    private int[] codes=new int[400*CODES];
    private int count,accent,theme;
    private double shiftX,shiftY,zoom=1,opacity,whole=1,unit=1;
    private Area inside;
    private double clipTop,clipBottom;

    private void put(int kind,double hover,double extra,double a,double b,int rgb,double alpha,double x,double y,double w,double h,
                     double u0,double v0,double u1,double v1) {
        int solid=(int)Math.round(255*Math.clamp(alpha*opacity,0.,1.));
        if (solid==0 || w<=0 || h<=0) return;
        float top=(float)(shiftY+y*zoom),bottom=(float)(shiftY+(y+h)*zoom);
        if (inside!=null && (bottom<=clipTop || top>=clipBottom)) return;
        if (count*CODES==codes.length) {
            numbers_=Arrays.copyOf(numbers_,2*numbers_.length);
            codes=Arrays.copyOf(codes,2*codes.length);
        }
        int i=count*SIZE,j=count*CODES;
        numbers_[i]=(float)(shiftX+x*zoom);
        numbers_[i+1]=top;
        numbers_[i+2]=(float)(shiftX+(x+w)*zoom);
        numbers_[i+3]=bottom;
        numbers_[i+4]=(float)u0;
        numbers_[i+5]=(float)v0;
        numbers_[i+6]=(float)u1;
        numbers_[i+7]=(float)v1;
        numbers_[i+8]=(float)extra;
        numbers_[i+9]=(float)clipTop;
        numbers_[i+10]=(float)clipBottom;
        codes[j]=solid<<24|rgb&0xffffff;
        codes[j+1]=kind|(int)Math.round(63*Math.clamp(hover,0.,1.))<<5|theme<<11|(inside!=null?1<<12:0);
        codes[j+2]=(int)Math.clamp(Math.round(a*8),-32767,32767)<<16|Math.clamp(Math.round(b*8),-32767,32767)&0xffff;
        count++;
    }
    private static double pack(double w,double h) { return Math.round(w)*2048.+Math.round(h); }
    private void box(int rgb,double alpha,double x,double y,double w,double h,double r) {
        put(BOX,r/63,pack(w,h),0,0,rgb,alpha,x,y,w,h,0,0,Math.round(w),Math.round(h));
    }
    private void frame(int rgb,double alpha,double x,double y,double w,double h,double r) {
        put(FRAME,r/63,pack(w,h),0,0,rgb,alpha,x,y,w,h,0,0,Math.round(w),Math.round(h));
    }
    /** A part of a piece of the atlas, from one side to the other in units. */
    private void words(Tile t,double x,double cy,int rgb,double alpha) {
        atlas.touch(t);
        if (!t.ready()) return;
        double left=x-PAD,top=cy-t.height*.5;
        if (zoom==1) {
            // A still word stands on whole pixels, so it is sharp.
            left=Math.round((left+shiftX)*unit)/unit-shiftX;
            top=Math.round((top+shiftY)*unit)/unit-shiftY;
        }
        put(WORDS,0,0,0,0,rgb,alpha*t.shown(now),left,top,t.width,t.height,t.left,t.top,t.right,t.bottom);
    }
    private void centered(Tile t,double cx,double cy,int rgb,double alpha) { words(t,cx-t.wide*.5,cy,rgb,alpha); }
    private void picture(Tile t,double cx,double cy,double size,double dim,double alpha) {
        atlas.touch(t);
        if (t.ready()) put(PICTURE,0,dim,0,0,0xffffff,alpha*t.shown(now),cx-size*.5,cy-size*.5,size,size,t.left,t.top,t.right,t.bottom);
    }
    /** The state of a friend. Who is online has a soft wave around the dot. */
    private void dot(double cx,double cy,int rgb,boolean here,double alpha,double seed) {
        put(DOT,here?1:0,seed%64,0,0,rgb,alpha,cx-16,cy-16,32,32,-16,-16,16,16);
    }

    private double keepX,keepY,keepZoom,keepOpacity;
    /** The next pieces belong to this button: it grows a little and gives way when it is pressed. */
    private void enter(Button b,double grow) {
        keepX=shiftX;
        keepY=shiftY;
        keepZoom=zoom;
        double s=1+grow*b.hover-.035*b.press,cx=b.x+b.w*.5,cy=b.y+b.h*.5;
        shiftX+=cx*(1-s)*zoom;
        shiftY+=cy*(1-s)*zoom;
        zoom*=s;
    }
    private void leave() {
        shiftX=keepX;
        shiftY=keepY;
        zoom=keepZoom;
    }
    private void icons(Icons set,double x,double y,double w,double h,double alpha) {
        if (set.spots.isEmpty()) return;
        int left=(int)Math.floor(x),top=(int)Math.floor(y),right=(int)Math.ceil(x+w),bottom=(int)Math.ceil(y+h);
        if (inside!=null) {
            double middle=shiftY+(y+h*.5)*zoom;
            alpha*=Math.clamp(Math.min(middle-clipTop,clipBottom-middle)/26,0.,1.);
            double from=(shiftYOf(inside.view.y())-shiftY)/zoom,to=(shiftYOf(inside.view.y()+inside.view.h())-shiftY)/zoom;
            top=Math.max(top,(int)Math.ceil(from));
            bottom=Math.min(bottom,(int)Math.floor(to));
        }
        if (bottom<=top || alpha<=0) return;
        jobs.add(new Job(set,left,top,right-left,bottom-top,shiftX+left*zoom,shiftY+top*zoom,zoom,opacity*alpha));
    }
    private double cardShift,cardZoom=1;
    private double shiftYOf(double y) { return cardShift+y*cardZoom; }

    /**
     * Draws the page of one theme. The circle is the radius of the reveal around the button of the theme, 0 without one.
     * The pictures are the atlas and the player, the scale is the number of pixels for one unit of the menu.
     */
    GuiElementRenderState draw(Matrix3x2f pose,TextureSetup pictures,Appearance style,double circle,double alpha,double scale) {
        whole=alpha;
        unit=scale;
        count=0;
        jobs.clear();
        accent=style.visibleAccent();
        theme=style.light()?1:0;
        // The clearing fills the page from edge to edge, everything else lies on it. What leaves is below what comes.
        shiftX=shiftY=0;
        zoom=1;
        opacity=alpha*fade((now-start)/240e6);
        put(LOBBY,0,Math.round(63*LobbyStage.shown())+64*Math.round(63*me.flash())+4096*Math.round(63*mate.flash()),me.x,guest.isEmpty() && mate.flash()<=0?4000:mate.x,accent,1,
                Studio.X,Studio.Y,Studio.W,Studio.H,0,0,Studio.W,Studio.H);
        for (int pass=0;pass<2;pass++) for (int i=0;i<cards.length;i++) {
            var c=cards[i];
            if (c==null || c.gone!=0!=(pass==0)) continue;
            if (c.gone!=0 && now-c.gone>=LEAVE) cards[i]=null;
            else draw(c);
        }
        var matrix=new Matrix3x2f(pose);
        int phase=(int)(System.nanoTime()/976_562L&0xffff);
        return new Layer(pictures,matrix,new ScreenRectangle(Studio.X,Studio.Y,Studio.W,Studio.H).transformMaxBounds(matrix),
                Arrays.copyOf(numbers_,count*SIZE),Arrays.copyOf(codes,count*CODES),phase,(float)circle);
    }
    /** Hands the icons of the cards that were just drawn to the stage. */
    void icons(IconStage stage) {
        for (var job:jobs) stage.add(job.set.clock,job.set.get(),job.left,job.top,job.w,job.h,job.x,job.y,job.scale,job.opacity);
    }

    private void draw(Card c) {
        var p=c.at;
        double ms=(now-c.since)*1e-6,come=glide(ms/440),gone=c.gone==0?0:Math.min(1,(now-c.gone)/(double)LEAVE),alpha=fade(ms/230)*(1-fade(gone));
        if (alpha<=0) return;
        // What belongs to a button glides in from the right side, the lower card comes from below.
        shiftX=c.part==Part.LOBBY || c.part==Part.DECK?0:110*(1-come)+70*gone*gone;
        shiftY=c.part==Part.DECK?64*(1-come)+30*gone*gone:0;
        zoom=1;
        opacity=alpha*whole;
        double cx=cursorX-p.x(),cy=cursorY-p.y();
        switch(c.part) {
            case HERO -> {
                double talk=Math.clamp((430-c.height)/280,0.,1.);
                put(HERO,0,Math.round(c.height)+Math.round(talk*63)/64.,-18*lookX,-11*lookY,accent,1,p.x(),p.y(),p.w(),c.height,0,0,p.w(),Math.round(c.height));
                return;
            }
            case CIRCLE,BANNER,LOBBY,DECK -> {}
            case ME -> put(ME,c.hover,figure.size(),cx,cy,accent,1,p.x(),p.y(),p.w(),p.h(),0,0,p.w(),p.h());
            default -> put(CARD,c.hover,pack(p.w(),p.h()),cx,cy,accent,1,p.x(),p.y(),p.w(),p.h(),0,0,p.w(),p.h());
        }
        // Other words on the same card come softly.
        if (c.changed!=0) {
            double t=(now-c.changed)/220e6;
            opacity*=fade(t);
            shiftY+=9*(1-glide(t));
        }
        cardShift=shiftY;
        cardZoom=zoom;
        switch(c.part) {
            case CIRCLE -> drawCircle();
            case BANNER -> {
                picture(bannerFace,p.x()+152,p.y()+76,86,0,1);
                if (bannerColor>=0) dot(p.x()+225,p.y()+101,bannerColor,bannerHere,1,0);
            }
            case ME -> dot(ME_AT.x()+38,ME_AT.y()+84,mood,!friends.status().equals("Invisible"),1,0);
            case LIST -> {
                double x=p.x()+20,y=p.y()+156;
                box(tileRgb(0),1,x,y,440,56,19);
                box(accent,.25,x+4+segment*144,y+4,144,48,16);
            }
            case FORM -> drawForm(c);
            case LOBBY -> drawNames();
            case DECK -> drawDeck();
            default -> {}
        }
        for (var l:c.labels) words(l.tile,l.x,l.cy,rgb(l.role),1);
        for (var zone:c.marks) icons(c.icons,zone.x(),zone.y(),zone.w(),zone.h(),1);
        if (c.part==Part.RECENT) for (var f:recent) drawFriend(c,f);
        for (var b:c.buttons) if (!b.area) drawButton(c,b);
        for (var f:c.fields) drawField(c,f);
        if (c.part==Part.LIST) drawRows(c);
        else if (c.part==Part.CHAT) drawTalk(c);
        else if (c.part==Part.ALERTS) {
            Button hot=null;
            for (var b:c.buttons) if (hot==null || b.hover>hot.hover) hot=b;
            double show=Math.clamp(2*hot.hover-1,0.,1.),rest=Math.clamp(1-2*hot.hover,0.,1.);
            var hint=hints[hot.command.charAt(6)-'0'];
            words(hints[4],p.x()+p.w()-28-hints[4].wide,p.y()+45,rgb(MUTED),rest);
            if (show>0) words(hint,p.x()+p.w()-28-hint.wide,p.y()+45,rgb(SECOND),show);
            else atlas.touch(hint);
        }
        if (notice!=null && noticeShown>0 && c.gone==0) drawNotice(c);
    }

    private void drawNotice(Card c) {
        var p=c.at;
        int ink=rgb(noticeBad?WARN:SECOND);
        if (c.part==Part.FORM) words(notice,noticeX,noticeY,ink,noticeShown);
        else if (c.part==Part.CHAT || c.part==Part.LOBBY && !shows(Part.FORM) && !shows(Part.CHAT)) {
            // On a card of its own, it can stand above anything.
            double w=notice.wide+44,x=c.part==Part.LOBBY?p.x()+37:p.x()+(p.w()-w)*.5,y=p.y()+(c.part==Part.LOBBY?130:20);
            y+=8*(1-noticeShown);
            if (c.part!=Part.CHAT) box(0x1b1a20,.92*noticeShown,x,y,w,48,18);
            else box(mix(tileRgb(1),accent,noticeBad?0:.10),noticeShown,x,y,w,48,18);
            words(notice,x+22,y+24,c.part!=Part.CHAT?noticeBad?0xff8f92:0xf6f3fa:rgb(noticeBad?WARN:TEXT),noticeShown);
        }
    }

    // ---- The hero ----
    private final Tile[] digits=new Tile[10];
    private final char[] figures=new char[8];
    private void number(int value,double x,double cy,double swell) {
        int n=0;
        value=Math.clamp(value,0,99999);
        do {
            figures[n++]=(char)('0'+value%10);
            value/=10;
        } while (value>0);
        for (int i=n-1;i>=0;i--) {
            int d=figures[i]-'0';
            var t=digits[d];
            if (t==null) t=digits[d]=atlas.text(String.valueOf(figures[i]),SEMIBOLD,43,0);
            atlas.touch(t);
            if (t.ready()) put(WORDS,0,0,0,0,0xf6f3fa,1,x-PAD-t.width*(swell-1)*.5,cy-t.height*.5*swell,t.width*swell,t.height*swell,t.left,t.top,t.right,t.bottom);
            x+=t.wide;
        }
    }
    private void drawCircle() {
        int x=HERO_AT.x(),y=HERO_AT.y();
        for (int i=0;i<3;i++) number((int)Math.round(counts[i].value(now)),x+40+i*142,y+340,counts[i].swell(now));
        boolean behind=true;
        for (var h:order) {
            if (behind && h.depth>0) {
                star();
                behind=false;
            }
            drawHead(h);
        }
        if (behind) star();
        if (overHead!=null || calm>.02) for (var h:order) if (h.hover>.02) {
            // The name on a small dark card, so that it can be read above everything.
            double w=Math.max(h.title.wide,h.state.wide)+32,cy=h.y+62-6*(1-h.hover),left=Math.clamp(h.x-w*.5,x+12.,x+MAIN-12-w);
            box(0x17161b,.90*h.hover,left,cy-29,w,58,15);
            centered(h.title,left+w*.5,cy-11,0xf6f3fa,h.hover);
            centered(h.state,left+w*.5,cy+13,0xb7b0bd,h.hover);
        }
    }
    private void star() {
        if (own!=null) picture(own,HERO_AT.x()+SUN_X+look(18),HERO_AT.y()+SUN_Y-11*lookY,64,0,1);
    }
    private void drawHead(Head h) {
        double size=50*(.84+.16*h.depth)*(1+.16*h.hover)*(.6+.4*h.shown),alpha=h.shown*(1-.28*h.dim*(1-h.hover));
        if (h.unread>0) put(RING,0,size*.62+3,0,0,accent,h.shown,h.x-44,h.y-44,88,88,-44,-44,44,44);
        picture(h.face,h.x,h.y,size,h.dim*(1-.6*h.hover)+(1-h.dim)*Math.max(0,-h.depth)*.25,alpha);
        if (h.here) dot(h.x+size*.40,h.y+size*.40,h.color,true,h.shown,h.r);
    }

    // ---- Buttons and lines for text ----
    private void drawButton(Card c,Button b) {
        if (b.look==Look.NONE) {
            if (b.word!=null) words(b.word,b.x+b.wordX,b.y+b.wordY,mix(rgb(SECOND),rgb(TEXT),Math.max(b.on,b.hover)),1);
            return;
        }
        double show=b.command.equals("newest")?newest:1,off=b.off?.45:1;
        if (show<=0) return;
        double saved=opacity;
        opacity*=show;
        enter(b,switch(b.look) { case DISC -> .07; case BOWL -> b.w<60?.07:.03; case SWITCH,GHOST -> .015; default -> 0; });
        switch(b.look) {
            case SOFT,GHOST -> {
                box(mix(tileRgb(b.hover),accent,.16*b.on),1,b.x,b.y,b.w,b.h,b.look==Look.SOFT?18:21);
                if (b.warn) box(rgb(WARN),.14,b.x,b.y,b.w,b.h,18);
            }
            case LIT -> box(mix(tileRgb(0),accent,.26+.10*b.hover),off,b.x,b.y,b.w,b.h,18);
            case GLASS -> {
                box(mix(0x1d1b22,accent,.50+.14*b.hover),off,b.x,b.y,b.w,b.h,24);
                frame(mix(accent,0xffffff,.25+.25*b.hover),.75*off,b.x,b.y,b.w,b.h,24);
            }
            case BOWL -> {
                double r=Math.min(b.w*.5,24+5*(b.w<60?1:0));
                // Dark glass, because the clearing behind it can be bright.
                if (c.part==Part.LOBBY || b.seat) box(0x17151e,.62,b.x,b.y,b.w,b.h,r);
                box(b.warn?0xff777a:0xffffff,b.warn?.20+.06*b.hover:.09+.08*b.hover,b.x,b.y,b.w,b.h,r);
                if (b.on>0) box(accent,.42*b.on,b.x,b.y,b.w,b.h,r);
            }
            case DISC -> drawDisc(b,off);
            case SWITCH -> {
                var t=b.toggle;
                put(SWITCH,b.hover,Math.round(63*Math.clamp(t.color(),0.,1.))+64*Math.round(255*Math.clamp((t.position()+.1)/1.2,0.,1.))
                        +16384*Math.round(63*t.pulse()),0,0,accent,1,b.x,b.y,b.w,b.h,0,0,TILE_W,TILE_H);
            }
            default -> {}
        }
        if (b.seat) {
            picture(b.picture,b.x+46,b.y+42,50,0,1);
            dot(b.x+68,b.y+62,b.color,true,1,b.x*.05);
            words(b.second,b.x+84,b.y+56,0xb7b0bd,1);
        } else if (b.picture!=null) picture(b.picture,b.x+50,b.y+b.h*.5,40,0,1);
        if (b.look==Look.GHOST) {
            centered(b.word,b.x+b.w*.5,b.y+196,rgb(TEXT),1);
            centered(b.second,b.x+b.w*.5,b.y+232,rgb(SECOND),1);
        } else if (b.word!=null) words(b.word,b.x+b.wordX,b.y+b.wordY,rgb(b.look==Look.SWITCH && !b.toggle.isOn()?SECOND:ink(b,false)),off);
        if (b.icon) icons(b.area?c.rows:c.icons,b.x,b.y,b.w,b.h,off);
        if (b.look==Look.BOWL && b.second!=null && !b.seat) {
            // How much waits behind this button.
            double w=Math.max(30,b.second.wide+18);
            box(accent,1,b.x+b.w-w+9,b.y-9,w,30,15);
            centered(b.second,b.x+b.w-w*.5+9,b.y+6,bright(accent)?0x17151e:0xffffff,1);
        }
        leave();
        opacity=saved;
    }
    private static boolean bright(int rgb) { return .30*(rgb>>16&255)+.59*(rgb>>8&255)+.11*(rgb&255)>150; }
    private void drawDisc(Button b,double alpha) {
        // The shader draws a disc with the radius 31 and leaves room for the wave around it.
        double cx=b.x+b.w*.5,cy=b.y+b.h*.5,r=b.w*.5*48/31;
        put(ROUND,b.hover,Math.round(63*b.on)+64*Math.round(63*b.pulse),0,0,accent,alpha,cx-r,cy-r,2*r,2*r,-48,-48,48,48);
    }

    private final Tile[][] glyphs=new Tile[2][0x530];
    private Tile glyph(String text,int at,int n,int size) {
        char c=text.charAt(at);
        if (n>1 || c>=0x530) return atlas.text(text.substring(at,at+n),REGULAR,size,0);
        var set=glyphs[size==27?0:1];
        if (set[c]==null) set[c]=atlas.text(String.valueOf(c),REGULAR,size,0);
        return set[c];
    }
    private static int size(Field f) { return f.h>70?27:24; }
    private int caretAt(Field f,double px) {
        String s=f.model.text;
        double x=f.x+f.inset-f.scroll;
        for (int i=0;i<s.length();) {
            int n=Character.charCount(s.codePointAt(i));
            double w=glyph(s,i,n,size(f)).wide;
            if (px<x+w*.5) return i;
            x+=w;
            i+=n;
        }
        return s.length();
    }
    private void drawField(Card c,Field f) {
        String s=f.model.text;
        int size=size(f);
        double r=f.h>70?19:17,left=f.x+f.inset,room=f.w-f.inset-24,caret=0,from=0,to=0,x=0;
        box(mix(tileRgb(.35*f.focus),accent,.03*f.focus),1,f.x,f.y,f.w,f.h,r);
        if (f.focus>0) frame(accent,f.focus,f.x,f.y,f.w,f.h,r);
        if (f.icon) icons(c.icons,f.x,f.y,f.w,f.h,1);
        for (int i=0;i<=s.length();) {
            if (i==f.model.caret) caret=x;
            if (i==f.model.from()) from=x;
            if (i==f.model.to()) to=x;
            if (i==s.length()) break;
            int n=Character.charCount(s.codePointAt(i));
            x+=glyph(s,i,n,size).wide;
            i+=n;
        }
        // The caret always stays in sight.
        f.scroll=Math.clamp(f.scroll,Math.max(0,caret-room+4),Math.max(0,Math.min(caret,Math.max(0,x-room+4))));
        double cy=f.y+f.h*.5,start=left-f.scroll,end=left+room;
        if (s.isEmpty()) words(f.hint,left+5*f.focus,cy,rgb(MUTED),1);
        if (to>from && f.focus>0) {
            double a=Math.max(left-2,start+from),b=Math.min(end,start+to);
            box(accent,.33*f.focus,a,cy-size*.72,b-a,size*1.44,5);
        }
        x=start;
        int ink=rgb(TEXT);
        for (int i=0;i<s.length();) {
            int n=Character.charCount(s.codePointAt(i));
            var t=glyph(s,i,n,size);
            // The letters at both ends fade out.
            if (x+t.wide>left-2 && x<end) words(t,x,cy,ink,Math.clamp(Math.min((x+t.wide-left+4)/16,(end-x)/16),0.,1.));
            x+=t.wide;
            i+=n;
        }
        if (f.focus>0) box(accent,f.focus,start+caret-1.5,cy-size*.68,3,size*1.36,1.5);
    }

    // ---- The list ----
    private void open(Area area) {
        inside=area;
        double top=shiftYOf(area.view.y()),bottom=shiftYOf(area.view.y()+area.view.h()),above=area.up?area.limit()-area.at:area.at,below=area.limit()-above;
        // An end without anything behind it is not soft.
        clipTop=top-26+Math.min(26,Math.max(0,above));
        clipBottom=bottom+26-Math.min(26,Math.max(0,below));
        shiftY+=area.origin()*zoom;
    }
    private void close(Area area) {
        shiftY-=area.origin()*zoom;
        inside=null;
        clipTop=clipBottom=0;
        if (area.limit()<=0) return;
        double w=6+4*area.heat,x=area.view.x()+area.view.w()-w-1;
        box(theme==1?0xe4e7ef:0x1b1b1b,1,x,area.view.y(),w,area.view.h(),w*.5);
        box(mix(theme==1?0xaeb6c9:0x4a4a4f,accent,.35+.65*area.heat),1,x,area.barY(),w,area.barH(),w*.5);
    }
    private void drawRows(Card c) {
        open(list);
        double from=list.at-ROW,to=list.at+list.view.h(),base=shiftY,x=LIST_AT.x(),saved=opacity;
        for (var r:rows) {
            if (r.y<from || r.y>to) continue;
            if (r.face==null) {
                r.face=atlas.picture(FACE,r.name,48);
            }
            if (r.name_==null) {
                r.name_=atlas.text(r.name,SEMIBOLD,24,r.contact.friend()?r.pinned?270:300:222);
            }
            if (r.detail_==null) r.detail_=atlas.text(r.detail,REGULAR,20,r.contact.friend()?r.unread>0?250:300:r.contact.kind().equals("requests")?236:290);
            if (r.unread>0 && r.badge==null) r.badge=atlas.text(r.unread>99?"99+":""+r.unread,SEMIBOLD,19,0);
            // It was laid out at its new place and glides there.
            shiftY=base+(r.y-r.to)*zoom;
            opacity=saved*r.shown;
            var b=r.open;
            if (b.hover>0) box(tileRgb(.4),.85*b.hover,b.x,b.y,b.w,b.h,18);
            if (r.chosen) {
                box(accent,.12,b.x,b.y,b.w,b.h,18);
                frame(accent,1,b.x,b.y,b.w,b.h,18);
            }
            double y=r.to;
            boolean friend=r.contact.friend(),here=r.contact.online();
            picture(r.face,x+54,y+36,48,friend && !here?.8:0,1);
            if (friend) dot(x+75,y+56,statusRgb(r.contact.status()),here,1,r.to*.3);
            words(r.name_,x+93,y+24,rgb(TEXT),1);
            words(r.detail_,x+93,y+51,rgb(r.unread>0?INK:SECOND),1);
            if (r.badge!=null && r.unread>0) {
                double w=Math.max(34,r.badge.wide+20);
                box(accent,.22,x+448-w,y+37,w,30,12);
                centered(r.badge,x+448-w*.5,y+52,rgb(INK),1);
            }
            if (b.icon) icons(c.rows,x+370,y+6,34,30,1);
        }
        shiftY=base;
        opacity=saved;
        for (var b:c.buttons) if (b.area && b.look!=Look.NONE && b.y>=from && b.y<=to+ROW) drawButton(c,b);
        close(list);
    }

    private void drawFriend(Card c,Friendly f) {
        var b=f.open;
        enter(b,.012);
        put(FRIEND,b.hover,Math.round(63*f.here)+64*Math.round(63*f.news),cursorX-b.x,cursorY-b.y,accent,1,b.x,b.y,b.w,b.h,0,0,FRIEND_W,FRIEND_H);
        double cx=b.x+b.w*.5;
        picture(f.face,cx,b.y+92,92*(1+.05*b.hover),.8*(1-f.here),1);
        dot(cx+40,b.y+132,f.color,f.online,1,b.x*.05);
        centered(f.name,cx,b.y+171,rgb(TEXT),1);
        centered(f.state,cx,b.y+202,rgb(SECOND),1);
        centered(f.said,cx,b.y+241,rgb(f.waits?INK:SECOND),1);
        if (f.time!=null) centered(f.time,cx,b.y+290,rgb(MUTED),1);
        if (f.badge!=null) {
            double w=Math.max(36,f.badge.wide+22);
            box(accent,.24,b.x+b.w-18-w,b.y+18,w,34,13);
            centered(f.badge,b.x+b.w-18-w*.5,b.y+35,rgb(INK),1);
        }
        if (f.pinned) icons(c.icons,b.x+10,b.y+10,46,46,1);
        leave();
    }

    // ---- The conversation ----
    private double newest;
    private void drawTalk(Card c) {
        newest=Math.clamp((talk.at-160)/80,0.,1.);
        if (!bubbles.isEmpty()) {
            open(talk);
            double saved=opacity,base=shiftY,top=-talk.at-talk.view.h()-70,bottom=-talk.at+10;
            for (var b:bubbles) {
                if (b.y+b.h+30<top || b.y-60>bottom) continue;
                drawBubble(b,saved,base);
            }
            opacity=saved;
            shiftY=base;
            for (var b:bubbles) if (b.server!=null && b.y+b.h>top && b.y<bottom) {
                drawButton(c,b.join);
                icons(c.rows,b.mine?CHAT_AT.x()+MAIN-34-b.w:CHAT_AT.x()+34,b.y,76,96,1);
            }
            close(talk);
        } else if (friends.talk()==null) {
            double cx=CHAT_AT.x()+MAIN*.5,cy=CHAT_AT.y()+420;
            put(SPINNER,0,26,0,0,accent,1,cx-32,cy-32,64,64,-32,-32,32,32);
        }
    }
    private void drawBubble(Bubble b,double saved,double base) {
        double come=b.born==0?1:glide((now-b.born)/240e6),x=b.mine?CHAT_AT.x()+MAIN-34-b.w:CHAT_AT.x()+34;
        opacity=saved*come;
        shiftY=base+14*(1-come)*zoom;
        if (b.day!=null) {
            if (b.day_==null) b.day_=atlas.text(b.day,MEDIUM,19,0);
            centered(b.day_,CHAT_AT.x()+MAIN*.5,b.y-30,rgb(MUTED),1);
        }
        box(b.mine?mix(tileRgb(0),accent,theme==1?.24:.27):tileRgb(0),b.waits?.72:1,x,b.y,b.w,b.h,21);
        if (b.failed) box(rgb(WARN),.14+.06*b.retry.hover,x,b.y,b.w,b.h,21);
        if (b.server!=null) {
            if (b.tiles==null) b.tiles=new Tile[]{atlas.text(b.mine?"You invited":"Join my server",SEMIBOLD,24,300),atlas.text(b.server,REGULAR,21,300)};
            words(b.tiles[0],x+74,b.y+36,rgb(TEXT),1);
            words(b.tiles[1],x+74,b.y+68,rgb(SECOND),1);
        } else {
            if (b.tiles==null) b.tiles=new Tile[b.lines.size()];
            for (int i=0;i<b.tiles.length;i++) {
                double cy=b.y+28+i*LINE;
                if (b.tiles[i]==null) b.tiles[i]=atlas.text(b.lines.get(i),REGULAR,25,0);
                words(b.tiles[i],x+22,cy,rgb(TEXT),b.waits?.8:1);
            }
        }
        if (b.foot!=null) {
            if (b.foot_==null) b.foot_=atlas.text(b.foot,REGULAR,18,0);
            words(b.foot_,b.mine?x+b.w-6-b.foot_.wide:x+6,b.y+b.h+17,rgb(b.failed?WARN:MUTED),1);
        }
    }

    private void drawForm(Card c) {
        for (var r:rules) box(theme==1?0xdfe3ec:0x2a2a2e,1,r[0],r[1],r[2],2,1);
        double x=FORM_AT.x()+44,y=FORM_AT.y();
        if (!spinning && preview!=null) {
            // The head for the nickname that is being written.
            box(tileRgb(0),1,previewX-88,previewY-88,176,176,34);
            picture(preview,previewX,previewY,136,0,1);
        }
        if (!spinning) return;
        boolean waits=c.key.equals("GOOGLE") || code==null;
        if (c.key.equals("MICROSOFT")) {
            box(tileRgb(0),1,x,y+288,MAIN-88,116,21);
            if (code!=null) words(code,x+32,y+346,rgb(INK),1);
        }
        double cx=waits && c.key.equals("MICROSOFT")?x+60:FORM_AT.x()+MAIN-44-40,cy=waits && c.key.equals("MICROSOFT")?y+346:y+190;
        put(SPINNER,0,26,0,0,accent,1,cx-32,cy-32,64,64,-32,-32,32,32);
    }

    /** Everything in it belongs to this frame only. */
    private record Layer(TextureSetup textureSetup,Matrix3x2f pose,ScreenRectangle bounds,float[] numbers,int[] codes,int phase,float circle)
            implements GuiElementRenderState {
        @Override public RenderPipeline pipeline() { return Pipeline.CARDS; }
        @Override public ScreenRectangle scissorArea() { return null; }
        @Override public void buildVertices(VertexConsumer out) {
            for (int i=0,j=0;i<numbers.length;i+=SIZE,j+=CODES) {
                vertex(out,i,j,0,1);
                vertex(out,i,j,0,3);
                vertex(out,i,j,2,3);
                vertex(out,i,j,2,1);
            }
        }
        private static short eighths(float v) { return (short)Math.clamp(Math.round(v*8),-32767,32767); }
        private void vertex(VertexConsumer out,int i,int j,int side,int level) {
            float x=numbers[i+side],y=numbers[i+level];
            out.addVertexWith2DPose(pose,x,y).setColor(codes[j]).setUv(numbers[i+4+side],numbers[i+4+level]).setUv1(codes[j+1],(short)phase);
            if ((codes[j+1]>>12&1)==1) out.setUv2(eighths(y-numbers[i+9]),eighths(numbers[i+10]-y));
            else out.setUv2(codes[j+2]>>16,(short)codes[j+2]);
            if (circle>0) out.setUv3((x-Menu.THEME_X)/circle,(y-Menu.THEME_Y)/circle);
            else out.setUv3(0,0);
            out.setLineWidth(numbers[i+8]);
        }
    }
}
