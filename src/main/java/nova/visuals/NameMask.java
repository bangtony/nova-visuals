package nova.visuals;

import java.util.HashMap;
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
    /** The last letters of from can be something that only has to follow, like the name behind a rank. A # stands for any number. */
    record Pair(String from,String to,int keep) {
        Pair(String from,String to) { this(from,to,0); }
        private boolean word() {
            if (keep>0) return false;
            for (int i=0;i<from.length();i++) if (!part(from.charAt(i))) return false;
            return true;
        }
    }
    /** All names of now. Whole words are found through their hash, so two hundred of them cost as much as one. */
    static final class Names {
        static final Names NONE=new Names(List.of());
        private final List<Pair> all;
        private final Pair[] free,words;
        Names(List<Pair> all) {
            this.all=List.copyOf(all);
            free=all.stream().filter(pair->!pair.word()).toArray(Pair[]::new);
            var first=new HashMap<String,Pair>();
            for (var pair:all) if (pair.word()) first.putIfAbsent(pair.from.toLowerCase(java.util.Locale.ROOT),pair);
            words=new Pair[first.isEmpty()?0:Integer.highestOneBit(first.size()*4)];
            for (var pair:first.values()) {
                int at=hash(pair.from,0,pair.from.length())&words.length-1;
                while (words[at]!=null) at=at+1&words.length-1;
                words[at]=pair;
            }
        }
        boolean isEmpty() { return all.isEmpty(); }
        boolean same(List<Pair> other) { return all.equals(other); }
    }
    private static int hash(CharSequence text,int from,int to) {
        int hash=7;
        for (int i=from;i<to;i++) hash=hash*31+Character.toLowerCase(text.charAt(i));
        return hash^hash>>>15;
    }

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

    static Component mask(Component input,Names pairs) {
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
    private static MutableComponent build(Scan scan,int length,Names pairs) {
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
                i+=matched;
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
    private static Style hint(Style style,Names pairs) {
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

    static String mask(String text,Names pairs) {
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
            i+=matched;
        }
        return out==null?text:out.toString();
    }

    /** How many letters the last found name takes. */
    private static int matched;
    /** The name that begins here as a word of its own. */
    private static Pair at(CharSequence text,int i,Names names) {
        if (i>0 && part(text.charAt(i-1))) return null;
        for (var pair:names.free) {
            int end=end(text,i,pair.from,pair.keep==0);
            if (end<0 || end<text.length() && part(text.charAt(end)) && part(text.charAt(end-1))) continue;
            matched=end-i-pair.keep;
            if (matched>0) return pair;
        }
        if (names.words.length==0) return null;
        int end=i;
        while (end<text.length() && part(text.charAt(end))) end++;
        if (end==i) return null;
        for (int at=hash(text,i,end)&names.words.length-1;names.words[at]!=null;at=at+1&names.words.length-1) {
            var pair=names.words[at];
            if (pair.from.length()!=end-i || end(text,i,pair.from,false)!=end) continue;
            matched=end-i;
            return pair;
        }
        return null;
    }
    /** The place behind the pattern that begins at i, or below 0. */
    private static int end(CharSequence text,int i,String pattern,boolean numbers) {
        for (int n=0;n<pattern.length();n++) {
            char wanted=pattern.charAt(n);
            if (numbers && wanted=='#') {
                int from=i;
                while (i<text.length() && Character.isDigit(text.charAt(i))) {
                    i++;
                    // Separators belong to the number only between two digits.
                    if (i+1<text.length() && " .,'\u00a0\u202f".indexOf(text.charAt(i))>=0 && Character.isDigit(text.charAt(i+1))) i++;
                }
                if (i==from) return -1;
            } else if (i>=text.length() || Character.toLowerCase(text.charAt(i++))!=Character.toLowerCase(wanted)) return -1;
        }
        return i;
    }
    private static boolean part(char c) { return c=='_' || Character.isLetterOrDigit(c); }
}