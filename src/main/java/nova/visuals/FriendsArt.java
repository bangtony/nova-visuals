package nova.visuals;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import static nova.visuals.Friends.*;
import static nova.visuals.Menu.REGULAR;
import static nova.visuals.Menu.MEDIUM;
import static nova.visuals.Menu.SEMIBOLD;
import static nova.visuals.MenuIcon.*;

/** Immutable page snapshots are painted on Workers.PAGES. Hit regions travel with the finished pixels. */
final class FriendsArt {
    record Hit(int x,int y,int w,int h,String action) {
        boolean contains(double px,double py) { return px>=x && py>=y && px<x+w && py<y+h; }
    }
    record Layout(View view,List<Hit> hits,int limit) {
        Hit at(double x,double y) {
            for (int i=0;i<hits.size();i++) if (hits.get(i).contains(x,y)) return hits.get(i);
            return null;
        }
        String hit(double x,double y) {
            Hit h=at(x,y);
            return h==null?null:h.action();
        }
    }
    static final int CHAT_HEAD=186;
    static final int FIELD_W=810,FIELD_H=84;
    private static final Hit NICKNAME=new Hit(43,783,FIELD_W,FIELD_H,"input");
    private static final Hit DETAILS=new Hit(585,805,FIELD_W,FIELD_H,"input");
    private static final Hit MESSAGE=new Hit(546,1074,737,FIELD_H,"input");
    static Hit field(Page page) {
        return switch(page) {
            case REGISTER -> NICKNAME;
            case ADD,STATUS -> DETAILS;
            case CHAT -> MESSAGE;
            default -> null;
        };
    }
    private final ArrayList<Hit> hits=new ArrayList<>();
    private final Menu m;
    private final Graphics2D g;
    private final View v;
    private final int accent;
    private int limit;
    private static final DateTimeFormatter TIME=DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());

    private FriendsArt(Menu menu,View view) {
        m=menu; g=m.g; v=view; accent=m.style.visibleAccent();
    }
    static Layout paint(BufferedImage image,View v) {
        var result=new Layout[1];
        Menu.render(image,W,H,v.style(),m->{
            var art=new FriendsArt(m,v);
            if (v.name().isEmpty()) art.auth();
            else { art.sidebar(); art.body(); }
            result[0]=new Layout(v,List.copyOf(art.hits),art.limit);
        });
        return result[0];
    }
    private static Font font(Font base,String s,int size) {
        return base.canDisplayUpTo(s)<0?base.deriveFont((float)size):new Font("Dialog",base.isBold()?Font.BOLD:Font.PLAIN,size);
    }
    private void text(String s,int x,int cy,int size,Font face,int ink,int width) {
        Font f=font(face,s,size);
        var fm=g.getFontMetrics(f);
        if (fm.stringWidth(s)>width) {
            int end=s.length();
            while (end>0 && fm.stringWidth(s.substring(0,end)+"…")>width) end=s.offsetByCodePoints(end,-1);
            s=s.substring(0,end)+"…";
        }
        m.label(s,x,cy,size,f,ink);
    }
    private void center(String s,int x,int y,int size,Font f,int ink) {
        var face=font(f,s,size);
        m.label(s,x-g.getFontMetrics(face).stringWidth(s)/2,y,size,face,ink);
    }
    private void panel(int x,int y,int w,int h) {
        m.box(x,y,w,h,28,m.light?0xffffff:0x121212);
        g.setStroke(new BasicStroke(1.5f));
        g.setColor(new Color(m.light?0x14000000:0x18ffffff,true));
        g.drawRoundRect(x+1,y+1,w-2,h-2,54,54);
    }
    private void tint(int x,int y,int w,int h,int r,int alpha) {
        g.setColor(new Color(alpha<<24|accent&0xffffff,true));
        g.fillRoundRect(x,y,w,h,r*2,r*2);
    }
    private void button(String cmd,String name,MenuIcon icon,int x,int y,int w,int h,boolean on) {
        hits.add(new Hit(x,y,w,h,cmd));
        m.box(x,y,w,h,18,m.tile());
        if (on) tint(x,y,w,h,18,50);
        int size=h>=75?27:h>=62?24:21;
        int cx=x+w/2,cy=y+h/2;
        int label=g.getFontMetrics(SEMIBOLD.deriveFont((float)size)).stringWidth(name);
        int ix=name.isEmpty()?cx:cx-label/2-8;
        m.zone(x,y,w,h);
        icon.draw(g,ix,cy,size+5,on?accent:m.secondary);
        if (!name.isEmpty()) m.label(name,ix+size/2+16,cy,size,SEMIBOLD,m.text);
    }
    private void dot(int x,int y,String status,int radius) {
        g.setColor(new Color(switch(status) {
            case "Online" -> 0x3cbf90;
            case "Away" -> 0xe7ac46;
            case "Busy" -> 0xe86378;
            default -> m.muted;
        }));
        g.fillOval(x-radius,y-radius,radius*2,radius*2);
    }
    private void avatar(String name,String status,int x,int y,int r) {
        FriendsIsland.portrait(g,name,x,y,2*r);
        if (status!=null) {
            int dx=x+r-3,dy=y+r-3;
            g.setColor(new Color(m.card)); g.fillOval(dx-12,dy-12,24,24);
            dot(dx,dy,status,8);
        }
    }

    private void heading(MenuIcon icon,String name,int x,int y) {
        m.zone(x,y-28,304,56);
        icon.draw(g,x+18,y,34,m.text);
        m.label(name,x+49,y,31,SEMIBOLD,m.text);
    }

    private void banner(String eyebrow,String title) {
        int left=v.name().isEmpty()?0:RIGHT;
        FriendsIsland.draw(g,W-(left==0?355:267),250);
        m.label(eyebrow,left+40,68,28,MEDIUM,0xdfeaff);
        text(title,left+38,135,62,SEMIBOLD,0xffffff,left==0?792:431);
    }
    private void metric(int x,int n,String label) {
        m.label(Integer.toString(n),x,338,43,SEMIBOLD,0xffffff);
        m.label(label,x,387,23,MEDIUM,0xe2e8f4);
    }

    private void auth() {
        banner("Welcome to","Nova Friends");
        m.zone(40,335,580,59);
        CHAT.draw(g,60,366,37,0xffffff);
        m.label("Chat with friends while you play",98,366,28,MEDIUM,0xffffff);

        int stage=MAIN+GAP;
        FriendsCamp.draw(g,stage,LOWER);
        m.zone(stage+18,LOWER+16,231,62);
        PLAYERS.draw(g,stage+45,LOWER+47,36,0xffffff);
        m.label("Campfire",stage+79,LOWER+47,31,SEMIBOLD,0xffffff);
        m.zone(stage,LOWER,SIDE,H-LOWER);
        SPARKLES.draw(g,stage+163,LOWER+659,34,0xffde99);
        m.label("Stoke fire",stage+197,LOWER+659,27,SEMIBOLD,0xfff3dc);
        panel(0,LOWER,MAIN,732);
        String title=switch(v.page()) {
            case LOGIN -> "Sign in";
            case REGISTER -> "Your profile";
            case GOOGLE -> "Google";
            case MICROSOFT -> "Microsoft";
            default -> "";
        };
        heading(v.page()==Page.REGISTER?PERSON:LOCK,title,27,LOWER+49);
        int x=43;
        switch(v.page()) {
            case LOGIN -> {
                m.label("Choose an account",x,644,45,SEMIBOLD,m.text);
                m.label("Sign in through your browser to open Friends.",x,710,28,REGULAR,m.secondary);
                provider("google","Google",x);
                provider("microsoft","Microsoft",502);
                m.box(43,1022,896,2,1,m.line);
                m.zone(42,1055,890,70);
                NAMETAG.draw(g,64,1084,34,m.secondary);
                m.label("New here? Choose a nickname after signing in.",101,1084,25,MEDIUM,m.secondary);
            }
            case REGISTER -> {
                m.label("Choose a nickname",x,650,44,SEMIBOLD,m.text);
                m.label("Use 3–20 Latin letters, numbers or underscores.",x,719,27,REGULAR,m.secondary);
                hits.add(field(v.page()));
                button("submit","Create profile",PERSON,x,913,541,86,true);
                button("logout","Sign out",UNLINK,603,913,250,86,false);
            }
            case GOOGLE,MICROSOFT -> {
                boolean ms=v.page()==Page.MICROSOFT;
                m.label(ms?"Enter your code":"Continue in your browser",x,637,43,SEMIBOLD,m.text);
                m.label(ms?"Use this code at microsoft.com/link.":"You can return here once you’ve signed in.",x,701,27,REGULAR,m.secondary);
                if (ms) {
                    m.box(x,761,896,112,20,m.tile());
                    m.label(v.code().isEmpty()?"…":v.code(),x+30,817,43,SEMIBOLD,accent);
                    button("copy","Copy",COPY,724,777,196,80,true);
                }
                button("browser","Open browser",SIGN_IN,x,922,563,86,true);
                button("cancel","Cancel",CROSS,625,922,314,86,false);
            }
            default -> {}
        }
        feedback(x,1143,887);
    }

    private void provider(String action,String title,int x) {
        int y=786;
        hits.add(new Hit(x,y,437,165,action));
        m.box(x,y,437,165,20,m.tile());
        m.zone(x,y,437,165);
        SIGN_IN.draw(g,x+389,y+46,31,accent);
        int a=x+31,b=y+27;
        if (action.equals("microsoft")) {
            int[] colors={0xf35325,0x81bc06,0x05a6f0,0xffba08};
            for (int i=0;i<4;i++) m.box(a+i%2*28,b+i/2*28,25,25,1,colors[i]);
        } else {
            g.setStroke(new BasicStroke(11,BasicStroke.CAP_BUTT,BasicStroke.JOIN_MITER));
            g.setColor(new Color(0xea4335)); g.drawArc(a+5,b+5,44,44,43,117);
            g.setColor(new Color(0xfbbc05)); g.drawArc(a+5,b+5,44,44,159,46);
            g.setColor(new Color(0x34a853)); g.drawArc(a+5,b+5,44,44,204,105);
            g.setColor(new Color(0x4285f4)); g.drawArc(a+5,b+5,44,44,308,52);
            g.fillRect(a+27,b+22,27,11);
        }
        m.label(title,x+30,y+119,29,SEMIBOLD,m.text);
    }
    private void feedback(int x,int y,int width) {
        if (!v.error().isEmpty()) text(v.error(),x,y,24,MEDIUM,m.light?0xb41932:0xff8888,width);
        else if (v.busy() && v.page()!=Page.GOOGLE && v.page()!=Page.MICROSOFT)
            m.label("Connecting…",x,y,23,MEDIUM,m.muted);
    }
    private int count(String kind) {
        int n=0;
        for (var c:v.contacts()) if (c.kind().equals(kind)) n++;
        return n;
    }
    private void sidebar() {
        panel(0,0,SIDE,172);
        avatar(v.name(),v.status(),79,86,49);
        text(v.name(),151,63,29,SEMIBOLD,m.text,213);
        text(v.note().isBlank()?v.status():v.note(),151,108,23,MEDIUM,m.secondary,212);
        button("edit","",SLIDERS,379,49,75,75,v.page()==Page.STATUS);
        panel(0,194,SIDE,996);
        heading(PLAYERS,"Friends",24,244);
        int requests=count("requests");
        button("tab:friends","All",PLAYERS,22,298,200,62,v.tab().equals("friends"));
        button("tab:requests","Requests"+(requests>0?" "+Math.min(requests,99):""),BELL,234,298,224,62,v.tab().equals("requests"));
        button("tab:sent","Sent",SEND,22,372,200,62,v.tab().equals("sent"));
        button("tab:blocked","Blocked",BLOCKED,234,372,224,62,v.tab().equals("blocked"));
        int n=0;
        for (var c:v.contacts()) {
            if (!c.kind().equals(v.tab())) continue;
            int i=n++-v.offset();
            if (i<0 || i>=ROWS) continue;
            int y=453+i*88;
            if (c.equals(v.other())) tint(17,y,444,84,19,42);
            hits.add(new Hit(17,y,444,84,"peer:"+c.name()));
            avatar(c.name(),v.tab().equals("friends")?c.status():null,67,y+42,29);
            text(c.name(),119,y+26,25,SEMIBOLD,m.text,267);
            String desc=switch(v.tab()) {
                case "requests" -> "Wants to connect";
                case "sent" -> "Request sent";
                case "blocked" -> "Blocked";
                default -> c.note().isBlank()?c.status():c.note();
            };
            text(desc,119,y+59,21,REGULAR,m.secondary,268);
            if (c.unread()>0) {
                tint(389,y+20,60,44,18,58);
                center(c.unread()>99?"99+":""+c.unread(),419,y+42,20,SEMIBOLD,accent);
            }
        }
        if (n==0) {
            MenuIcon icon=switch(v.tab()) {
                case "requests" -> BELL;
                case "sent" -> SEND;
                case "blocked" -> BLOCKED;
                default -> PLAYERS;
            };
            m.zone(150,593,176,155);
            icon.draw(g,240,694,68,m.muted);
            center(switch(v.tab()) {
                case "requests" -> "No pending requests";
                case "sent" -> "No sent requests";
                case "blocked" -> "No blocked players";
                default -> "No friends yet";
            },240,781,25,MEDIUM,m.secondary);
        }
        if (n>ROWS) m.box(467,453+v.offset()*616/n,5,616*ROWS/n,2,m.muted);
        button("add","Add friend",PERSON,22,1088,436,78,true);
    }
    private void quick(String cmd,String name,MenuIcon icon,int x,int y) {
        hits.add(new Hit(x,y,221,156,cmd));
        m.box(x,y,221,156,20,m.tile());
        m.zone(x,y,221,156);
        icon.draw(g,x+44,y+45,42,accent);
        m.label(name,x+22,y+116,24,MEDIUM,m.text);
    }
    private void welcome() {
        panel(RIGHT,LOWER,MAIN,280);
        heading(HUD,"Quick actions",RIGHT+24,507);
        quick("add","Add friend",PERSON,526,555);
        quick("tab:requests","Requests",BELL,764,555);
        quick("edit","Edit profile",SLIDERS,1001,555);
        quick("tab:sent","Sent requests",SEND,1239,555);

        panel(RIGHT,760,MAIN,430);
        heading(CHAT,"Conversations",RIGHT+24,809);
        int row=0;
        for (int pass=0;pass<2;pass++) for (var c:v.contacts()) {
            if (!c.kind().equals("friends") || (c.unread()>0)!=(pass==0) || row>=3) continue;
            int y=864+row++*89;
            hits.add(new Hit(526,y,934,83,"peer:"+c.name()));
            avatar(c.name(),c.status(),578,y+41,30);
            text(c.name(),634,y+40,27,SEMIBOLD,m.text,338);
            text(c.note().isBlank()?c.status():c.note(),982,y+40,23,MEDIUM,m.secondary,292);
            if (c.unread()>0) {
                tint(1317,y+17,73,46,18,39);
                center(c.unread()>99?"99+":""+c.unread(),1353,y+40,23,SEMIBOLD,accent);
            }
            m.zone(526,y,934,83);
            CHAT.draw(g,1416,y+41,32,accent);
        }
        if (row==0) {
            m.label("Your first conversation",553,957,36,SEMIBOLD,m.text);
            m.label("Add a friend by nickname to start chatting.",553,1016,26,REGULAR,m.secondary);
            button("add","Add friend",PERSON,553,1067,290,69,true);
        }
        feedback(546,1156,862);
    }
    private void body() {
        if (v.page()==Page.CHAT && v.other()!=null) { chat(); return; }
        int online=0,unread=0;
        for (var c:v.contacts()) if (c.kind().equals("friends")) {
            if (!c.status().equals("Offline")) online++;
            unread+=c.unread();
        }
        banner("Welcome back",v.name());
        metric(542,count("friends"),"friends");
        metric(700,online,"online");
        metric(855,unread,"unread");
        if (v.page()==Page.WELCOME) { welcome(); return; }
        panel(RIGHT,LOWER,MAIN,732);
        boolean edit=v.page()==Page.STATUS;
        if (v.page()==Page.PROFILE && v.other()!=null) {
            var c=v.other();
            heading(PLAYERS,switch(c.kind()) {
                case "requests" -> "Friend request";
                case "sent" -> "Sent request";
                default -> "Blocked player";
            },531,515);
            avatar(c.name(),null,993,720,93);
            center(c.name(),993,874,42,SEMIBOLD,m.text);
            switch(c.kind()) {
                case "requests" -> {
                    button("accept","Accept",LINK,584,992,264,84,true);
                    button("remove","Decline",CROSS,862,992,264,84,false);
                    button("block",confirm("block","Block"),BLOCKED,1140,992,261,84,false);
                }
                case "sent" -> button("remove","Cancel request",CROSS,764,992,458,83,false);
                case "blocked" -> button("unblock","Unblock",UNLINK,764,992,458,83,true);
            }
        } else if (v.page()==Page.ADD || edit) {
            heading(edit?SLIDERS:PERSON,edit?"Edit profile":"Add friend",531,515);
            if (edit) {
                m.label("Presence",585,633,28,SEMIBOLD,m.text);
                for (int i=0;i<STATUSES.size();i++) {
                    String s=STATUSES.get(i);
                    int x=586+i*206;
                    if (v.status().equals(s)) tint(x,689,192,74,18,50);
                    else m.box(x,689,192,74,18,m.tile());
                    hits.add(new Hit(x,689,192,74,"status:"+s));
                    dot(x+28,726,s,8);
                    m.label(s,x+50,726,23,MEDIUM,m.text);
                }
            } else {
                m.label("Find a friend",585,649,43,SEMIBOLD,m.text);
                m.label("Enter their exact Nova nickname.",585,720,28,REGULAR,m.secondary);
            }
            hits.add(field(v.page()));
            button("submit",edit?"Save changes":"Send request",edit?SLIDERS:SEND,585,950,edit?522:810,84,true);
            if (edit) button("logout","Sign out",UNLINK,1125,950,270,84,false);
        }
        button("back","Back",UNDO,1285,483,169,65,false);
        feedback(585,1114,812);
    }
    private String confirm(String cmd,String label) { return cmd.equals(v.confirm())?"Confirm":label; }
    private void chat() {
        var c=v.other();
        avatar(c.name(),null,603,93,52);
        text(c.name(),690,71,34,SEMIBOLD,0xffffff,372);
        dot(700,123,c.status(),9);
        text(c.status()+(c.note().isEmpty()?"":"   ·   "+c.note()),724,123,23,MEDIUM,0xf0f4ff,339);
        button("remove",confirm("remove","Remove"),UNLINK,1076,60,191,66,false);
        button("block",confirm("block","Block"),BLOCKED,1279,60,179,66,false);
        panel(RIGHT,CHAT_HEAD+GAP,MAIN,H-CHAT_HEAD-GAP);
        if (v.older()) button("older","Older",CLOCK,536,231,163,56,false);
        if (v.newer()) button("newer","Newer",REDO,713,231,172,56,false);
        if (v.messages().isEmpty()) {
            m.zone(933,496,140,114);
            CHAT.draw(g,993,553,78,accent);
            center("Start a conversation",993,649,30,SEMIBOLD,m.text);
        }
        var old=g.getClip();
        int top=v.older() || v.newer()?310:244;
        g.clipRect(530,top,926,1009-top);

        var bubbles=new ArrayList<Bubble>();
        int total=0;
        for (var msg:v.messages()) {
            var bubble=new Bubble(msg,g);
            bubbles.add(bubble);
            total+=bubble.h+19;
        }
        limit=Math.max(0,total-(1009-top));
        int bottom=1009+Math.min(v.scroll(),limit);
        for (int i=bubbles.size()-1;i>=0 && bottom>=top;i--) {
            var b=bubbles.get(i);
            int x=b.mine?1453-b.w:551,y=bottom-b.h;
            if (y<1009) {
                if (b.mine) tint(x,y,b.w,b.h,22,48);
                else m.box(x,y,b.w,b.h,22,m.tile());
                int cy=y+36;
                for (String line:b.lines) {
                    m.label(line,x+23,cy,26,b.font,m.text);
                    cy+=36;
                }
                m.label(b.time,x+23,cy+1,19,MEDIUM,m.secondary);
            }
            bottom=y-19;
        }
        g.setClip(old);
        feedback(551,1040,855);
        hits.add(field(v.page()));
        button("submit","Send",SEND,1298,1074,162,84,true);
    }

    private static final class Bubble {
        final List<String> lines=new ArrayList<>();
        final Font font;
        final int w,h;
        final boolean mine;
        final String time;
        Bubble(FriendsApi.Message msg,Graphics2D g) {
            mine=msg.mine();
            time=TIME.format(Instant.ofEpochSecond(msg.stamp()))+(mine?msg.read()?"  ·  Read":"  ·  Sent":"");
            font=font(REGULAR,msg.text(),26);
            var fm=g.getFontMetrics(font);
            int width=mine?155:75;
            StringBuilder line=new StringBuilder();
            for (String word:msg.text().split(" ")) {
                if (!line.isEmpty() && fm.stringWidth(line+" "+word)>675) { lines.add(line.toString()); line.setLength(0); }
                if (!line.isEmpty()) line.append(' ');
                for (int i=0;i<word.length();) {
                    int cp=word.codePointAt(i); i+=Character.charCount(cp);
                    if (fm.stringWidth(line.toString())+fm.charWidth(cp)>675) { lines.add(line.toString()); line.setLength(0); }
                    line.appendCodePoint(cp);
                }
            }
            lines.add(line.toString());
            for (String s:lines) width=Math.max(width,fm.stringWidth(s));
            w=width+46; h=lines.size()*36+65;
        }
    }
    static void input(BufferedImage image,Editor e) {
        Menu.render(image,FIELD_W,FIELD_H,e.style(),m->{
            int w=field(e.page()).w();
            m.box(0,0,w,FIELD_H,19,m.tile());
            var g=m.g;
            if (e.caret()>=0) {
                g.setColor(new Color(m.style.visibleAccent()));
                g.setStroke(new BasicStroke(2));
                g.drawRoundRect(2,2,w-4,FIELD_H-4,36,36);
            }
            boolean nickname=e.page()==Page.REGISTER || e.page()==Page.ADD;
            int inset=nickname?76:26;
            if (nickname) {
                m.zone(0,0,w,FIELD_H);
                NAMETAG.draw(g,38,FIELD_H/2,36,e.caret()>=0?m.style.visibleAccent():m.secondary);
            }
            String s=e.input();
            String hint=switch(e.page()) {
                case CHAT -> "Write a message";
                case STATUS -> "What are you up to?";
                default -> "Nickname";
            };
            Font face=font(REGULAR,s,27);
            var fm=g.getFontMetrics(face);
            int caret=fm.stringWidth(s.substring(0,e.caret()<0?s.length():e.caret()));
            int x=inset-Math.max(0,caret+inset+30-w);
            g.clipRect(inset-7,5,w-inset-12,FIELD_H-10);
            if (e.selected()) {
                g.setColor(new Color(0x54000000|m.style.visibleAccent()&0xffffff,true));
                g.fillRect(x,18,fm.stringWidth(s),48);
            }
            m.label(s.isEmpty()?hint:s,x,42,27,face,s.isEmpty()?m.muted:m.text);
            if (e.caret()>=0) m.box(x+caret-3,23,3,39,1,m.style.visibleAccent());
        });
    }
}
