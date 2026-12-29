package nova.visuals;

import com.google.gson.Gson;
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
    static final int LIMIT=64;
    private static final Pattern CODE=Pattern.compile("[A-F0-9]{16}");
    private static final Pattern NAME=Pattern.compile("[\\p{L}\\p{M}\\p{N} _().+\\-]{1,32}");
    private static final Pattern CARD=Pattern.compile("Nova Config (NOVA-[A-F0-9]{4}(?:-[A-F0-9]{4}){3}) (.+)");
    private static final Pattern EXTRA=Pattern.compile("(?:screenPin|attach|potions\\.split|view_model\\.item\\.(?:main|off))\\.[a-zA-Z0-9_.:/-]{1,100}");
    private static final Set<String> OPTIONAL=Set.of("blockOutline.color","notifications.x","notifications.y");
    private static final Set<String> DECIMALS=Set.of("inventoryX","inventoryY","armorX","armorY","x","y",
            "notifications.x","notifications.y","minimap.x","minimap.y","watermark.x","watermark.y","cooldowns.x","cooldowns.y");
    record Entry(String name,String code,Map<String,String> values) {}
    record Card(String code,String name) {}

    static boolean validName(String name) {
        return name!=null && !name.isBlank() && NAME.matcher(name).matches();
    }
    static String code(String text) {
        if (text==null || text.length()>40) return "";
        String key=text.strip().toUpperCase(Locale.ROOT).replace("-","").replace(" ","");
        if (key.startsWith("NOVA")) key=key.substring(4);
        return CODE.matcher(key).matches()?key:"";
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

    /** The current visual writers define the accepted keys. Never merge arbitrary remote properties. */
    static Entry checked(String name,String id,Map<String,String> input,Properties schema) {
        if (!validName(name) || id==null || !id.isEmpty() && !CODE.matcher(id).matches()
                || input==null || input.size()>1500 || !input.containsKey("inventory") || !input.containsKey("widgetBlur"))
            throw new IllegalArgumentException();
        var values=new HashMap<String,String>();
        for (var item:input.entrySet()) {
            String key=item.getKey(),value=item.getValue();
            String sample=schema.getProperty(key);
            if (sample==null && !OPTIONAL.contains(key) && !EXTRA.matcher(key).matches()) continue;
            if (value==null || value.length()>(key.equals("crosshair.drawing")?5000:256)
                    || value.contains("NaN") || value.contains("Infinity")) throw new IllegalArgumentException();
            if ("true".equals(sample) || "false".equals(sample)) {
                if (!value.equals("true") && !value.equals("false")) throw new IllegalArgumentException();
            } else if (DECIMALS.contains(key)) {
                if (!Double.isFinite(Double.parseDouble(value))) throw new IllegalArgumentException();
            } else if (sample!=null && !sample.isEmpty() && (sample.charAt(0)=='-' || Character.isDigit(sample.charAt(0)))
                    && sample.indexOf(',')<0 && !key.equals("crosshair.drawing")) {
                Integer.parseInt(value);
            }
            values.put(key,value);
        }
        return new Entry(name,id,Map.copyOf(values));
    }

    static Entry capture(String name,Properties visual) {
        var values=new HashMap<String,String>();
        visual.forEach((k,v)->values.put((String)k,(String)v));
        return new Entry(name,"",Map.copyOf(values));
    }
    private static boolean sparse(String key) {
        return key.startsWith("screenPin.") || key.startsWith("attach.") || key.startsWith("potions.split.") || key.startsWith("view_model.item.");
    }
    static Properties merge(Entry entry,Properties current) {
        var result=new Properties();
        result.putAll(current);
        // Sparse keys disappear when an item is reset, a widget unpinned or a stack rejoined.
        result.keySet().removeIf(k->OPTIONAL.contains(k) || sparse((String)k));
        result.putAll(entry.values);
        return result;
    }

    static List<Entry> read(Path file,Properties schema) throws IOException {
        var entries=new ArrayList<Entry>();
        if (Files.notExists(file)) return entries;
        if (Files.size(file)>16*1024*1024) throw new IOException("Config library too large");
        var stored=new Properties();
        try (var in=Files.newInputStream(file)) { stored.load(in); }
        var json=new Gson();
        for (int i=0;i<LIMIT;i++) {
            String line=stored.getProperty("config."+i);
            if (line==null) continue;
            var entry=json.fromJson(line,Entry.class);
            entries.add(checked(entry.name,entry.code,entry.values,schema));
        }
        return entries;
    }
    static Properties store(List<Entry> entries) {
        var stored=new Properties();
        var json=new Gson();
        for (int i=0;i<entries.size();i++) stored.setProperty("config."+i,json.toJson(entries.get(i)));
        return stored;
    }
}
