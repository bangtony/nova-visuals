package nova.visuals;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** A finished shader pack for Iris or OptiFine: its name, and everything in it that can be set. WorldPack finds that out. */
final class ShaderPack {
    /** Why a file cannot be used, in words for the player. The rest comes from the file itself and stays as it is. */
    static final class Refusal extends IOException {
        final String why,detail;
        Refusal(String why) { this(why,""); }
        Refusal(String why,String detail) {
            super(why+' '+detail);
            this.why=why;
            this.detail=detail;
        }
    }

    enum Type { SWITCH,CHOICE }
    static final class Option {
        final String name;
        final Type type;
        /** The words for the player. They come from the pack. */
        String title,hint="";
        /** One number: 0 or 1 of a switch, or which of the choices. */
        final double[] start;
        /** Of a choice: the values, their words, and how they are written in the source. */
        double[] values;
        String[] words,spelled;
        Option(String name,Type type,double start) {
            this.name=name;
            this.type=type;
            this.start=new double[]{start};
            title=ShaderReader.pretty(name);
        }
    }

    final String name;
    String author="";
    final List<Option> options=new ArrayList<>();
    WorldPack world;

    ShaderPack(String name) { this.name=name; }
    Option option(String name) {
        for (var o:options) if (o.name.equals(name)) return o;
        return null;
    }
    double[][] start() {
        var all=new double[options.size()][];
        for (int i=0;i<all.length;i++) all[i]=options.get(i).start.clone();
        return all;
    }
}
