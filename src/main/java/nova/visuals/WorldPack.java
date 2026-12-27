package nova.visuals;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import nova.visuals.ShaderPack.Option;
import nova.visuals.ShaderPack.Refusal;
import nova.visuals.ShaderPack.Type;

/**
 * A pack that draws the whole world anew, with its light, shadows and water. Iris runs it, see WorldShader. This reads what can be set in
 * it, by the same rules as Iris: the options in its source, the pages of its menu, its profiles and its words.
 */
final class WorldPack {
    static final class Page {
        final String id;
        String title,hint="";
        Page parent;
        /** The numbers of options and other pages, in the order of the pack. */
        final List<Object> items=new ArrayList<>();
        Page(String id,String title) {
            this.id=id;
            this.title=title;
        }
        /** Every option on this page and below it. */
        void all(Set<Integer> into) {
            for (var item:items) if (item instanceof Page p) p.all(into);
            else into.add((Integer)item);
        }
    }
    record Profile(String name,String title,Map<String,String> values) {}

    final ShaderPack pack;
    final Page root=new Page("","");
    final List<Profile> profiles=new ArrayList<>();
    /** What Iris can change while the pack runs, with its type. Everything else is built into the programs. */
    final Map<String,String> live=new HashMap<>();
    final Set<String> sliders=new HashSet<>();
    /** The options that matter most, for the place below the picture. */
    final List<Integer> quick=new ArrayList<>();
    private Map<String,byte[]> files;
    /** The values beside its file, with which Iris runs it. Null without them. */
    Map<String,String> kept;
    private final Map<String,String> words=new HashMap<>();
    private final Map<String,Integer> numbers=new HashMap<>();

    /** The files below the folder shaders. */
    static ShaderPack read(String name,Map<String,byte[]> files) throws Refusal {
        var pack=new ShaderPack(name);
        pack.world=new WorldPack(pack,files);
        return pack;
    }
    private WorldPack(ShaderPack pack,Map<String,byte[]> files) throws Refusal {
        this.pack=pack;
        this.files=files;
        words();
        options();
        var set=properties("shaders.properties");
        for (var e:properties("realtime.properties").entrySet()) if (numbers.containsKey(e.getKey())) live.put(e.getKey(),e.getValue().strip().toLowerCase(Locale.ROOT));
        for (String s:set.getOrDefault("sliders","").strip().split("\\s+")) sliders.add(s);
        pages(set);
        profiles(set);
        quick();
        this.files=null;
    }
    /** Puts the values beside the file over these. */
    void take(double[][] values) {
        if (kept!=null) for (var e:kept.entrySet()) {
            int at=number(e.getKey());
            double v=at<0?-1:hear(pack.options.get(at),e.getValue());
            if (v>=0) values[at][0]=v;
        }
    }
    boolean live(Option o) { return live.containsKey(o.name); }

