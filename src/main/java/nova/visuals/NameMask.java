package nova.visuals;

import java.util.List;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSink;
import net.minecraft.util.StringDecomposer;

/**
 * Puts other names in the place of real ones. A name is found in the letters that one sees, so it does not matter into how
 * many parts and colors a server has cut it. A text without a name stays the same object. Main thread.
 */
final class NameMask {
    record Pair(String from,String to) {}

    /** The letters of one text and the style of each. A hint inside of a text needs a second one. */
    private static final class Scan implements FormattedCharSink {
        final StringBuilder text=new StringBuilder();
        Style[] styles=new Style[256];
        @Override public boolean accept(int index,Style style,int point) {
            int from=text.length();
            text.appendCodePoint(point);
            if (text.length()>styles.length) styles=java.util.Arrays.copyOf(styles,2*styles.length);
            for (int i=from;i<text.length();i++) styles[i]=style;
            return true;
        }
    }
    private static final Scan[] scans={new Scan(),new Scan(),new Scan()};
    private static int depth;

    private NameMask() {}

    static Component mask(Component input,List<Pair> pairs) {
        if (input==null || pairs.isEmpty() || depth==scans.length) return input;
        var scan=scans[depth++];
        try {
            scan.text.setLength(0);
            StringDecomposer.iterateFormatted(input,Style.EMPTY,scan);
            int length=scan.text.length();
            boolean found=false;
            for (int i=0;i<length && !found;i++) found=at(scan.text,i,pairs)!=null;
            // Names also stand in the hints of the chat.
            Style before=null,after=null;
            for (int i=0;i<length;i++) {
                var style=scan.styles[i];
                if (style!=before) {
                    before=style;
                    after=hint(style,pairs);
                    found|=after!=style;
                }
                scan.styles[i]=after;
            }
            return found?build(scan,length,pairs):input;
        } finally {
            java.util.Arrays.fill(scan.styles,0,Math.min(scan.styles.length,scan.text.length()),null);
            depth--;
        }
    }
    private static MutableComponent build(Scan scan,int length,List<Pair> pairs) {
        var out=Component.empty();
        var run=new StringBuilder();
        Style style=null;
        for (int i=0;i<length;) {
            if (scan.styles[i]!=style) {
                flush(out,run,style);
                style=scan.styles[i];
            }
            var pair=at(scan.text,i,pairs);
            if (pair==null) run.append(scan.text.charAt(i++));
            else {
                run.append(pair.to);
                i+=pair.from.length();
            }
        }
        flush(out,run,style);
        return out;
    }
    private static void flush(MutableComponent out,StringBuilder run,Style style) {
        if (run.isEmpty()) return;
        out.append(Component.literal(run.toString()).setStyle(style));
        run.setLength(0);
    }
    private static Style hint(Style style,List<Pair> pairs) {
        var event=style.getHoverEvent();
        if (event instanceof HoverEvent.ShowText text) {
            var masked=mask(text.value(),pairs);
            return masked==text.value()?style:style.withHoverEvent(new HoverEvent.ShowText(masked));
        }
        if (event instanceof HoverEvent.ShowEntity shown && shown.entity().name.isPresent()) {
            var name=shown.entity().name.get();
            var masked=mask(name,pairs);
            return masked==name?style:style.withHoverEvent(new HoverEvent.ShowEntity(
                    new HoverEvent.EntityTooltipInfo(shown.entity().type,shown.entity().uuid,Optional.of(masked))));
        }
        return style;
    }

    static String mask(String text,List<Pair> pairs) {
        if (text==null || text.isEmpty()) return text;
        StringBuilder out=null;
        for (int i=0;i<text.length();) {
            var pair=at(text,i,pairs);
            if (pair==null) {
                if (out!=null) out.append(text.charAt(i));
                i++;
                continue;
            }
            if (out==null) out=new StringBuilder().append(text,0,i);
            out.append(pair.to);
            i+=pair.from.length();
        }
        return out==null?text:out.toString();
    }

    /** The name that begins here as a word of its own. */
    private static Pair at(CharSequence text,int i,List<Pair> pairs) {
        if (i>0 && part(text.charAt(i-1))) return null;
        for (int k=0;k<pairs.size();k++) {
            var pair=pairs.get(k);
            int end=i+pair.from.length();
            if (end>text.length() || end<text.length() && part(text.charAt(end))) continue;
            int n=0;
            while (n<pair.from.length() && Character.toLowerCase(text.charAt(i+n))==Character.toLowerCase(pair.from.charAt(n))) n++;
            if (n==pair.from.length()) return pair;
        }
        return null;
    }
    private static boolean part(char c) { return c=='_' || Character.isLetterOrDigit(c); }
}