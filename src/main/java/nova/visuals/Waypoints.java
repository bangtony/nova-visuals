package nova.visuals;

import com.google.gson.Gson;
import java.util.*;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.level.storage.LevelResource;

/** Personal pins stay in HUD settings. Only an explicit ping can transmit coordinates. */
final class Waypoints extends Panel {
    record Signal(String owner,int x,int y,int z,int seconds,int kind,String target,String nick) {}
    private record Pin(String room,String name,int x,int y,int z,String world,boolean hidden) {
        String coords() { return x+" "+y+" "+z; }
        Pin toggle() { return new Pin(room,name,x,y,z,world,!hidden); }
    }
    private static final int ROWS=8, TOP=56, STEP=62, FOOT=TOP+STEP*ROWS;
    private static final int FILTER=10,PREV=11,NEXT=12,COPY=13,HIDE=14,EDIT=15,DELETE=16;
    private final Map<Pin,BattleMarker> markers=new HashMap<>();
    private final Choice kind;
    private Pin own;
    private boolean onlineRoom;

    @Override int stageHeight() { return FOOT+60; }
    private Pin selected,editing,confirm;
    private int page;
    private boolean all,withdraw;
    private String world="";
    private long statusUntil;
    private final Text coords;
    private final Set<String> muted=new HashSet<>();
    private record Pending(Pin pin,BattleMarker mark,boolean everyone,long until) {}
    private static final Gson JSON=new Gson();
    private final boolean shared;
    private final Text name;
    private final Choice audience;
    private final List<Pin> saved=new ArrayList<>();
    private final List<Pin> visible=new ArrayList<>();
    private final Map<Pin,HudTag> tags=new HashMap<>();
    private final Map<Pin,Long> expires=new HashMap<>();
    private final HudSpace.Spot spot=new HudSpace.Spot();
    private final Quads pen=new Quads();
    private Pending pending;
    private Object level;
    private String room="";
    private String status="";

    Waypoints(boolean shared) {
        super(shared?"shared_marks":"waypoints",shared?"Shared markers":"Waypoints",
                shared?MenuIcon.TARGET:MenuIcon.PIN,
                shared?"Mark a player or block for 30 seconds":"Save, edit and find your places",
                "waypoints markers pins coordinates метки маркеры враг вейпоинты координаты");
        this.shared=shared;
        kind=shared?add(new Choice("kind",BattleMarker.TYPES,BattleMarker.ICONS,0)):null;
        audience=shared?add(new Choice("audience",new String[]{"Friends","All Nova users"},
                new MenuIcon[]{MenuIcon.CHAT,MenuIcon.PLAYERS},0)):null;
        name=shared?null:add(new Text("name","Name",MenuIcon.PIN,"","Waypoint",20));
        coords=shared?null:add(new Text("coords","Coordinates",MenuIcon.TARGET,"","Blank = here",40));
        String action=shared?"Send marker":"Save here";
        add(new Action(shared?"At crosshair":"Waypoints",icon,icon,
                ()->shared?action:editing!=null?"Apply":"Save",this::place));
        add(new Key("key",shared?"Mark target":action,shared?com.mojang.blaze3d.platform.InputConstants.KEY_V:0));
    }