    // ---- The options in the source ----
    private static final Set<String> CONSTANTS=Set.of("shadowMapResolution","shadowDistance","voxelDistance","shadowDistanceRenderMul","entityShadowDistanceMul","shadowIntervalSize",
            "generateShadowMipmap","generateShadowColorMipmap","shadowHardwareFiltering","shadowHardwareFiltering0","shadowHardwareFiltering1","shadowtex0Mipmap","shadowtexMipmap","shadowtex1Mipmap",
            "shadowcolor0Mipmap","shadowColor0Mipmap","shadowcolor1Mipmap","shadowColor1Mipmap","shadowtex0Nearest","shadowtexNearest","shadow0MinMagNearest","shadowtex1Nearest","shadow1MinMagNearest",
            "shadowcolor0Nearest","shadowColor0Nearest","shadowColor0MinMagNearest","shadowcolor1Nearest","shadowColor1Nearest","shadowColor1MinMagNearest","wetnessHalflife","drynessHalflife",
            "eyeBrightnessHalflife","centerDepthHalflife","sunPathRotation","ambientOcclusionLevel","superSamplingLevel","noiseTextureResolution");
    private static final Pattern INCLUDE=Pattern.compile("^\\s*#\\s*include\\s+[<\"]([^>\"]+)[>\"].*"),
            ASKED=Pattern.compile("^\\s*#ifn?def\\s+(\\w+)\\s*$"),DEFINED=Pattern.compile("\\bdefined\\s*\\(?\\s*(\\w+)"),
            CONST=Pattern.compile("^\\s*const\\s+(int|float|bool)\\s+(\\w+)\\s*=\\s*([\\w.+-]+)\\s*;\\s*(?://+(.*))?$"),
            DEFINE=Pattern.compile("^\\s*(//+)?\\s*#define\\s+(\\w+)(?:\\s+([^\\s/]+))?\\s*(?://+(.*))?$");
    private void options() throws Refusal {
        // Only files that a program really uses count. The order is the one in which they are found.
        var seen=new LinkedHashSet<String>();
        var open=new ArrayDeque<String>();
        for (String path:files.keySet()) if (path.matches("(?:[^/]+/)?\\w+\\.(?:[fvgc]sh|tcs|tes)")) open.add(path);
        if (open.isEmpty()) throw new Refusal("There is no shader pack in this file.");
        while (!open.isEmpty()) {
            String path=open.poll();
            if (!files.containsKey(path) || !seen.add(path)) continue;
            String folder=path.contains("/")?path.substring(0,path.lastIndexOf('/')+1):"";
            for (String line:lines(path)) {
                var m=INCLUDE.matcher(line);
                if (m.matches()) open.add(m.group(1).startsWith("/")?m.group(1).substring(1):java.nio.file.Path.of(folder+m.group(1)).normalize().toString().replace('\\','/'));
            }
        }
        var asked=new HashSet<String>();
        for (String path:seen) for (String line:lines(path)) if (line.indexOf('#')>=0) {
            var m=ASKED.matcher(line);
            if (m.matches()) asked.add(m.group(1));
            else if (line.contains("defined")) for (m=DEFINED.matcher(line);m.find();) asked.add(m.group(1));
        }
        for (String path:seen) for (String line:lines(path)) {
            if (line.contains("#define")) {
                var m=DEFINE.matcher(line);
                if (!m.matches()) continue;
                if (m.group(3)==null) {
                    if (asked.contains(m.group(2))) add(m.group(2),m.group(1)==null,m.group(4));
                } else if (m.group(1)==null) add(m.group(2),m.group(3),m.group(4));
            } else if (line.contains("const")) {
                var m=CONST.matcher(line);
                if (!m.matches() || !CONSTANTS.contains(m.group(2))) continue;
                if (!m.group(1).equals("bool")) add(m.group(2),m.group(3),m.group(4));
                else if (m.group(3).matches("true|false")) add(m.group(2),m.group(3).equals("true"),m.group(4));
            }
        }
    }
    private void add(String name,boolean on,String comment) {
        if (numbers.containsKey(name)) return;
        var o=new Option(name,Type.SWITCH,on?1:0);
        o.hint=comment==null?"":comment.strip();
        keep(o);
    }
    private void add(String name,String value,String comment) {
        if (comment==null || numbers.containsKey(name)) return;
        int from=comment.indexOf('['),to=comment.indexOf(']',from+1);
        if (from<0 || to<0) return;
        var all=new ArrayList<String>();
        for (String s:comment.substring(from+1,to).split("\\s+")) if (!s.isEmpty() && !all.contains(s)) all.add(s);
        if (!all.contains(value)) all.addFirst(value);
        var o=new Option(name,Type.CHOICE,all.indexOf(value));
        o.spelled=all.toArray(String[]::new);
        o.values=new double[all.size()];
        o.words=new String[all.size()];
        String before=clean(words.getOrDefault("prefix."+name,"")),behind=clean(words.getOrDefault("suffix."+name,""));
        for (int i=0;i<o.values.length;i++) {
            o.values[i]=i;
            String word=words.get("value."+name+"."+o.spelled[i]);
            // Packs mark values that cost much with a sign behind them.
            o.words[i]=(word==null?before+o.spelled[i]+behind:clean(word)).replaceFirst("\\s*\\[[-+]]$","");
        }
        o.hint=(comment.substring(0,from)+comment.substring(to+1)).strip();
        keep(o);
    }
    private void keep(Option o) {
        o.title=clean(words.getOrDefault("option."+o.name,o.title));
        o.hint=clean(words.getOrDefault("option."+o.name+".comment",o.hint));
        numbers.put(o.name,pack.options.size());
        pack.options.add(o);
    }
    private List<String> lines(String path) { return ShaderReader.string(files.get(path)).lines().toList(); }

