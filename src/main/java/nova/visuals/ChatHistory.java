package nova.visuals;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** Local search over vanilla's displayed messages. No command suggestions or network input. */
final class ChatHistory extends Screen {
    private final ChatScreen parent;
    private record Row(String text,String time,int count,List<FormattedCharSequence> lines) {}
    private final List<Row> rows=new ArrayList<>();
    private EditBox query;
    private int left,right,top,bottom,scroll,total,selected=-1;
    private long copied;
    private GuiMessage.Line newest,oldest;
    private int size;

    ChatHistory(ChatScreen parent) {
        super(Component.literal(Lang.of("Search chat")));
        this.parent=parent;
    }

    @Override protected void init() {
        int w=Math.min(440,width-24);
        left=(width-w)/2;
        right=left+w;
        top=Math.max(8,(height-298)/2);
        bottom=height-top;
        String old=query==null?"":query.getValue();
        query=addRenderableWidget(new EditBox(font,left+15,top+30,w-30,15,title));
        query.setBordered(false);
        query.setTextColor(0xffffffff);
        query.setMaxLength(128);
        query.setHint(title);
        query.setValue(old);
        query.setResponder(value->{ scroll=0; refresh(); });
        refresh();
    }
    @Override protected void setInitialFocus() { setInitialFocus(query); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.gui.setScreen(parent); }

    private void refresh() {
        rows.clear();
        selected=-1;
        total=0;
        var lines=ChatEnhancer.lines(minecraft.gui.hud.getChat());
        size=lines.size();
        newest=size==0?null:lines.getFirst();
        oldest=size==0?null:lines.getLast();
        String needle=query.getValue().strip().toLowerCase(Locale.ROOT);
        GuiMessage last=null;
        String previous=null;
        for (var line:lines) {
            var msg=line.parent();
            if (msg==last) continue;
            last=msg;
            String text=ChatEnhancer.masked(msg).getString();
            if (!needle.isEmpty() && !text.toLowerCase(Locale.ROOT).contains(needle)) { previous=null; continue; }
            if (text.equals(previous)) {
                var old=rows.removeLast();
                rows.add(new Row(text,old.time,old.count+1,old.lines));
                continue;
            }
            previous=text;
            var row=new Row(text,Panels.CHAT_ENHANCER.time(msg),1,font.split(Component.literal(text),Math.max(32,right-left-95)));
            rows.add(row);
            total+=height(row);
        }
        scroll=Math.min(scroll,limit());
    }
    private int height(Row row) { return Math.max(1,row.lines.size())*11+11; }
    private int limit() { return Math.max(0,total-(bottom-top-74)); }
    @Override public void tick() {
        var lines=ChatEnhancer.lines(minecraft.gui.hud.getChat());
        if (lines.size()!=size || size>0 && (newest!=lines.getFirst() || oldest!=lines.getLast())) refresh();
    }
    private int hit(double x,double y) {
        if (x<left+8 || x>=right-8 || y<top+51 || y>=bottom-23) return -1;
        double offset=y-(top+51)+scroll;
        for (int i=0;i<rows.size();i++) if ((offset-=height(rows.get(i)))<0) return i;
        return -1;
    }
    private void copy(int index) {
        if (index<0 || !Panels.CHAT_ENHANCER.copyEnabled()) return;
        minecraft.keyboardHandler.setClipboard(rows.get(index).text);
        selected=index;
        copied=System.nanoTime()+1_300_000_000L;
    }
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice) {
        int i=hit(e.x(),e.y());
        if (i>=0 && (e.button()==InputConstants.MOUSE_BUTTON_LEFT || e.button()==InputConstants.MOUSE_BUTTON_RIGHT)) {
            copy(i);
            return true;
        }
        return super.mouseClicked(e,twice);
    }
    @Override public boolean mouseScrolled(double x,double y,double dx,double dy) {
        scroll=Math.clamp(scroll-(int)Math.round(dy*28),0,limit());
        return true;
    }
    @Override public boolean keyPressed(KeyEvent key) {
        switch (key.key()) {
            case InputConstants.KEY_RETURN,InputConstants.KEY_NUMPADENTER -> { if (!rows.isEmpty()) copy(0); }
            case InputConstants.KEY_PAGEUP -> scroll=Math.max(0,scroll-(bottom-top-74));
            case InputConstants.KEY_PAGEDOWN -> scroll=Math.min(limit(),scroll+bottom-top-74);
            default -> { return super.keyPressed(key); }
        }
        return true;
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float delta) {
        var panel=Panels.CHAT_ENHANCER;
        var style=HudSettings.style();
        boolean glass=panel.glassEnabled(),light=!glass && style.light();
        int ink=light?0xff23242a:0xffffffff,quiet=light?0xff565c68:0xffb6b8c4;
        int accent=glass?ChatGlass.accent():style.visibleAccent()&0xffffff;
        int hover=hit(mx,my);
        if (glass) {
            ChatGlass.sheet(g,left,top,right-left,bottom-top,panel.radius(),1);
            TrackerGlass.tile(g.pose(),left+9,top+24,right-left-18,21,false,0x24ffffff);
            int y=top+51-scroll;
            for (int i=0;i<rows.size() && y<bottom-23;i++) {
                var row=rows.get(i);
                int h=height(row);
                boolean hot=i==hover || i==selected && System.nanoTime()<copied;
                int start=Math.max(y,top+51),end=Math.min(y+h-2,bottom-23);
                if (end-start>=3 && (hot || panel.rows()))
                    TrackerGlass.tile(g.pose(),left+9,start,right-left-18,end-start,false,hot?0x2e000000|accent:0x0fffffff);
                y+=h;
            }
            g.nextStratum();
        } else {
            g.fill(left,top,right,bottom,light?0xfff5f6fa:0xff131418);
            g.fill(left+9,top+24,right-9,top+45,0xff24262e);
        }
        g.text(font,title,left+12,top+8,ink,false);
        String count=Integer.toString(rows.size());
        g.text(font,count,right-13-font.width(count),top+8,quiet,false);
        g.enableScissor(left+6,top+51,right-6,bottom-23);
        int y=top+51-scroll;
        if (rows.isEmpty()) g.text(font,Lang.of("No matching messages"),left+14,y+10,quiet,false);
        for (int i=0;i<rows.size() && y<bottom-23;i++) {
            var row=rows.get(i);
            int h=height(row);
            if (y+h>top+51) {
                if (!glass && (i==hover || i==selected && System.nanoTime()<copied))
                    g.fill(left+8,y,right-8,y+h-1,0x22000000|accent);
                g.text(font,row.time,left+14,y+6,quiet,false);
                int ty=y+6;
                for (var line:row.lines) {
                    g.text(font,line,left+51,ty,ink,false);
                    ty+=11;
                }
                if (row.count>1) g.text(font,"×"+row.count,right-37,y+6,0xff000000|accent,false);
            }
            y+=h;
        }
        if (limit()>0) {
            int track=bottom-top-74,thumb=Math.max(8,track*track/total);
            int pos=top+51+(track-thumb)*scroll/limit();
            g.fill(right-6,pos,right-4,pos+thumb,0xff000000|accent);
        }
        g.disableScissor();
        String hint=System.nanoTime()<copied?Lang.of("Message copied"):Panels.CHAT_ENHANCER.copyEnabled()?Lang.of("Click to copy"):"";
        g.text(font,hint,left+13,bottom-15,quiet,false);
        g.text(font,"Esc",right-30,bottom-15,quiet,false);
        super.extractRenderState(g,mx,my,delta);
    }
}
