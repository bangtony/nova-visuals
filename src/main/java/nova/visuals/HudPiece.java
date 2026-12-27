package nova.visuals;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import nova.visuals.HudSettings.Dock;
import nova.visuals.TrackerDialog.Widget;

/**
 * A widget of the HUD as a rectangle, for everything that moves widgets: HudGuides and HudLinks. All places are middles in
 * pixels of the GUI, exactly where the widget is drawn at this moment. The id is saved in the settings.
 */
abstract class HudPiece {
    final String id,name;
    /** Its card while it flows together with another one. */
    final HudMerge.Body glass=new HudMerge.Body(this);

    private HudPiece(String id,String name) {
        this.id=id;
        this.name=name;
    }

    /** Whether there is something to see. */
    abstract boolean shown();
    abstract float wide(int w,int h);
    abstract float high(int w,int h);
    abstract float x(int w,int h);
    abstract float y(int w,int h);
    /** The settings of the widget get this place. */
    abstract void place(double x,double y,int w,int h);
    // A screen pin owns only its axis. The other coordinate stays a fraction of the screen.
    static final int LEFT=1,RIGHT=2,TOP=4,BOTTOM=8;
    int pins;
    boolean atTop() { return (pins&TOP)!=0; }

    final int edge(double middle,double half,double end,double unit,int low,int high) {
        if (middle<=half+unit*((pins&low)!=0?19:8)) return low;
        if (middle>=end-half-unit*((pins&high)!=0?19:8)) return high;
        return 0;
    }
    // Only a group root moves by hand. It can still have a link if its parent is hidden.
    final void unhook() { if (HudLinks.of(id)!=null) HudLinks.free(id); }

    /** The same by hand: it stays on the screen, and a stack can take hold of the edge. */
    void move(double x,double y,int w,int h) {
        float unit=EnemyHud.unit(w,h);
        int row=typing();
        unhook();
        pins=edge(x,wide(w,h)*.5,w,unit,LEFT,RIGHT)
                |edge(y,high(w,h)*.5,h-row-(row>0?17*unit:0),unit,TOP,BOTTOM);
        // Save the extreme itself. Even when the card resizes it will clamp flush to that edge.
        place((pins&LEFT)!=0?0:(pins&RIGHT)!=0?w:x,atTop()?0:(pins&BOTTOM)!=0?h:y,w,h);
    }

    /** The row in which one types. Nothing may stand on it while the chat is open. */
    private static int typing() { return Minecraft.getInstance().gui.screen() instanceof ChatScreen?16:0; }

    static final HudPiece MAP=new Card("minimap","Minimap",Widget.MINIMAP),INVENTORY=new Card("inventory","Inventory",Widget.INVENTORY),
            ENEMY=new Card("enemy","Enemy tracker",Widget.ENEMY),WATERMARK=new Card("watermark","Watermark",Widget.WATERMARK),
            MEDIA=new Card("media","Media Player",Widget.MEDIA),COOLDOWNS=new Card("cooldowns","Cooldowns",Widget.COOLDOWNS),ARMOR=new Stack("armor","Armor info",null),
            /** The first card of the notifications. They come and go, so nothing can hold on to them. */
            TOASTS=new Card("notifications","Notifications",Widget.NOTIFICATIONS);
    /** Without the potions, which can be many. */
    static final List<HudPiece> FIXED=List.of(MAP,INVENTORY,ARMOR,ENEMY,WATERMARK,MEDIA,COOLDOWNS,TOASTS);

    static HudPiece of(Widget widget) {
        return switch(widget) {
            case WATERMARK -> WATERMARK;
            case MEDIA -> MEDIA;
            case COOLDOWNS -> COOLDOWNS;
            case NOTIFICATIONS -> TOASTS;
            case MINIMAP -> MAP;
            case INVENTORY -> INVENTORY;
            default -> ENEMY;
        };
    }
    static HudPiece potions(String effect,PotionHud.Panel panel) { return new Stack(effect==null?"potions":"potion:"+effect,"Potions",panel); }

