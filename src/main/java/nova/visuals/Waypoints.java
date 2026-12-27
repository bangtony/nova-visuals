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
    private record Pending(Pin pin,BattleMarker mark,boolean everyone,long until) {}
    /** One place on the HUD with its texts, which only change together with the distance. */
    private static final class Label {
        final HudTag tag=new HudTag();
        final Pin pin;
        final BattleMarker mark;
        int meters=-1,language=-1;
        boolean live;
        String name="",far="";
        Label(Pin pin,BattleMarker mark) { this.pin=pin; this.mark=mark; }
        void write(int far) {
            boolean seen=mark==null || mark.live;
            if (language!=Lang.revision() || live!=seen) {
                language=Lang.revision();
                live=seen;
                meters=-1;
                name=mark==null?pin.name:mark.label();
                if (!seen && !mark.target.isEmpty()) name+=" · "+Lang.of("Last seen");
            }
            if (meters==far) return;
            meters=far;
            this.far=Lang.unit(far+" m");
        }
    }

    private static final Gson JSON=new Gson();
    private static final int LIMIT=30_000_000;
    /** So many places at once, the nearest ones. More would cover the view. */
    private static final int LABELS=32,SORT_TICKS=10;
    private static final long LIFE=30_000_000_000L;
    /** The buttons of a row. The third one edits a point of its own or saves somebody else's. */
    private static final int COPY=1,HIDE=2,EDIT=3,DELETE=4;

    private final boolean shared;
    private final Text name,coords;
    private final Choice kind,audience;
    private final List<Pin> saved=new ArrayList<>(),visible=new ArrayList<>();
    private List<Pin> listed=List.of();
    private final Map<Pin,BattleMarker> markers=new HashMap<>();
    private final Map<Pin,Long> expires=new HashMap<>();
    private final Set<String> muted=new HashSet<>();
    private List<Label> labels=List.of();
    private int age;
    private final HudSpace.Spot spot=new HudSpace.Spot();
    private Pin own,editing,confirm;
    private Pending pending;
    private Object level;
    private boolean onlineRoom,all,withdraw,offline;
    private String world="",room="";

    Waypoints(boolean shared) {
        super(shared?"shared_marks":"waypoints",shared?"Shared Markers":"Waypoints",shared?MenuIcon.MARKER:MenuIcon.WAYPOINT,
                shared?"Mark a player or block for 30 seconds":"Save, edit and find your places",
                "waypoints markers pins coordinates метки маркеры враг вейпоинты координаты");
        this.shared=shared;
        list=new RowList(3,shared?4:6);
        kind=shared?add(new Choice("kind",BattleMarker.TYPES,BattleMarker.ICONS,0)):null;
        audience=shared?add(new Choice("audience",names("Friends","All Nova users"),icons(MenuIcon.CHAT,MenuIcon.PLAYERS),0)):null;
        name=shared?null:add(new Text("name","Name",MenuIcon.PENCIL,"","Waypoint",20));
        coords=shared?null:add(new Text("coords","Coordinates",MenuIcon.MOVE,"","Empty: where you stand",40));
        if (shared) {
            add(new Action("At crosshair",MenuIcon.CROSSHAIR,MenuIcon.SEND,()->"Send marker",this::send));
            add(new Key("key","Mark target",com.mojang.blaze3d.platform.InputConstants.KEY_V));
        } else {
            add(new Action("Waypoint",MenuIcon.WAYPOINT,MenuIcon.CHECK,()->editing!=null?"Apply":"Save here",this::apply));
            add(new Key("key","Quick save",0));
        }
    }

    // ---- The world ----
    private void updateRoom() {
        var mc=Minecraft.getInstance();
        if (level==mc.level) return;
        level=mc.level;
        room="";
        clearSession();
        if (mc.level==null) return;
        var server=mc.getCurrentServer();
        var local=mc.getSingleplayerServer();
        boolean lan=server!=null && (server.isRealm() || server.isLan());
        onlineRoom=local==null && server!=null && !lan;
        String id;
        if (local!=null) id="local:"+local.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        else if (onlineRoom) id="server:"+server.ip.strip().toLowerCase(Locale.ROOT);
        else if (server!=null) id="other:"+server.ip;
        else return;
        room=UUID.nameUUIDFromBytes((id+"|"+mc.level.dimension()).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        world=(local!=null?local.getWorldData().getLevelName():server.ip)+" / "+mc.level.dimension().identifier().getPath();
        refresh();
    }
    /** After the saved places have changed. */
    private void refresh() {
        visible.clear();
        for (var pin:saved) if (room.equals(pin.room)) visible.add(pin);
        age=0;
    }

    void clearSession() {
        cancelEdit();
        confirm=own=null;
        all=withdraw=offline=false;
        markers.clear();
        muted.clear();
        pending=null;
        visible.clear();
        labels=List.of();
        age=0;
        expires.clear();
    }
    @Override void closed() {
        level=null;
        room="";
        clearSession();
    }
    @Override void switched() { if (shared && !effective()) clearSession(); }
    @Override void pressed(Key key) {
        if (shared) { send(); return; }
        updateRoom();
        var player=Minecraft.getInstance().player;
        if (player==null || room.isEmpty()) return;
        var pos=player.blockPosition();
        savePin(room,world,"",pos.getX(),pos.getY(),pos.getZ(),null);
    }
    private void notice(String text) { Helper.tell(title,text); }

    // ---- Places of the player ----
    private void cancelEdit() {
        if (editing==null) return;
        editing=null;
        name.value=coords.value="";
        revision++;
    }
    /** Saves the place of the two fields, or the changes to the one that is edited. */
    private void apply() {
        updateRoom();
        var player=Minecraft.getInstance().player;
        if (editing==null && (player==null || room.isEmpty())) { notice("Join a world"); return; }
        int[] at;
        if (coords.value.isBlank() && editing==null) {
            var pos=player.blockPosition();
            at=new int[]{pos.getX(),pos.getY(),pos.getZ()};
        } else at=numbers(coords.value);
        if (at==null) { notice("Enter X Y Z"); return; }
        var old=editing;
        if (savePin(old==null?room:old.room,old==null?world:old.world,name.value.strip(),at[0],at[1],at[2],old)) {
            editing=null;
            name.value=coords.value="";
            revision++;
        }
    }
    /** Three whole numbers inside the world, or null. */
    private static int[] numbers(String text) {
        var parts=text.strip().split("[,;\\s]+");
        if (parts.length!=3) return null;
        var found=new int[3];
        for (int i=0;i<3;i++) {
            try { found[i]=Integer.parseInt(parts[i]); }
            catch (NumberFormatException e) { return null; }
            if (found[i]>LIMIT || found[i]<-LIMIT) return null;
        }
        return found;
    }
    private boolean savePin(String id,String source,String label,int x,int y,int z,Pin old) {
        if (label.isBlank()) label=Lang.of("Waypoint")+" "+(saved.size()+1);
        for (var p:saved) if (p!=old && id.equals(p.room) && x==p.x && y==p.y && z==p.z) {
            notice("Position already saved");
            return false;
        }
        var pin=new Pin(id,label,x,y,z,source,old!=null && old.hidden);
        int at=old==null?-1:saved.indexOf(old);
        if (at<0) saved.addFirst(pin);
        else saved.set(at,pin);
        refresh();
        list.reveal((all?saved:visible).indexOf(pin));
        notice("Waypoint saved");
        HudSettings.save();
        return true;
    }

    // ---- Markers for others ----
    private void send() {
        updateRoom();
        var mc=Minecraft.getInstance();
        if (!effective()) { notice("Enable this module first"); return; }
        if (mc.player==null || room.isEmpty()) { notice("Join a multiplayer server"); return; }
        var mark=BattleMarker.aim(mc,kind.value);
        if (mark==null) { notice("Aim at a player or block"); return; }
        var friends=Friends.get();
        removeOwn();
        var pos=mark.position;
        own=new Pin(room,friends.known()?friends.name():mc.player.getGameProfile().name(),pos.getX(),pos.getY(),pos.getZ(),world,false);
        visible.addFirst(own);
        markers.put(own,mark);
        expires.put(own,System.nanoTime()+LIFE);
        age=0;
        withdraw=false;
        if (onlineRoom && friends.known() && !"Invisible".equals(friends.status())) {
            pending=new Pending(own,mark,audience.value==1,System.nanoTime()+LIFE/2);
            friends.refreshMarks();
        } else notice("Local marker");
    }
    private void removeOwn() {
        pending=null;
        if (own==null) return;
        visible.remove(own);
        markers.remove(own);
        expires.remove(own);
        own=null;
        age=0;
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
    void failed() { offline=true; }
    void receive(Map<String,?> fields,List<Signal> signals) {
        updateRoom();
        if (!effective() || !room.equals(fields.get("room"))) return;
        offline=signals==null;
        if (offline) return;
        if (fields.containsKey("signal")) notice(signals.stream().anyMatch(s->Friends.get().name().equals(s.owner))?"Marker sent":"Marker unavailable");
        var previous=new HashMap<>(markers);
        visible.clear();
        markers.clear();
        if (own!=null) {
            visible.add(own);
            markers.put(own,previous.get(own));
        }
        for (var s:signals) {
            if (s.owner==null || s.seconds<=0 || visible.size()>=LABELS || s.owner.equals(Friends.get().name())) continue;
            var p=new Pin(room,s.owner,s.x,s.y,s.z,world,false);
            var mark=previous.get(p);
            if (mark==null || mark.type!=s.kind || !mark.target.equals(s.target))
                mark=new BattleMarker(s.kind,s.target,s.nick,new net.minecraft.core.BlockPos(s.x,s.y,s.z));
            // The same person can only have one marker at a place.
            if (markers.put(p,mark)==null) visible.add(p);
            expires.put(p,System.nanoTime()+Math.min(LIFE,s.seconds*1_000_000_000L));
        }
        expires.keySet().retainAll(markers.keySet());
        age=0;
    }

    @Override void tick(Minecraft mc) {
        updateRoom();
        if (visible.isEmpty()) {
            labels=List.of();
            return;
        }
        if (shared) {
            long now=System.nanoTime();
            for (int i=visible.size()-1;i>=0;i--) {
                var p=visible.get(i);
                if (expires.get(p)<=now) {
                    visible.remove(i);
                    expires.remove(p);
                    markers.remove(p);
                    if (p==own) own=null;
                    age=0;
                } else if (!hidden(p)) markers.get(p).follow(mc);
            }
        }
        if (--age<0 && mc.player!=null) {
            age=SORT_TICKS;
            choose(mc.player);
        }
    }
    /** The nearest places that are not hidden. A label stays the same as long as its place does. */
    private void choose(net.minecraft.world.entity.Entity player) {
        var near=new ArrayList<Pin>(visible.size());
        for (var p:visible) if (!hidden(p)) near.add(p);
        if (near.size()>LABELS) {
            near.sort(Comparator.comparingDouble(p->player.distanceToSqr(p.x,p.y,p.z)));
            near.subList(LABELS,near.size()).clear();
        }
        var next=new ArrayList<Label>(near.size());
        for (var p:near) {
            var mark=markers.get(p);
            Label found=null;
            for (var old:labels) if (old.mark==mark && old.pin.equals(p)) { found=old; break; }
            next.add(found!=null?found:new Label(p,mark));
        }
        labels=next;
    }
    /** Whether anything of it is in the world now. */
    boolean shows() { return !labels.isEmpty() && effective(); }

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
        if (shared) return;
        p.setProperty("waypoints.list",JSON.toJson(saved));
        p.remove("waypoints.coords");
        if (editing!=null) p.remove("waypoints.name");
    }

    // ---- The window ----
    private boolean hidden(Pin p) { return shared?muted.contains(p.name):p.hidden; }
    /** A marker on a player goes with them. */
    private Pin position(Pin pin) {
        var mark=markers.get(pin);
        if (mark==null) return pin;
        var pos=mark.position;
        return new Pin(pin.room,pin.name,pos.getX(),pos.getY(),pos.getZ(),pin.world,false);
    }
    private String distance(Pin p) {
        var player=Minecraft.getInstance().player;
        if (player==null || !room.equals(p.room)) return null;
        return Lang.unit(Math.round(Math.sqrt(player.distanceToSqr(p.x,p.y,p.z)))+" m");
    }

    @Override RowList.View view() {
        updateRoom();
        listed=List.copyOf(all && !shared?saved:visible);
        var rows=new ArrayList<RowList.Row>(listed.size());
        var style=HudSettings.style();
        long now=System.nanoTime();
        for (var p:listed) {
            var mark=markers.get(p);
            var at=position(p);
            boolean pale=hidden(p);
            String far=distance(at),note=at.coords();
            if (shared) {
                int left=(int)Math.max(0,(expires.getOrDefault(p,now)-now)/1_000_000_000L);
                note=p.name+" · "+note+" · "+Helper.time(left);
            } else if (all) note+=" · "+(p.world!=null?p.world:Lang.of("Other world"));
            var tools=new ArrayList<RowList.Tool>(4);
            tools.add(new RowList.Tool(MenuIcon.COPY));
            tools.add(new RowList.Tool(pale?MenuIcon.EYE_OFF:MenuIcon.EYE));
            tools.add(new RowList.Tool(shared?MenuIcon.WAYPOINT:MenuIcon.PENCIL,p.equals(editing),false));
            if (!shared || p.equals(own)) tools.add(new RowList.Tool(p.equals(confirm)?MenuIcon.ALERT:MenuIcon.TRASH,false,p.equals(confirm)));
            rows.add(new RowList.Row(mark==null?icon:BattleMarker.ICONS[mark.type],mark==null?0:HudTag.accent(style,BattleMarker.COLORS[mark.type]),
                    mark==null?p.name:mark.label(),note,far,null,p.equals(editing),pale,tools));
        }
        if (shared) return new RowList.View(offline?Lang.of("Marker service unavailable"):world.isEmpty()?Lang.of("Join a multiplayer server"):world,
                null,null,false,rows,icon,Lang.of("No active markers"),Lang.of("Aim and press your marker key"));
        return new RowList.View(all?Lang.of("All worlds"):world.isEmpty()?Lang.of("Join a world"):world,
                MenuIcon.WORLD,Lang.of("All worlds"),all,rows,icon,Lang.of(all || saved.isEmpty()?"Save your first waypoint":"Nothing saved in this world"),
                Lang.of("Enter a name and save below"));
    }

    @Override void picked(int row,int tool) {
        updateRoom();
        if (row<0) {
            all=!all;
            confirm=null;
            return;
        }
        if (row>=listed.size()) return;
        var p=listed.get(row);
        if (!(shared?visible:saved).contains(p)) return;
        if (tool!=DELETE) confirm=null;
        // The row itself does what is needed most.
        switch (tool==0?shared?COPY:EDIT:tool) {
            case COPY -> {
                Minecraft.getInstance().keyboardHandler.setClipboard(position(p).coords());
                notice("Coordinates copied");
            }
            case HIDE -> {
                if (shared) {
                    if (!muted.add(p.name)) muted.remove(p.name);
                    age=0;
                    return;
                }
                var next=p.toggle();
                saved.set(saved.indexOf(p),next);
                if (p.equals(editing)) editing=next;
                refresh();
                HudSettings.save();
            }
            case EDIT -> {
                if (shared) {
                    var at=position(p);
                    Panels.LOCAL.updateRoom();
                    Panels.LOCAL.savePin(room,world,markers.get(p).label(),at.x,at.y,at.z,null);
                } else if (p.equals(editing)) cancelEdit();
                else {
                    editing=p;
                    name.value=p.name;
                    coords.value=p.coords();
                    revision++;
                }
            }
            case DELETE -> {
                if (shared) {
                    removeOwn();
                    withdraw=onlineRoom;
                    Friends.get().refreshMarks();
                } else if (!p.equals(confirm)) confirm=p;
                else {
                    confirm=null;
                    if (p.equals(editing)) cancelEdit();
                    saved.remove(p);
                    refresh();
                    HudSettings.save();
                }
            }
        }
    }

    // ---- The HUD ----
    @Override void render(GuiGraphicsExtractor g,DeltaTracker delta) {
        var mc=Minecraft.getInstance();
        if (labels.isEmpty() || mc.level!=level || mc.player==null || mc.gui.screen() instanceof NovaScreen
                || mc.gameRenderer.gameRenderState().guiRenderState.isHudHidden || !HudSpace.begin(g.guiWidth(),g.guiHeight())) return;
        var style=HudSettings.style();
        int ink=HudPaint.ink(style.light()),accent=HudTag.accent(style);
        float partial=delta.getGameTimeDeltaPartialTick(false);
        float scale=EnemyHud.unit(g.guiWidth(),g.guiHeight());
        for (int i=0;i<labels.size();i++) {
            var one=labels.get(i);
            var mark=one.mark;
            double x=one.pin.x+.5,y=one.pin.y+1,z=one.pin.z+.5;
            if (mark!=null) {
                var at=mark.at(partial);
                x=at.x;
                y=at.y;
                z=at.z;
            }
            if (!HudSpace.at(x,y,z,1.05f,spot) || !one.tag.follow(true)) continue;
            one.write((int)Math.round(spot.far));
            one.tag.draw(g,mark==null?icon:BattleMarker.ICONS[mark.type],one.name,one.far,
                    mark==null?accent:HudTag.accent(style,BattleMarker.COLORS[mark.type]),ink,spot.x,spot.y-HudTag.H*scale,scale,1,0);
        }
    }
}