    // ---- Its words and its menu ----
    private void words() {
        String own=switch(Lang.now()) { case Lang.UKRAINIAN -> "uk_ua"; case Lang.RUSSIAN -> "ru_ru"; case Lang.SPANISH -> "es_es"; case Lang.PORTUGUESE -> "pt_br"; case Lang.POLISH -> "pl_pl"; default -> "en_us"; };
        for (String code:new String[]{"en_us",own}) for (var f:files.entrySet()) if (f.getKey().equalsIgnoreCase("lang/"+code+".lang"))
            for (String line:ShaderReader.string(f.getValue()).split("\n")) {
                int at=line.indexOf('=');
                if (at>0 && !line.startsWith("#")) words.put(line.substring(0,at).strip(),line.substring(at+1).strip());
            }
    }
    /** Without the colors of the game. A point of a list begins a new line. */
    private static String clean(String s) {
        return s.replaceAll("§.","").replaceAll("\\s*\\[\\*]\\s*","\n").replace("\\n","\n").strip();
    }
    /** A file of settings, in its own order, with the conditions that hold for this game and the values of the file. */
    private Map<String,String> properties(String path) {
        var all=new LinkedHashMap<String,String>();
        if (!files.containsKey(path)) return all;
        var on=new ArrayDeque<boolean[]>();
        var defined=new HashMap<String,String>(Map.of("MC_VERSION","260300","IS_IRIS","1","MC_GL_VENDOR_NVIDIA","1","IRIS_VERSION","11203"));
        for (var o:pack.options) if (o.type==Type.CHOICE) defined.put(o.name,o.spelled[(int)o.start[0]]);
        else if (o.start[0]>0) defined.put(o.name,"1");
        String open="";
        for (String raw:lines(path)) {
            String line=raw.strip();
            if (open.isEmpty() && line.startsWith("#")) {
                String s=line.substring(1).strip();
                if (s.startsWith("if")) {
                    boolean yes=s.startsWith("ifdef")?defined.containsKey(s.substring(5).strip()):s.startsWith("ifndef")?!defined.containsKey(s.substring(6).strip()):holds(s.substring(2),defined);
                    on.push(new boolean[]{yes,yes});
                } else if (s.startsWith("elif") && !on.isEmpty()) {
                    var top=on.peek();
                    top[0]=!top[1] && holds(s.substring(4),defined);
                    top[1]|=top[0];
                } else if (s.startsWith("else") && !on.isEmpty()) {
                    var top=on.peek();
                    top[0]=!top[1];
                    top[1]=true;
                } else if (s.startsWith("endif") && !on.isEmpty()) on.pop();
                else if (s.startsWith("define ") && on.stream().allMatch(t->t[0])) {
                    String[] parts=s.split("\\s+",3);
                    defined.put(parts[1],parts.length>2?parts[2]:"1");
                }
                continue;
            }
            if (!on.stream().allMatch(t->t[0])) continue;
            if (line.endsWith("\\")) {
                open+=line.substring(0,line.length()-1)+' ';
                continue;
            }
            line=open+line;
            open="";
            int at=line.indexOf('=');
            if (at>0) all.put(line.substring(0,at).strip(),line.substring(at+1).strip());
        }
        return all;
    }
    private static boolean holds(String s,Map<String,String> defined) {
        try { return new Sum(s,defined).or()!=0; }
        catch (RuntimeException e) { return false; }
    }
    /** What stands behind #if. */
    private static final class Sum {
        private final Matcher words;
        private final Map<String,String> defined;
        private String next;
        Sum(String s,Map<String,String> defined) {
            int note=s.indexOf("//");
            words=Pattern.compile("\\|\\||&&|[=!<>]=|[-+*/%()<>!]|[\\w.]+").matcher(note<0?s:s.substring(0,note));
            this.defined=defined;
            take();
        }
        private String take() {
            String was=next;
            next=words.find()?words.group():"";
            return was;
        }
        private boolean is(String s) {
            if (!next.equals(s)) return false;
            take();
            return true;
        }
        double or() {
            double a=and();
            while (is("||")) a=and()!=0 | a!=0?1:0;
            return a;
        }
        private double and() {
            double a=compared();
            while (is("&&")) a=compared()!=0 & a!=0?1:0;
            return a;
        }
        private double compared() {
            double a=sum();
            for (;;) switch(next) {
                case "==" -> { take(); a=a==sum()?1:0; }
                case "!=" -> { take(); a=a!=sum()?1:0; }
                case "<" -> { take(); a=a<sum()?1:0; }
                case ">" -> { take(); a=a>sum()?1:0; }
                case "<=" -> { take(); a=a<=sum()?1:0; }
                case ">=" -> { take(); a=a>=sum()?1:0; }
                default -> { return a; }
            }
        }
        private double sum() {
            double a=product();
            for (;;) if (is("+")) a+=product();
            else if (is("-")) a-=product();
            else return a;
        }
        private double product() {
            double a=one();
            for (;;) if (is("*")) a*=one();
            else if (is("/")) a/=one();
            else if (is("%")) a%=one();
            else return a;
        }
        private double one() {
            if (is("!")) return one()==0?1:0;
            if (is("-")) return -one();
            if (is("(")) {
                double a=or();
                is(")");
                return a;
            }
            String word=take();
            if (word.equals("defined")) {
                boolean closed=is("(");
                String name=take();
                if (closed) is(")");
                return defined.containsKey(name)?1:0;
            }
            for (int deep=0;deep<8 && defined.containsKey(word);deep++) word=defined.get(word);
            return word.matches("[\\d.]+")?Double.parseDouble(word):0;
        }
    }

