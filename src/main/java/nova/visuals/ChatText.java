package nova.visuals;

import net.minecraft.util.FormattedCharSequence;

final class ChatText {
    private ChatText() {}
    private static boolean name(char c) { return c=='_' || Character.isLetterOrDigit(c); }
    static boolean mentions(String line,String nick) {
        if (nick.isEmpty()) return false;
        for (int i=0,end=nick.length();end<=line.length();i++,end++)
            if ((i==0 || !name(line.charAt(i-1))) && (end==line.length() || !name(line.charAt(end)))
                    && line.regionMatches(true,i,nick,0,nick.length())) return true;
        return false;
    }

    /** Reveal in visual order, including wrapped lines. Never split a surrogate pair. */
    static FormattedCharSequence reveal(FormattedCharSequence line,int offset,int count,double phase) {
        if (phase>=1 || count==0) return line;
        double tail=Math.clamp(count*.25,2.,12.);
        double head=(count+tail)*phase-offset;
        return sink->{
            int[] n={0};
            return line.accept((index,style,cp)->{
                double t=(head-n[0]++)/tail;
                if (t<=0) return true;
                if (t<1) {
                    int rgb=style.getColor()==null?0xffffff:style.getColor().getValue();
                    double k=t*t*(3-2*t);
                    int r=(int)((rgb>>16&255)*k),g=(int)((rgb>>8&255)*k),b=(int)((rgb&255)*k);
                    style=style.withColor(r<<16|g<<8|b);
                }
                return sink.accept(index,style,cp);
            });
        };
    }
}
