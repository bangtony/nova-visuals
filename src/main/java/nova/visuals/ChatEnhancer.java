package nova.visuals;

import com.mojang.blaze3d.platform.InputConstants;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/** Display-only changes. Keep the signed message, tag and click actions in vanilla's queue. */
final class ChatEnhancer extends Panel {
    private static final int TYPE=0,TIME=1,MENTION=2,COPY=3;
    private final Options flags=add(new Options("show",names("Letter fade","Timestamps","Mentions","Right-click copy"),
            icons(MenuIcon.SMOOTH,MenuIcon.CLOCK,MenuIcon.BELL,MenuIcon.COPY),true,true,true,true));
    private final Slider duration=add(only(()->flags.on(TYPE),new Slider("duration","Reveal time"," ms",100,900,340,20)));
    final ChatGlass glass=new ChatGlass();
    private final Options look=add(new Options("look",names("Glass","Message tiles"),icons(MenuIcon.CUBE,MenuIcon.CHAT),true,true));
    private final Slider rounding=add(only(()->look.on(0),new Slider("radius","Corner radius"," px",2,14,8,1)));
    boolean glassEnabled() { return effective() && look.on(0); }
    boolean rows() { return look.on(1); }
    int radius() { return rounding.value; }
    boolean highlight(GuiMessage message) {
        var stamp=stamps.get(message);
        return flags.on(MENTION) && stamp!=null && stamp.mention;
    }
    private static final DateTimeFormatter CLOCK=DateTimeFormatter.ofPattern("HH:mm");
    private record Stamp(long start,String time,boolean mention) {}
    private record Wave(long start,int offset,int length) {}
    private final WeakHashMap<GuiMessage,Stamp> stamps=new WeakHashMap<>();
    private final IdentityHashMap<FormattedCharSequence,Wave> waves=new IdentityHashMap<>();
    private long expire;
    private static final VarHandle LINES,SCROLL;
    static {
        try {
            var lookup=MethodHandles.privateLookupIn(ChatComponent.class,MethodHandles.lookup());
            LINES=lookup.findVarHandle(ChatComponent.class,"trimmedMessages",List.class);
            SCROLL=lookup.findVarHandle(ChatComponent.class,"chatScrollbarPos",int.class);
        } catch (ReflectiveOperationException e) { throw new ExceptionInInitializerError(e); }
    }

    ChatEnhancer() {
        super("chat_enhancer","Chat Enhancer",MenuIcon.CHAT,
                "Open chat and press Ctrl+F to search. Right-click a line to copy the whole message.",
                "chat history search copy time mentions чат история поиск время копировать упоминания");
    }

    @SuppressWarnings("unchecked")
    static List<GuiMessage.Line> lines(ChatComponent chat) { return (List<GuiMessage.Line>)LINES.get(chat); }
    static Component masked(GuiMessage message) {
        return Panels.NAME_PROTECT.enabled?Panels.NAME_PROTECT.mask(NameProtect.CHAT,message.content()):message.content();
    }
    boolean copyEnabled() { return flags.on(COPY); }
    String time(GuiMessage message) {
        var stamp=stamps.get(message);
        return stamp!=null && flags.on(TIME)?stamp.time:"";
    }
    void arrived(GuiMessage message) {
        var player=Minecraft.getInstance().player;
        String nick=player==null?"":player.getGameProfile().name();
        stamps.put(message,new Stamp(System.nanoTime(),LocalTime.now().format(CLOCK),ChatText.mentions(message.content().getString(),nick)));
    }

    List<FormattedCharSequence> split(GuiMessage message,Font font,int width) {
        Component text=masked(message);
        var stamp=stamps.get(message);
        if (stamp!=null && (flags.on(TIME) || flags.on(MENTION) && stamp.mention)) {
            var prefix=Component.empty();
            if (flags.on(TIME)) prefix.append(Component.literal(stamp.time+" ").withColor(0x9ca6b7));
            if (flags.on(MENTION) && stamp.mention) prefix.append(Component.literal("@ ").withColor(HudSettings.style().visibleAccent()&0xffffff));
            text=prefix.append(text);
        }
        var result=(text==message.content()?message:new GuiMessage(message.addedTime(),text,message.signature(),message.source(),message.tag())).splitLines(font,width);
        if (stamp!=null && flags.on(TYPE) && System.nanoTime()-stamp.start<duration.value*1_000_000L) {
            int[] size={0};
            int[] offsets=new int[result.size()];
            for (int i=0;i<result.size();i++) {
                offsets[i]=size[0];
                result.get(i).accept((index,style,cp)->{ size[0]++; return true; });
            }
            if (waves.size()+result.size()>256) waves.clear();
            for (int i=0;i<result.size();i++) waves.put(result.get(i),new Wave(stamp.start,offsets[i],size[0]));
            expire=stamp.start+duration.value*1_000_000L;
        }
        return result;
    }

