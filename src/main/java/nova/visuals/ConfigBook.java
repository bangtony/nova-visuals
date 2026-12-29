package nova.visuals;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;

/** Immutable snapshots, independent of the active profile. Only Apply calls the game's loaders. */
final class ConfigBook {
    static final int LIMIT=64,NAME_LENGTH=32;
    private static final Pattern NAME=Pattern.compile("[\\p{L}\\p{M}\\p{N} _().,!&#'’+\\-]{1,"+NAME_LENGTH+"}");
    private static final Pattern CARD=Pattern.compile("Nova Config (NOVA-[A-F0-9]{4}(?:-[A-F0-9]{4}){3}) (.+)");
    /** Anywhere in what was pasted, with or without the first word and the lines between the groups. */
    private static final Pattern CODE=Pattern.compile("(?:NOVA[- ]?|(?<![A-Z0-9]))([A-F0-9]{4})[- ]?([A-F0-9]{4})[- ]?([A-F0-9]{4})[- ]?([A-F0-9]{4})(?![A-Z0-9])");
    private static final Pattern PLAIN=Pattern.compile("[A-F0-9]{16}");
    /** Keys that are only there while there is something to say, so the settings of this moment cannot vouch for them. */
    private static final Pattern EXTRA=Pattern.compile("(?:screenPin|attach|potions\\.split|view_model\\.item\\.(?:main|off))\\.[a-zA-Z0-9_.:/-]{1,100}");
    private static final Set<String> OPTIONAL=Set.of("blockOutline.color","notifications.x","notifications.y");
    private static final Pattern WHOLE=Pattern.compile("-?\\d+"),DECIMAL=Pattern.compile("-?\\d+\\.\\d+(?:E-?\\d+)?");
    private static final String DRAWING="crosshair.drawing",TOTEM="totem.chosen";
    /** The own place of a widget. Without meaning while it is attached, because then it follows the other one. */
    private static final Map<String,List<String>> PLACES=Map.of(
            "minimap",List.of("minimap.x","minimap.y"),"inventory",List.of("inventoryX","inventoryY"),
            "armor",List.of("armorX","armorY","armorDock"),"enemy",List.of("x","y"),"watermark",List.of("watermark.x","watermark.y"),
            "media",List.of("mediaPlayer.x","mediaPlayer.y"),"cooldowns",List.of("cooldowns.x","cooldowns.y"),
            "notifications",List.of("notifications.x","notifications.y"),"potions",List.of("potions.group"));

    /** With a code it came from another player. The time is 0 for those from before 0.6.4. */
    record Entry(String name,String code,Map<String,String> values,long saved) {
        Entry named(String next) { return new Entry(next,code,values,saved); }
    }
    record Card(String code,String name) {}
    /** What was in the file. The lines that nobody could read go back into it. */
    record Library(List<Entry> entries,List<String> unread) {}

    static boolean validName(String name) {
        return name!=null && !name.isBlank() && NAME.matcher(name).matches();
    }
    /** This name, or with a number behind it when another config has it already. */
    static String free(String name,List<Entry> entries,Entry self) {
        String next=name;
        for (int i=2;taken(next,entries,self);i++) {
            String end=" "+i;
            next=name.substring(0,Math.min(name.length(),NAME_LENGTH-end.length())).stripTrailing()+end;
        }
        return next;
    }
    private static boolean taken(String name,List<Entry> entries,Entry self) {
        for (var entry:entries) if (entry!=self && entry.name.equalsIgnoreCase(name)) return true;
        return false;
    }

    static String code(String text) {
        if (text==null || text.length()>200) return "";
        var match=CODE.matcher(text.toUpperCase(Locale.ROOT));
        return match.find()?match.group(1)+match.group(2)+match.group(3)+match.group(4):"";
    }
    static String display(String key) {
        return "NOVA-"+key.substring(0,4)+"-"+key.substring(4,8)+"-"+key.substring(8,12)+"-"+key.substring(12);
    }
    static String message(String key,String name) { return "Nova Config "+display(key)+" "+name; }
    static Card card(String message) {
        if (message==null || !message.startsWith("Nova Config ")) return null;
        var match=CARD.matcher(message);
        return match.matches() && validName(match.group(2))?new Card(code(match.group(1)),match.group(2)):null;
    }