    /** Null when it does not exist or cannot be seen now. */
    static HudPiece shown(String id) {
        for (int i=0;i<FIXED.size();i++) if (FIXED.get(i).id.equals(id)) return FIXED.get(i).shown()?FIXED.get(i):null;
        if (!id.startsWith("potion")) return null;
        var panels=PotionHud.panels();
        for (int i=0;i<panels.size();i++) if (panels.get(i).piece.id.equals(id)) return panels.get(i).piece;
        return null;
    }

    /** A card with one place for its middle. */
    private static final class Card extends HudPiece {
        private final Widget widget;
        Card(String id,String name,Widget widget) {
            super(id,name);
            this.widget=widget;
        }
        @Override boolean shown() {
            return switch(widget) {
                case WATERMARK -> WatermarkHud.enabled;
                case MEDIA -> MediaHud.present();
                case COOLDOWNS -> Panels.COOLDOWNS.present();
                case NOTIFICATIONS -> NotificationsHud.enabled || NotificationsHud.visible();
                case MINIMAP -> Minimap.effective();
                case INVENTORY -> HudSettings.inventory() && InventoryHud.hasItems();
                default -> HudSettings.enabled() && !TargetCard.anchored;
            };
        }
        private float unit(int w,int h) { return widget==Widget.MINIMAP?Minimap.unit(w,h):EnemyHud.unit(w,h); }
        private float scale(int w,int h) {
            int size=switch(widget) {
                case WATERMARK -> WatermarkHud.size;
                case MEDIA -> MediaHud.size;
                case COOLDOWNS -> Panels.COOLDOWNS.size.value;
                case NOTIFICATIONS -> NotificationsHud.values[2];
                case MINIMAP -> Minimap.size;
                case INVENTORY -> HudSettings.inventoryScale();
                default -> HudSettings.scale();
            };
            return unit(w,h)*size/100f;
        }
        private float body() {
            return switch(widget) {
                case WATERMARK,COOLDOWNS -> WatermarkHud.H;
                case MEDIA -> MediaHud.exactHeight();
                case NOTIFICATIONS -> NotificationsHud.CARD_H;
                case MINIMAP -> Minimap.H;
                case INVENTORY -> InventoryHud.H;
                default -> EnemyHud.HEIGHT;
            };
        }
        /** The tab of the enemy tracker stands above its card. */
        private float tab() { return widget==Widget.ENEMY?EnemyHud.tab():0; }
        @Override float wide(int w,int h) {
            return scale(w,h)*switch(widget) {
                case WATERMARK -> WatermarkHud.panelWidth();
                case MEDIA -> MediaHud.exactWidth();
                case COOLDOWNS -> Panels.COOLDOWNS.panelWidth();
                case NOTIFICATIONS -> NotificationsHud.CARD_W;
                case MINIMAP -> Minimap.W;
                case INVENTORY -> InventoryHud.W;
                default -> EnemyHud.WIDTH;
            };
        }
        @Override float high(int w,int h) { return scale(w,h)*(body()+tab()); }
        @Override float x(int w,int h) {
            return switch(widget) {
                case WATERMARK -> WatermarkHud.centerX(w,h);
                case MEDIA -> MediaHud.centerX(w,h);
                case COOLDOWNS -> Panels.COOLDOWNS.centerX(w,h);
                case NOTIFICATIONS -> NotificationsHud.centerX(w,h);
                case MINIMAP -> Minimap.centerX(w,h);
                case INVENTORY -> InventoryHud.centerX(w,h);
                default -> EnemyHud.centerX(w,h);
            };
        }
        @Override float y(int w,int h) {
            float s=scale(w,h),y=switch(widget) {
                case WATERMARK -> WatermarkHud.centerY(w,h);
                case MEDIA -> MediaHud.centerY(w,h);
                case COOLDOWNS -> Panels.COOLDOWNS.centerY(w,h);
                case NOTIFICATIONS -> NotificationsHud.centerY(w,h);
                case MINIMAP -> Minimap.centerY(w,h);
                case INVENTORY -> InventoryHud.centerY(w,h);
                default -> EnemyHud.centerY(w,h);
            };
            // As TrackerLayout.chatOffset.
            int typing=typing();
            if (typing>0) y=Math.min(y,h-typing-body()*.5f*s-17*unit(w,h));
            return y-tab()*.5f*s;
        }
        @Override void place(double x,double y,int w,int h) {
            x/=w;
            y=atTop()?0:(pins&BOTTOM)!=0?1:(y+tab()*.5*scale(w,h))/h;
            switch(widget) {
                case WATERMARK -> WatermarkHud.position(x,y);
                case MEDIA -> MediaHud.position(x,y,w,h);
                case COOLDOWNS -> Panels.COOLDOWNS.position(x,y);
                case NOTIFICATIONS -> NotificationsHud.position(x,y);
                case MINIMAP -> Minimap.position(x,y);
                case INVENTORY -> HudSettings.inventoryPosition(x,y);
                default -> HudSettings.position(x,y);
            }
        }
    }

