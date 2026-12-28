package nova.visuals;

import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

/** With the client classpath and -ea. No world or account required. */
public final class ChatTextTest {
    private static String text(FormattedCharSequence line) {
        StringBuilder out=new StringBuilder();
        line.accept((index,style,cp)->{ out.appendCodePoint(cp); return true; });
        return out.toString();
    }

    public static void main(String[] args) {
        assert ChatText.mentions("Hello, @Alex_42!", "alex_42");
        assert !ChatText.mentions("Alex_42", "alex");
        assert !ChatText.mentions("TestAlex", "alex");
        assert !ChatText.mentions("Anything", "");
        var first=FormattedCharSequence.forward("A\uD83C\uDF1FB",Style.EMPTY);
        var second=FormattedCharSequence.forward("CDE",Style.EMPTY);
        assert text(ChatText.reveal(first,0,6,0)).isEmpty();
        assert text(ChatText.reveal(first,0,6,.25)).equals("A\uD83C\uDF1F");
        assert text(ChatText.reveal(second,3,6,.25)).isEmpty();
        assert text(ChatText.reveal(second,3,6,.5)).equals("C");
        assert ChatText.reveal(second,3,6,1)==second;
        System.out.println("PASS: nickname boundaries, Unicode, wrapping and completed animation");
    }
}