    private void pages(Map<String,String> set) {
        var used=new HashSet<String>();
        var rest=new ArrayList<Page>();
        fill(root,set.get("screen"),set,used,rest,0);
        if (set.get("screen")==null) rest.add(root);
        // A star stands for everything that no page names.
        for (var page:rest) for (int i=0;i<pack.options.size();i++) if (used.add(pack.options.get(i).name)) page.items.add(i);
    }
    private void fill(Page page,String text,Map<String,String> set,Set<String> used,List<Page> rest,int deep) {
        if (text==null || deep>8) return;
        for (String item:text.strip().split("\\s+")) {
            if (item.equals("*")) rest.add(page);
            else if (item.startsWith("[") && item.endsWith("]")) {
                String id=item.substring(1,item.length()-1);
                var inside=new Page(id,clean(words.getOrDefault("screen."+id,ShaderReader.pretty(id))));
                inside.hint=clean(words.getOrDefault("screen."+id+".comment",""));
                inside.parent=page;
                fill(inside,set.get("screen."+id),set,used,rest,deep+1);
                if (!inside.items.isEmpty()) page.items.add(inside);
            } else {
                var at=numbers.get(item);
                if (at==null) continue;
                used.add(item);
                // One with a single value is only a line of text in the menu of the pack.
                var o=pack.options.get(at);
                if (o.type!=Type.CHOICE || o.values.length>1) page.items.add(at);
            }
        }
    }
    private void profiles(Map<String,String> set) {
        for (String key:set.keySet()) if (key.startsWith("profile.")) {
            String name=key.substring(8);
            var values=new LinkedHashMap<String,String>();
            profile(set,name,values,0);
            if (!values.isEmpty()) profiles.add(new Profile(name,clean(words.getOrDefault("profile."+name,ShaderReader.pretty(name))),values));
        }
    }
    private void profile(Map<String,String> set,String name,Map<String,String> into,int deep) {
        String text=set.get("profile."+name);
        if (text==null || deep>12) return;
        for (String item:text.strip().split("\\s+")) {
            if (item.startsWith("profile.")) profile(set,item.substring(8),into,deep+1);
            else if (item.startsWith("!")) into.put(item.substring(1),"false");
            else {
                int at=item.indexOf('=')>=0?item.indexOf('='):item.indexOf(':');
                into.put(at<0?item:item.substring(0,at),at<0?"true":item.substring(at+1));
            }
        }
        into.keySet().removeIf(k->!numbers.containsKey(k));
    }
    /** What a value is called in the files of Iris. */
    static String say(Option o,double v) { return o.type==Type.SWITCH?v>=.5?"true":"false":o.spelled[(int)v]; }
    /** The value with this name, or below zero. */
    static double hear(Option o,String s) {
        if (o.type==Type.SWITCH) return s.equals("true")?1:s.equals("false")?0:-1;
        for (int i=0;i<o.spelled.length;i++) if (o.spelled[i].equals(s)) return i;
        return -1;
    }
    int number(String name) { return numbers.getOrDefault(name,-1); }
    /** The profile that all values together make, or below zero for own ones. */
    int profile(double[][] values) {
        int found=-1,most=-1;
        for (int i=0;i<profiles.size();i++) {
            var p=profiles.get(i);
            boolean fits=true;
            for (var v:p.values.entrySet()) {
                int at=numbers.get(v.getKey());
                fits&=hear(pack.options.get(at),v.getValue())==values[at][0];
            }
            // The one that says more is the better name.
            if (fits && p.values.size()>most) {
                found=i;
                most=p.values.size();
            }
        }
        return found;
    }