    /** The armor or a stack of potions. Without a panel it is the armor. */
    private static final class Stack extends HudPiece {
        private final PotionHud.Panel panel;
        Stack(String id,String name,PotionHud.Panel panel) {
            super(id,name);
            this.panel=panel;
        }
        private int count() { return panel==null?ArmorHud.equipped():panel.rows.size(); }
        private float scale(int w,int h) { return panel==null?ArmorHud.scale(w,h):panel.scale(w,h,typing()); }
        private Dock dock() { return panel==null?HudSettings.armorDock():panel.dock; }
        @Override boolean shown() { return panel==null?HudSettings.armor() && count()>0:PotionHud.enabled && count()>0; }
        @Override float wide(int w,int h) { return ArmorHud.W*scale(w,h); }
        @Override float high(int w,int h) { return ArmorHud.height(count())*scale(w,h); }
        @Override float x(int w,int h) {
            float s=scale(w,h);
            return panel==null?ArmorHud.center(w,s):ArmorHud.center(w,s,panel.x);
        }
        @Override float y(int w,int h) {
            float s=scale(w,h);
            int count=count();
            return s*ArmorHud.height(count)*.5f+(panel==null?ArmorHud.top(h,s,typing(),count):ArmorHud.top(h,s,typing(),count,panel.y,panel.dock));
        }
        @Override void place(double x,double y,int w,int h) { set(x/w,y/h,Dock.FREE); }
        private void set(double x,double y,Dock dock) {
            if (panel==null) {
                HudSettings.armorX(x);
                HudSettings.armorY(y);
                HudSettings.armorDock(dock);
            } else {
                panel.x=Math.clamp(x,0,1);
                panel.y=Math.clamp(y,0,1);
                panel.dock=dock;
            }
        }
        @Override void move(double x,double y,int w,int h) {
            unhook();
            float half=high(w,h)*.5f,unit=EnemyHud.unit(w,h),bottom=Math.max(0,h-typing()-2*half);
            double raw=y-half;
            // A wider release zone avoids rapidly toggling while following an edge.
            Dock before=dock(),dock=raw<=(before==Dock.TOP?32:12)*unit?Dock.TOP:bottom-raw<=(before==Dock.BOTTOM?32:12)*unit?Dock.BOTTOM:Dock.FREE;
            double middle=(Math.clamp(raw,0,bottom)+half)/h;
            int side=edge(x,wide(w,h)*.5,w,unit,LEFT,RIGHT);
            set(side==LEFT?0:side==RIGHT?1:x/w,middle,dock);
        }
    }
}