    private void updateRoom() {
        var mc=Minecraft.getInstance();
        if (level==mc.level) return;
        level=mc.level;
        room="";
        clearSession();
        if (mc.level==null) return;
        var server=mc.getCurrentServer();
        var local=mc.getSingleplayerServer();
        String id;
        onlineRoom=local==null && server!=null && !server.isRealm() && !server.isLan();
        if (local!=null) id="local:"+local.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        else if (server!=null && !server.isRealm() && !server.isLan()) id="server:"+server.ip.strip().toLowerCase(Locale.ROOT);
        else if (server!=null) id="other:"+server.ip;
        else return;
        room=UUID.nameUUIDFromBytes((id+"|"+mc.level.dimension()).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        world=(local!=null?local.getWorldData().getLevelName():server.ip)+" / "+mc.level.dimension().identifier().getPath();
        for (var pin:saved) if (room.equals(pin.room)) visible.add(pin);
    }

    private List<Pin> list() { return all && !shared?saved:visible; }

    private void cancelEdit() {
        if (editing==null) return;
        editing=null;
        name.value=coords.value="";
        revision++;
    }

    private void select(Pin p) {
        cancelEdit();
        selected=p;
        confirm=null;
        status="";
        if (p!=null) page=Math.max(0,list().indexOf(p)/ROWS);
    }

    private void syncSelection() {
        var items=list();
        page=Math.clamp(page,0,Math.max(0,(items.size()-1)/ROWS));
        if (selected==null || items.indexOf(selected)<page*ROWS || items.indexOf(selected)>=(page+1)*ROWS) {
            selected=items.isEmpty()?null:items.get(page*ROWS);
            confirm=null;
        }
    }

    void clearSession() {
        cancelEdit();
        selected=confirm=null;
        all=withdraw=false;
        page=0;
        markers.clear();
        own=null;
        muted.clear();
        pending=null;
        visible.clear();
        tags.clear();
        expires.clear();
        status="";
    }

    @Override void closed() {
        level=null;
        room="";
        clearSession();
    }

    @Override void switched() { if (shared && !effective()) clearSession(); }
    @Override void pressed(Key key) {
        if (shared) { place(); return; }
        updateRoom();
        var player=Minecraft.getInstance().player;
        if (player!=null && !room.isEmpty()) {
            var pos=player.blockPosition();
            savePin(room,world,"",pos.getX(),pos.getY(),pos.getZ(),null);
        }
    }
    private void notice(String text) {
        status=text;
        statusUntil=System.nanoTime()+3_000_000_000L;
        NotificationsHud.info(Lang.of(title),Lang.of(text));
    }
    private void place() {
        updateRoom();
        var player=Minecraft.getInstance().player;
        if (shared && !effective()) { notice("Enable this module first"); return; }
        if (editing==null && (player==null || room.isEmpty())) { notice(shared?"Join a multiplayer server":"Join a world"); return; }
        if (shared) {
            var mark=BattleMarker.aim(Minecraft.getInstance(),kind.value);
            if (mark==null) { notice("Aim at a player or block"); return; }
            var friends=Friends.get();
            boolean send=onlineRoom && friends.known() && !"Invisible".equals(friends.status());
            var pos=mark.position;
            removeOwn();
            own=new Pin(room,friends.known()?friends.name():player.getGameProfile().name(),
                    pos.getX(),pos.getY(),pos.getZ(),world,false);
            visible.addFirst(own);
            markers.put(own,mark);
            expires.put(own,System.nanoTime()+30_000_000_000L);
            select(own);
            withdraw=false;
            if (send) {
                pending=new Pending(own,mark,audience.value==1,System.nanoTime()+15_000_000_000L);
                friends.refreshMarks();
                notice("Sending marker");
            } else notice("Local marker");
        } else {
            int x,y,z;
            if (coords.value.isBlank() && editing==null) {
                var pos=player.blockPosition();
                x=pos.getX(); y=pos.getY(); z=pos.getZ();
            } else {
                var parts=coords.value.strip().split("[,;\\s]+");
                try {
                    if (parts.length!=3) throw new NumberFormatException();
                    x=Integer.parseInt(parts[0]);
                    y=Integer.parseInt(parts[1]);
                    z=Integer.parseInt(parts[2]);
                    if (Math.abs((long)x)>30000000 || Math.abs((long)y)>30000000 || Math.abs((long)z)>30000000)
                        throw new NumberFormatException();
                } catch (NumberFormatException e) { notice("Enter X Y Z"); return; }
            }
            if (savePin(editing==null?room:editing.room,editing==null?world:editing.world,
                    name.value.strip(),x,y,z,editing)) {
                name.value=coords.value="";
                revision++;
            }
        }
    }

    private boolean savePin(String id,String source,String label,int x,int y,int z,Pin old) {
        if (label.isBlank()) label=Lang.of("Waypoint")+" "+(saved.size()+1);
        for (var p:saved) if (p!=old && id.equals(p.room) && x==p.x && y==p.y && z==p.z) {
            notice("Position already saved");
            return false;
        }
        var pin=new Pin(id,label,x,y,z,source,old!=null && old.hidden);
        if (old==null) saved.addFirst(pin);
        else saved.set(saved.indexOf(old),pin);
        visible.clear();
        for (var p:saved) if (room.equals(p.room)) visible.add(p);
        if (old!=null) tags.remove(old);
        select(pin);
        notice("Waypoint saved");
        HudSettings.save();
        return true;
    }

    private void removeOwn() {
        pending=null;
        if (own==null) return;
        visible.remove(own);
        markers.remove(own);
        tags.remove(own);
        expires.remove(own);
        own=null;
    }

    private Pin position(Pin pin) {
        var mark=markers.get(pin);
        if (mark==null) return pin;
        var pos=mark.position;
        return new Pin(pin.room,pin.name,pos.getX(),pos.getY(),pos.getZ(),pin.world,false);
    }

    HashMap<String,Object> fields(String op) {
        var result=new HashMap<String,Object>();
        result.put("op",op);
        if (!effective()) return result;
        updateRoom();
        if (room.isEmpty() || !onlineRoom) return result;
        result.put("room",room);
        if (withdraw) {
            result.put("withdraw",true);
            withdraw=false;
        }
        if (pending!=null) {
            var p=pending.pin;
            if (System.nanoTime()<pending.until)
                result.put("signal",Map.of("x",p.x,"y",p.y,"z",p.z,"everyone",pending.everyone,
                        "kind",pending.mark.type,"target",pending.mark.target,"nick",pending.mark.nick));
            else failed();
            pending=null;
        }
        return result;
    }

    void failed() { status="Marker service unavailable"; }

    void receive(Map<String,?> fields,List<Signal> signals) {
        updateRoom();
        if (!effective() || !room.equals(fields.get("room"))) return;
        if (signals==null) { status="Marker service unavailable"; return; }
        if (fields.containsKey("signal")) notice(signals.stream().anyMatch(s->Friends.get().name().equals(s.owner))?"Marker sent":"Marker unavailable");
        else if (status.equals("Marker service unavailable")) status="";
        var previous=new HashMap<>(markers);
        visible.clear();
        markers.clear();
        if (own!=null) {
            visible.add(own);
            markers.put(own,previous.get(own));
        }
        for (var s:signals) {
            if (s.owner==null || s.seconds<=0 || visible.size()>=32 || s.owner.equals(Friends.get().name())) continue;
            var p=new Pin(room,s.owner,s.x,s.y,s.z,world,false);
            var mark=previous.get(p);
            if (mark==null || mark.type!=s.kind || !mark.target.equals(s.target))
                mark=new BattleMarker(s.kind,s.target,s.nick,new net.minecraft.core.BlockPos(s.x,s.y,s.z));
            visible.add(p);
            markers.put(p,mark);
            expires.put(p,System.nanoTime()+Math.min(30,s.seconds)*1_000_000_000L);
        }
        expires.keySet().retainAll(markers.keySet());
        tags.keySet().retainAll(markers.keySet());
    }

    @Override void tick(Minecraft mc) {
        updateRoom();
        if (!shared || visible.isEmpty()) return;
        long now=System.nanoTime();
        for (int i=visible.size()-1;i>=0;i--) {
            var p=visible.get(i);
            if (expires.get(p)<=now) {
                visible.remove(i);
                expires.remove(p);
                markers.remove(p);
                tags.remove(p);
                if (p==own) own=null;
            } else if (!hidden(p)) markers.get(p).follow(mc);
        }
    }
    @Override void loaded(Properties p) {
        saved.clear();
        closed();
        if (shared) { audience.value=0; return; }
        coords.value="";
        try {
            var pins=JSON.fromJson(p.getProperty("waypoints.list","[]"),Pin[].class);
            if (pins!=null) for (var pin:pins) if (pin!=null && pin.room!=null && pin.name!=null) saved.add(pin);
        } catch (com.google.gson.JsonParseException ignored) {}
    }
    @Override void saved(Properties p) {
        if (!shared) {
            p.setProperty("waypoints.list",JSON.toJson(saved));
            p.remove("waypoints.coords");
            if (editing!=null) p.remove("waypoints.name");
        }
    }

    private boolean hidden(Pin p) { return shared?muted.contains(p.name):p.hidden; }
    private boolean mine() { return shared && selected!=null && selected.equals(own); }
    private String source(Pin p) {
        return p.world!=null?p.world:room.equals(p.room)?world:Lang.of("Other world");
    }
    private String distance(Pin p) {
        var player=Minecraft.getInstance().player;
        if (player==null || !room.equals(p.room)) return "";
        double x=p.x-player.getX(), y=p.y-player.getY(), z=p.z-player.getZ();
        return Math.round(Math.sqrt(x*x+y*y+z*z))+(Lang.cyrillic()?" м":" m");
    }

    @Override int stageHit(double x,double y) {
        y-=Menu.STAGE_Y;
        if (x<44 || x>716 || y<0 || y>stageHeight()) return -1;
        if (y<TOP) {
            if (x<215 && !shared) return FILTER;
            if (x>=542 && x<592 && page>0) return PREV;
            if (x>=666 && (page+1)*ROWS<list().size()) return NEXT;
        } else if (y<FOOT) {
            int row=(int)((y-TOP)/STEP);
            if (page*ROWS+row<list().size()) return row;
        } else if (selected!=null) {
            int col=(int)(x-44)/168;
            if (col<4 && (!shared || col!=3 || mine())) return COPY+col;
        }
        return -1;
    }

    @Override void stageClick(int i) {
        updateRoom();
        var items=list();
        if (i<ROWS) {
            int n=page*ROWS+i;
            if (n<items.size()) select(items.get(n));
            return;
        }
        if (i<=NEXT) {
            select(null);
            if (i==FILTER) { all=!all; page=0; }
            else page+=i==PREV?-1:1;
            syncSelection();
            return;
        }
        var p=selected;
        if (p==null || !items.contains(p)) return;
        if (i!=DELETE) confirm=null;
        if (i==COPY) {
            Minecraft.getInstance().keyboardHandler.setClipboard(position(p).coords());
            notice("Coordinates copied");
        } else if (i==HIDE) {
            if (shared) {
                if (!muted.add(p.name)) muted.remove(p.name);
            } else {
                var replacement=p.toggle();
                saved.set(saved.indexOf(p),replacement);
                if (visible.contains(p)) visible.set(visible.indexOf(p),replacement);
                tags.remove(p);
                if (editing==p) editing=replacement;
                selected=replacement;
                HudSettings.save();
            }
        } else if (i==EDIT && shared) {
            Panels.LOCAL.updateRoom();
            var current=position(p);
            boolean added=Panels.LOCAL.savePin(room,world,markers.get(p).label(),current.x,current.y,current.z,null);
            status=added?"Waypoint saved":"Position already saved";
            statusUntil=System.nanoTime()+3_000_000_000L;
        } else if (i==EDIT) {
            if (editing!=null) cancelEdit();
            else {
                editing=p;
                name.value=p.name;
                coords.value=p.coords();
                revision++;
            }
        } else if (i==DELETE && shared && mine()) {
            removeOwn();
            select(null);
            withdraw=onlineRoom;
            Friends.get().refreshMarks();
        } else if (i==DELETE && !shared) {
            if (confirm!=p) { confirm=p; return; }
            saved.remove(p);
            visible.remove(p);
            tags.remove(p);
            select(null);
            syncSelection();
            HudSettings.save();
        }
    }

    private void text(String label,int x,int y,int width,int size,int color) {
        if (HudText.width(label,size)>width) {
            int n=label.length();
            while (n>0 && HudText.width(label.substring(0,n)+"…",size)>width) n--;
            label=label.substring(0,n)+"…";
        }
        HudText.put(pen,label,x,Menu.STAGE_Y+y,size,color);
    }

    private void button(String label,int x,int y,int w,int bg,int fg) {
        HudText.bar(pen,x,x+w,Menu.STAGE_Y+y,44,bg);
        int start=x+Math.max(4,(w-(int)HudText.width(label,20))/2);
        text(label,start,y,w-8,20,fg);
    }

    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        if (opacity<.01 || !HudText.ready()) return;
        updateRoom();
        syncSelection();
        var items=list();
        pen.clear();
        int ink=Quads.fade(HudPaint.ink(style.light()),1),accent=Quads.fade(HudTag.accent(style),1);
        int mutedInk=Quads.fade(HudPaint.dim(style.light()),1);
        int bg=Quads.fade(HudTag.accent(style),.16),neutral=Quads.fade(HudPaint.ink(style.light()),.075);
        if (!status.equals("Marker service unavailable") && System.nanoTime()>statusUntil) status="";
        button(Lang.of(shared?"Shared markers":all?"All worlds":"Here"),44,29,170,bg,accent);
        String heading=!status.isEmpty()?Lang.of(status):selected!=null?source(selected):world;
        text(heading,228,29,306,18,mutedInk);
        int total=Math.max(1,(items.size()+ROWS-1)/ROWS);
        button("<",542,29,50,neutral,page>0?accent:mutedInk);
        text((page+1)+"/"+total,603,29,60,18,ink);
        button(">",666,29,50,neutral,page+1<total?accent:mutedInk);
        if (items.isEmpty()) {
            text(Lang.of(shared?"No active markers":all?"Save your first waypoint":"No points here"),66,258,630,21,ink);
            text(Lang.of(shared?"Aim and press your marker key":"Enter a name and save below"),66,302,630,19,mutedInk);
        }
        for (int i=0;i<ROWS && page*ROWS+i<items.size();i++) {
            var p=items.get(page*ROWS+i);
            var current=position(p);
            var mark=markers.get(p);
            int y=TOP+STEP*i+STEP/2;
            boolean active=p.equals(selected);
            HudText.bar(pen,44,716,Menu.STAGE_Y+y,56,active?bg:neutral);
            int color=mark==null?accent:Quads.fade(HudTag.accent(style,BattleMarker.COLORS[mark.type]),1);
            HudText.bar(pen,60,70,Menu.STAGE_Y+y,10,hidden(p)?mutedInk:color);
            text(mark==null?p.name:mark.label(),84,y-10,352,21,hidden(p)?mutedInk:mark!=null || active?color:ink);
            text(current.coords(),84,y+13,348,17,mutedInk);
            if (shared) text(p.name,440,y+13,176,16,mutedInk);
            else if (all) text(source(p),440,y+13,242,16,mutedInk);
            text(distance(current),440,y-10,144,19,ink);
            if (shared) text(Math.max(0,(expires.get(p)-System.nanoTime())/1_000_000_000L)+" s",632,y,65,19,color);
            else text(hidden(p)?"OFF":"ON",630,y-10,60,18,hidden(p)?mutedInk:accent);
        }
        if (selected!=null) {
            button(Lang.of("Copy"),44,FOOT+28,162,neutral,ink);
            button(Lang.of(hidden(selected)?"Show":"Hide"),212,FOOT+28,162,neutral,ink);
            button(Lang.of(shared?"Save":editing==null?"Edit":"Cancel"),380,FOOT+28,162,bg,accent);
            if (!shared || mine()) button(Lang.of(shared?"Withdraw":confirm==selected?"Confirm":"Delete"),
                    548,FOOT+28,162,neutral,Quads.fade(HudPaint.warning(style.light()),1));
        }
        HudText.draw(g,pen.shape(),32,Menu.STAGE_Y,MiniWorld.W,stageHeight(),opacity);
    }
    @Override void render(GuiGraphicsExtractor g,DeltaTracker delta) {
        var mc=Minecraft.getInstance();
        if (visible.isEmpty() || mc.level!=level || mc.player==null || mc.gui.screen() instanceof NovaScreen
                || mc.gameRenderer.gameRenderState().guiRenderState.isHudHidden || !HudSpace.begin(g.guiWidth(),g.guiHeight())) return;
        var style=HudSettings.style();
        float scale=EnemyHud.unit(g.guiWidth(),g.guiHeight());
        for (var p:visible) {
            if (hidden(p)) continue;
            var mark=markers.get(p);
            double x=mark==null?p.x+.5:mark.x(), y=mark==null?p.y+1.:mark.y(), z=mark==null?p.z+.5:mark.z();
            if (!HudSpace.at(x,y,z,1.05f,spot)) continue;
            var tag=tags.computeIfAbsent(p,k->new HudTag());
            String label=mark==null?p.name:mark.label();
            if (mark!=null && !mark.target.isEmpty() && !mark.live) label+=" · "+Lang.of("Last seen");
            int color=mark==null?HudTag.accent(style):HudTag.accent(style,BattleMarker.COLORS[mark.type]);
            if (tag.follow(true)) tag.draw(g,mark==null?icon:BattleMarker.ICONS[mark.type],label,
                    Math.round(spot.far)+(Lang.cyrillic()?" м":" m"),color,HudPaint.ink(style.light()),
                    spot.x,spot.y-HudTag.H*scale,scale,1,0);
        }
    }
}