    /**
     * The current visual writers define the accepted keys. Never merge arbitrary remote properties. What a stranger has sent is
     * refused as a whole when a value is wrong, in the own library only this value is left out.
     */
    static Entry checked(String name,String id,Map<String,String> input,Properties schema,long saved,boolean stranger) {
        if (!validName(name) || id==null || !id.isEmpty() && !PLAIN.matcher(id).matches()
                || input==null || input.size()>1500 || !input.containsKey("inventory") || !input.containsKey("widgetBlur"))
            throw new IllegalArgumentException("Not a config");
        var values=new HashMap<String,String>();
        for (var item:input.entrySet()) {
            String key=item.getKey(),value=item.getValue(),sample=schema.getProperty(key);
            if (sample==null && !OPTIONAL.contains(key) && !EXTRA.matcher(key).matches()) continue;
            // The number of a drawn totem means another one there.
            if (stranger && key.equals(TOTEM) && value!=null && value.startsWith("own-")) continue;
            if (fits(key,value,sample)) values.put(key,value);
            else if (stranger) throw new IllegalArgumentException("Wrong value for "+key);
        }
        return new Entry(name,id,Map.copyOf(values),saved);
    }
    private static boolean fits(String key,String value,String sample) {
        if (value==null || value.length()>(key.equals(DRAWING)?5000:512) || value.contains("NaN") || value.contains("Infinity")) return false;
        if (sample==null || key.equals(DRAWING)) return true;
        if (sample.equals("true") || sample.equals("false")) return value.equals("true") || value.equals("false");
        if (WHOLE.matcher(sample).matches()) {
            try { Integer.parseInt(value); }
            catch (NumberFormatException e) { return false; }
        } else if (DECIMAL.matcher(sample).matches()) {
            try { return Double.isFinite(Double.parseDouble(value)); }
            catch (NumberFormatException e) { return false; }
        }
        return true;
    }

    static Entry capture(String name,Properties visual) {
        var values=new HashMap<String,String>();
        visual.forEach((k,v)->values.put((String)k,(String)v));
        return new Entry(name,"",Map.copyOf(values),System.currentTimeMillis());
    }
    private static boolean sparse(String key) { return OPTIONAL.contains(key) || EXTRA.matcher(key).matches(); }
    /** The settings with this config. What it does not know stays as it is now. */
    static Properties merge(Entry entry,Properties current) {
        var result=new Properties();
        result.putAll(current);
        // Sparse keys disappear when an item is reset, a widget unpinned or a stack rejoined.
        result.keySet().removeIf(k->sparse((String)k));
        result.putAll(entry.values);
        return result;
    }
    /** Whether applying this config would change nothing. */
    static boolean same(Entry entry,Properties current) {
        return settled(merge(entry,current)).equals(settled(current));
    }
    private static Properties settled(Properties values) {
        var result=new Properties();
        result.putAll(values);
        PLACES.forEach((id,keys)->{ if (values.containsKey("attach."+id)) keys.forEach(result::remove); });
        return result;
    }

    static Library read(Path file,Properties schema) throws IOException {
        var library=new Library(new ArrayList<>(),new ArrayList<>());
        if (Files.notExists(file)) return library;
        var stored=new Properties();
        try {
            if (Files.size(file)>16*1024*1024) throw new IllegalArgumentException("Too large");
            try (var in=Files.newInputStream(file)) { stored.load(in); }
        } catch (IllegalArgumentException e) {
            // Nothing in it can be read. It is kept beside the new one.
            var aside=file.resolveSibling("nova-visuals-configs.broken");
            Files.copy(file,aside,java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            System.err.println("[Nova Visuals] Unreadable configs are now in "+aside+": "+e);
            return library;
        }
        var json=new Gson();
        for (int i=0;i<LIMIT;i++) take(stored.getProperty("config."+i),schema,json,library);
        // Another version may understand them again.
        for (int i=0;i<LIMIT;i++) take(stored.getProperty("unread."+i),schema,json,library);
        return library;
    }
    private static void take(String line,Properties schema,Gson json,Library library) {
        if (line==null) return;
        try {
            var entry=json.fromJson(line,Entry.class);
            if (entry==null || library.entries.size()>=LIMIT) throw new IllegalArgumentException("No config");
            library.entries.add(checked(entry.name,entry.code==null?"":entry.code,entry.values,schema,Math.max(0,entry.saved),false));
        } catch (JsonParseException | IllegalArgumentException e) {
            library.unread.add(line);
            System.err.println("[Nova Visuals] A config cannot be read: "+e);
        }
    }
    static Properties store(List<Entry> entries,List<String> unread) {
        var stored=new Properties();
        var json=new Gson();
        for (int i=0;i<entries.size();i++) stored.setProperty("config."+i,json.toJson(entries.get(i)));
        for (int i=0;i<unread.size() && i<LIMIT;i++) stored.setProperty("unread."+i,unread.get(i));
        return stored;
    }
}
