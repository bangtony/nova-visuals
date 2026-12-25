package nova.visuals;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.FormattedCharSequence;

/** Replaces the local player's username on screen in nametags, chat, tab and HUD. */
final class NameProtect extends Panel {
    static final int NAMETAGS=0,CHAT=1,TAB=2,HUD=3;
    private static final String DEFAULT_NAME="NovaPlayer";
    private static final MethodHandle REFRESH_CHAT;
    static {
        try {
            REFRESH_CHAT=MethodHandles.privateLookupIn(ChatComponent.class,MethodHandles.lookup())
                    .findVirtual(ChatComponent.class,"refreshTrimmedMessages",MethodType.methodType(void.class));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot bind ChatComponent.refreshTrimmedMessages",e);
        }
    }

    final Options where=add(new Options("where",new String[]{"Nametags","Chat","Tab","HUD"},
            new MenuIcon[]{MenuIcon.NAMETAG,MenuIcon.CHAT,MenuIcon.PLAYERS,MenuIcon.HUD},true,true,true,true));
    final Text fake=add(new Text("name","Fake name",MenuIcon.PERSON,DEFAULT_NAME,DEFAULT_NAME,24));

    private String lastFake=DEFAULT_NAME;
    private boolean lastChat=true;

    NameProtect() {
        super("name_protect","Name Protect",MenuIcon.LOCK,
                "Hide your username behind a fake name in nametags, chat, tab and the watermark.",
                "nameprotect nick nickname hide spoof stream streamer privacy ник скрыть имя стрим");
    }

    @Override void switched() { refreshChat(); }
    @Override void changed() {
        if (!lastFake.equals(fake.value) || lastChat!=where.on(CHAT)) {
            lastFake=fake.value;
            lastChat=where.on(CHAT);
            refreshChat();
        }
    }
    @Override void closed() {
        lastFake=fake.value;
        lastChat=where.on(CHAT);
    }

    private static void refreshChat() {
        var mc=Minecraft.getInstance();
        if (mc==null || mc.gui==null || mc.gui.hud==null) return;
        var chat=mc.gui.hud.getChat();
        if (chat==null) return;
        try {
            REFRESH_CHAT.invokeExact(chat);
        } catch (Throwable ignored) {}
    }

    String alias() {
        String raw=fake.value;
        return raw==null || raw.isBlank()?DEFAULT_NAME:raw;
    }

    private static String ownName() {
        var mc=Minecraft.getInstance();
        if (mc==null) return "";
        if (mc.player!=null) {
            String profile=mc.player.getGameProfile().name();
            if (profile!=null && !profile.isEmpty()) return profile;
        }
        return mc.getUser()==null?"":mc.getUser().getName();
    }

    private boolean active(int target) { return enabled && where.on(target); }

    String protectNametag(String raw) { return active(NAMETAGS)?protectText(raw,ownName(),alias()):raw; }
    String protectHud(String raw) { return active(HUD)?protectText(raw,ownName(),alias()):raw; }

    Component replaceTab(Component input) { return active(TAB)?protectComponent(input,ownName(),alias()):input; }
    MutableComponent replaceScoreboard(MutableComponent input) { return active(HUD)?(MutableComponent)protectComponent(input,ownName(),alias()):input; }

    void applyEntity(EntityRenderState state) {
        if (!active(NAMETAGS) || state==null) return;
        String own=ownName(),al=alias();
        if (state.nameTag!=null) state.nameTag=protectComponent(state.nameTag,own,al);
        if (state.scoreText!=null) state.scoreText=protectComponent(state.scoreText,own,al);
    }

    void applyAvatar(AvatarRenderState state) { applyEntity(state); }

    List<FormattedCharSequence> chatLines(GuiMessage message,Font font,int width) {
        if (!active(CHAT)) return message.splitLines(font,width);
        String own=ownName(),al=alias();
        Component original=message.content();
        Component replaced=protectComponent(original,own,al);
        if (replaced==original) return message.splitLines(font,width);
        var copy=new GuiMessage(message.addedTime(),replaced,message.signature(),message.source(),message.tag());
        return copy.splitLines(font,width);
    }

    static String protectText(String text,String target,String replacement) {
        if (text==null || text.isEmpty() || target==null || target.isEmpty() || replacement==null) return text;
        if (!containsName(text,target)) return text;
        return replaceWord(text,target,replacement);
    }