    FormattedCharSequence reveal(FormattedCharSequence original) {
        if (waves.isEmpty() || !flags.on(TYPE)) return original;
        var wave=waves.get(original);
        if (wave==null) return original;
        double phase=(System.nanoTime()-wave.start)/(duration.value*1_000_000.);
        if (phase>=1) { waves.remove(original); return original; }
        return ChatText.reveal(original,wave.offset,wave.length,phase);
    }
    @Override void tick(Minecraft game) {
        if (!waves.isEmpty() && System.nanoTime()>=expire) waves.clear();
    }
    @Override void changed() { waves.clear(); NameProtect.refreshChat(); }
    @Override void switched() { changed(); }
    @Override void closed() { waves.clear(); stamps.clear(); glass.clear(); }

    boolean copy(MouseButtonEvent event) {
        if (!copyEnabled() || event.button()!=InputConstants.MOUSE_BUTTON_RIGHT) return false;
        var mc=Minecraft.getInstance();
        var chat=mc.gui.hud.getChat();
        double scale=mc.options.chatScale().get();
        if (scale<=0 || mc.gameRenderer.gameRenderState().guiRenderState.isHudHidden) return false;
        int bottom=(int)Math.floor((mc.getWindow().getGuiScaledHeight()-40)/scale);
        double dy=bottom-event.y()/scale;
        int row=(int)(dy/(int)(9*(mc.options.chatLineSpacing().get()+1)));
        int index=row+(int)SCROLL.get(chat);
        var lines=lines(chat);
        if (dy<0 || row>=chat.getLinesPerPage() || index<0 || index>=lines.size()) return false;
        var line=lines.get(index);
        if (event.x()<0 || event.x()>scale*(8+mc.font.width(line.content()))) return false;
        mc.keyboardHandler.setClipboard(masked(line.parent()).getString());
        NotificationsHud.info(title,Lang.of("Message copied"));
        return true;
    }

    private long demo;
    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        var font=Minecraft.getInstance().font;
        long now=System.nanoTime();
        if (now-demo>2_200_000_000L) demo=now;
        double phase=flags.on(TYPE)?Math.min(1,(now-demo)/(duration.value*1_000_000.)):1;
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate(52,Menu.STAGE_Y+36).scale(2f);
        int alpha=(int)(opacity*255)<<24,ink=alpha|0xffffff;
        if (look.on(0)) {
            ChatGlass.sheet(g,-6,-6,318,72,radius(),opacity);
            if (rows()) {
                TrackerGlass.tile(pose,-2,-1,310,15,false,(int)(15*opacity)<<24|0xffffff);
                TrackerGlass.tile(pose,-2,19,310,15,false,flags.on(MENTION)?(int)(46*opacity)<<24|ChatGlass.accent():(int)(15*opacity)<<24|0xffffff);
                g.nextStratum();
            }
        } else ink=alpha|(style.light()?0x252832:0xf0f0f3);
        String msg=(flags.on(TIME)?"18:43  ":"")+(flags.on(MENTION)?"@ ":"")+"Alex  "+Lang.of("Meet me at spawn!");
        g.text(font,(flags.on(TIME)?"18:42  ":"")+"Steve  "+Lang.of("Ready to play?"),0,2,ink,false);
        g.text(font,ChatText.reveal(Component.literal(msg).getVisualOrderText(),0,msg.codePointCount(0,msg.length()),phase),0,22,ink,false);
        g.text(font,"Ctrl+F   "+Lang.of("Search chat"),0,48,alpha|ChatGlass.accent(),false);
        pose.popMatrix();
    }
}
