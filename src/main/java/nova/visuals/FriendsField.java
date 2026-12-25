package nova.visuals;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;

/** A line of text on the Friends page: caret, selection, whole words and the clipboard. Game thread only. */
final class FriendsField {
    final int limit;
    /** Every change of the text, the caret or the selection. */
    int revision;
    String text="";
    int caret,anchor;
    /** The caret starts to blink from here. */
    long touched;

    FriendsField(int limit) { this.limit=limit; }

    boolean empty() { return text.isEmpty(); }
    int from() { return Math.min(caret,anchor); }
    int to() { return Math.max(caret,anchor); }
    String selection() { return text.substring(from(),to()); }

    void set(String value) {
        text="";
        caret=anchor=0;
        insert(value);
    }
    void clear() { set(""); }
    void move(int to,boolean extend) {
        caret=Math.clamp(to,0,text.length());
        if (!extend) anchor=caret;
        changed();
    }
    private void changed() {
        revision++;
        touched=System.nanoTime();
    }
    void insert(String value) {
        int a=from(),b=to(),room=limit-text.codePointCount(0,a)-text.codePointCount(b,text.length());
        var clean=new StringBuilder();
        value.codePoints().map(c->c=='\n' || c=='\t'?' ':c).filter(c->!Character.isISOControl(c) && Character.getType(c)!=Character.FORMAT)
                .limit(Math.max(0,room)).forEach(clean::appendCodePoint);
        text=text.substring(0,a)+clean+text.substring(b);
        caret=anchor=a+clean.length();
        changed();
    }
    private void erase(int to) {
        if (caret==anchor) anchor=to;
        insert("");
    }
    private int step(int dir) {
        return dir<0?caret==0?0:text.offsetByCodePoints(caret,-1):caret==text.length()?caret:text.offsetByCodePoints(caret,1);
    }
    /** The start of the word on the left or the end of the one on the right. */
    private int word(int dir) {
        int at=caret;
        if (dir<0) {
            while (at>0 && !letter(at-1)) at--;
            while (at>0 && letter(at-1)) at--;
        } else {
            while (at<text.length() && !letter(at)) at++;
            while (at<text.length() && letter(at)) at++;
        }
        return at;
    }
    private boolean letter(int i) {
        char c=text.charAt(i);
        return Character.isLetterOrDigit(c) || c=='_' || Character.isSurrogate(c);
    }
    /** A double click. */
    void selectWord() {
        int a=caret,b=caret;
        while (a>0 && letter(a-1)) a--;
        while (b<text.length() && letter(b)) b++;
        anchor=a;
        caret=b;
        changed();
    }

    /** True when the key belongs to the text. */
    boolean key(KeyEvent key,Minecraft game) {
        if (key.isSelectAll()) {
            anchor=0;
            caret=text.length();
            changed();
            return true;
        }
        if (key.isPaste()) {
            insert(game.keyboardHandler.getClipboard());
            return true;
        }
        if (key.isCopy() || key.isCut()) {
            if (caret!=anchor) {
                game.keyboardHandler.setClipboard(selection());
                if (key.isCut()) insert("");
            }
            return true;
        }
        boolean words=key.hasControlDownWithQuirk(),extend=key.hasShiftDown();
        switch(key.key()) {
            case InputConstants.KEY_BACKSPACE -> erase(words?word(-1):step(-1));
            case InputConstants.KEY_DELETE -> erase(words?word(1):step(1));
            case InputConstants.KEY_HOME -> move(0,extend);
            case InputConstants.KEY_END -> move(text.length(),extend);
            case InputConstants.KEY_LEFT -> move(!extend && caret!=anchor?from():words?word(-1):step(-1),extend);
            case InputConstants.KEY_RIGHT -> move(!extend && caret!=anchor?to():words?word(1):step(1),extend);
            default -> { return false; }
        }
        return true;
    }
}