    static Component protectComponent(Component input,String target,String replacement) {
        if (input==null || target==null || target.isEmpty() || replacement==null) return input;
        if (!containsName(input.getString(),target)) return input;
        return rewrite(input,target,replacement);
    }

    private static Component rewrite(Component node,String target,String replacement) {
        MutableComponent out;
        var contents=node.getContents();
        if (contents instanceof PlainTextContents plain) {
            out=Component.literal(replaceWord(plain.text(),target,replacement));
        } else if (contents instanceof TranslatableContents tr) {
            Object[] args=tr.getArgs();
            Object[] next=new Object[args.length];
            for (int i=0;i<args.length;i++) {
                Object a=args[i];
                if (a instanceof Component c) next[i]=rewrite(c,target,replacement);
                else if (a instanceof String s) next[i]=replaceWord(s,target,replacement);
                else next[i]=a;
            }
            out=Component.translatableWithFallback(tr.getKey(),tr.getFallback(),next);
        } else {
            out=node.plainCopy();
        }
        out.setStyle(node.getStyle());
        for (var sibling:node.getSiblings()) out.append(rewrite(sibling,target,replacement));
        return out;
    }

    private static boolean nameChar(char c) { return c=='_' || Character.isLetterOrDigit(c); }

    private static boolean containsName(String text,String target) {
        int len=text.length(),tlen=target.length();
        if (tlen==0 || len<tlen) return false;
        for (int i=0;i<=len-tlen;i++) {
            if (!text.regionMatches(true,i,target,0,tlen)) continue;
            boolean left=i==0 || !nameChar(text.charAt(i-1));
            boolean right=i+tlen==len || !nameChar(text.charAt(i+tlen));
            if (left && right) return true;
        }
        return false;
    }

    private static String replaceWord(String text,String target,String replacement) {
        int len=text.length(),tlen=target.length();
        if (tlen==0 || len<tlen) return text;
        StringBuilder sb=null;
        int from=0;
        for (int i=0;i<=len-tlen;i++) {
            if (!text.regionMatches(true,i,target,0,tlen)) continue;
            boolean left=i==0 || !nameChar(text.charAt(i-1));
            boolean right=i+tlen==len || !nameChar(text.charAt(i+tlen));
            if (!left || !right) continue;
            if (sb==null) sb=new StringBuilder(len+8);
            sb.append(text,from,i).append(replacement);
            i+=tlen-1;
            from=i+1;
        }
        if (sb==null) return text;
        return sb.append(text,from,len).toString();
    }

    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        var font=Minecraft.getInstance().font;
        String own=ownName();
        if (own.isEmpty()) own="Steve";
        String tagName=where.on(NAMETAGS)?alias():own;
        String chatName=where.on(CHAT)?alias():own;
        String tabName=where.on(TAB)?alias():own;
        int alpha=(int)Math.round(opacity*255)<<24;
        int bright=alpha|0xffffff,dim=alpha|0xa8b0c2,accent=alpha|(style.visibleAccent()&0xffffff);
        int line=font.lineHeight,gap=5,padX=10,padY=8;
        int labelW=Math.max(font.width("Tag: "),Math.max(font.width("Chat: "),font.width("Tab: ")));
        int textW=Math.max(font.width(tagName),Math.max(font.width("<"+chatName+"> gg"),font.width(tabName)));
        int w=labelW+textW+padX*2;
        int h=3*line+2*gap+padY*2;
        float s=Math.min((STAGE_H-28f)/h,520f/w);
        var pose=g.pose();
        pose.pushMatrix();
        pose.translate((TrackerDialog.W-w*s)*.5f,Menu.STAGE_Y+(STAGE_H-h*s)*.5f).scale(s,s);
        TrackerGlass.scoreboard(pose,w,h,8,opacity);
        g.nextStratum();
        g.text(font,"Tag: ",padX,padY,dim,false);
        g.text(font,tagName,padX+labelW,padY,accent,false);
        g.text(font,"Chat: ",padX,padY+line+gap,dim,false);
        g.text(font,"<"+chatName+"> gg",padX+labelW,padY+line+gap,bright,false);
        g.text(font,"Tab: ",padX,padY+2*(line+gap),dim,false);
        g.text(font,tabName,padX+labelW,padY+2*(line+gap),bright,false);
        pose.popMatrix();
    }
}