    /** What most people look for first. Behind each one the next best. */
    private static final String[][] WANTED={{"EXPOSURE","BRIGHTNESS"},{"SATURATION"},{"CONTRAST"},{"BLOOM_(?:STRENGTH|INTENSITY|AMOUNT)","BLOOM"},{"FOG_(?:MULT|DENSITY|AMOUNT|STRENGTH)","FOG"},{"WATER_(?:FOG|BUMP|WAVE)\\w*","WATER"},
            {"CLOUD\\w*(?:AMOUNT|DENSITY|COVER)","CLOUD"},{"AMBIENT","SHADOW_\\w*(?:BRIGHT|STRENGTH)"},{"LENS_?FLARE","VIGNETTE"},{"VIBRANCE","TEMPERATURE|WARMTH"},{"WAVING_(?:SPEED|I$)","WIND"},{"SHARP"},{"SUN\\w*"}};
    private void quick() {
        // Those that change at once and whose title has room on its tile come first, and of these the shortest name: it is mostly the main one.
        for (int round=0;round<3;round++) for (var want:WANTED) {
            boolean twice=false;
            for (String w:want) for (int i:quick) twice|=Pattern.compile(w).matcher(pack.options.get(i).name).find();
            for (String w:want) {
                if (twice || quick.size()>=9) break;
                var pattern=Pattern.compile(w);
                int best=-1;
                for (int i=0;i<pack.options.size();i++) {
                    var o=pack.options.get(i);
                    if (o.type!=Type.CHOICE || o.values.length<6 || round==0 && !live(o) || !numeric(o) || !pattern.matcher(o.name).find() || o.name.matches(".*_(?:R|G|B|RED|GREEN|BLUE)(?:_.*)?")) continue;
                    if (round<2 && o.title.length()>22) continue;
                    if (best<0 || o.name.length()<pack.options.get(best).name.length()) best=i;
                }
                if (best<0) continue;
                quick.add(best);
                twice=true;
            }
        }
    }
    static boolean numeric(Option o) {
        for (String s:o.spelled) if (!plain(s)) return false;
        return true;
    }
    static boolean plain(String s) { return s.matches("-?(?:\\d+\\.?\\d*|\\.\\d+)"); }
    /** The two others of a color, when this is its red part: names that only differ in R, G and B, with the same values. */
    int[] color(int at) {
        var o=pack.options.get(at);
        if (o.type!=Type.CHOICE || o.values.length<6 || !numeric(o)) return null;
        var m=Pattern.compile("(.*(?:^|_))(R|RED)((?:_.*)?)").matcher(o.name);
        if (!m.matches()) return null;
        boolean whole=m.group(2).length()>1;
        int g=number(m.group(1)+(whole?"GREEN":"G")+m.group(3)),b=number(m.group(1)+(whole?"BLUE":"B")+m.group(3));
        if (g<0 || b<0 || !java.util.Arrays.equals(o.spelled,pack.options.get(g).spelled) || !java.util.Arrays.equals(o.spelled,pack.options.get(b).spelled)) return null;
        return new int[]{at,g,b};
    }
}
