package nova.visuals;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipInputStream;
import nova.visuals.ShaderPack.Refusal;

/** Opens the archive of a shader pack and refuses everything that is none. Worker threads only. */
final class ShaderReader {
    static final long BIGGEST=96L<<20;
    private static final long TEXT=4L<<20,ALL=192L<<20;

    private ShaderReader() {}

    static ShaderPack read(String file,byte[] bytes) throws IOException {
        if (bytes.length==0) throw new Refusal("This file is empty.");
        if (bytes.length>BIGGEST) throw new Refusal("This file is too large.");
        if (bytes.length<4 || bytes[0]!='P' || bytes[1]!='K') throw new Refusal("Only finished shader packs fit here, as a ZIP archive or a folder.");
        var files=files(bytes);
        // Many archives have one folder around everything.
        for (String path:files.keySet()) if (path.matches("(?:[^/]+/)*shaders/(?:[^/]+/)?\\w+\\.[fvc]sh")) {
            String root=path.substring(0,path.startsWith("shaders/")?8:path.indexOf("/shaders/")+9);
            return WorldPack.read(file.replaceFirst("(?i)\\.zip$","").replace('_',' ').strip(),cut(files,root));
        }
        throw new Refusal("There is no shader pack in this file.");
    }
    static String string(byte[] bytes) {
        String s=new String(bytes,StandardCharsets.UTF_8).replace("\r\n","\n").replace('\r','\n');
        return s.startsWith("\ufeff")?s.substring(1):s;
    }
    private static Map<String,byte[]> files(byte[] zip) throws IOException {
        var files=new TreeMap<String,byte[]>();
        long all=0;
        try (var in=new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (java.util.zip.ZipEntry entry;(entry=in.getNextEntry())!=null;) {
                String name=entry.getName().replace('\\','/');
                if (entry.isDirectory() || !name.matches("(?i).*\\.(fsh|vsh|gsh|csh|tcs|tes|glsl|inc|h|txt|properties|lang)")) continue;
                byte[] bytes=in.readNBytes((int)TEXT);
                if ((all+=bytes.length)>ALL || files.size()>20000) throw new Refusal("This file is too large.");
                files.put(name,bytes);
            }
        } catch (IllegalArgumentException e) { throw new Refusal("This archive cannot be opened."); }
        return files;
    }
    private static Map<String,byte[]> cut(Map<String,byte[]> files,String root) {
        var inside=new TreeMap<String,byte[]>();
        for (var f:files.entrySet()) if (f.getKey().startsWith(root)) inside.put(f.getKey().substring(root.length()),f.getValue());
        return inside;
    }
    /** BLOOM_STRENGTH, bloomStrength and u_bloom_strength: Bloom strength. */
    static String pretty(String name) {
        String s=name.replaceFirst("^(?:u_|uniform_|cfg_|opt_|OPTION_|CONFIG_)(?=\\w)","").replaceAll("([a-z0-9])([A-Z])","$1 $2").replace('_',' ').strip();
        if (s.isEmpty()) return name;
        var out=new StringBuilder();
        for (String word:s.split("\\s+")) {
            boolean shorts=word.length()<=4 && word.equals(word.toUpperCase(Locale.ROOT)) && Set.of("AO","FXAA","TAA","SSAO","DOF","RGB","HDR","SSR","CRT","FOV","GI","AA","FPS","LUT","UV","HUD").contains(word);
            if (!out.isEmpty()) out.append(' ');
            out.append(shorts?word:out.isEmpty()?word.substring(0,1).toUpperCase(Locale.ROOT)+word.substring(1).toLowerCase(Locale.ROOT):word.toLowerCase(Locale.ROOT));
        }
        return out.toString();
    }
}
