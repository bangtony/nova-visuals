package nova.boot;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Properties;
import java.util.jar.JarFile;

/** What a JAR says about itself. Written by build.ps1. */
public record Build(String version,String hooks) {
    static final String FILE="nova/boot/build.properties";
    private static Build read(java.io.InputStream in) throws IOException {
        if(in==null) throw new IOException("no "+FILE);
        try(in) {
            var p=new Properties();
            p.load(in);
            return new Build(p.getProperty("version",""),p.getProperty("hooks",""));
        }
    }
    static Build of(Path jar) throws IOException {
        try(var file=new JarFile(jar.toFile())) {
            var entry=file.getEntry(FILE);
            return read(entry==null?null:file.getInputStream(entry));
        }
    }
    static Build own() {
        try { return read(Build.class.getResourceAsStream("/"+FILE)); }
        catch(IOException e) { return new Build("0.0.0",""); }
    }
    /** Compares the numbers of two versions such as 0.2.10. */
    public static boolean newer(String version,String than) {
        var a=version.split("[.+-]");
        var b=than.split("[.+-]");
        for(int i=0;i<3;i++) {
            int x=number(a,i),y=number(b,i);
            if(x!=y) return x>y;
        }
        return false;
    }
    private static int number(String[] parts,int i) {
        try { return i<parts.length?Integer.parseInt(parts[i]):0; }
        catch(NumberFormatException e) { return 0; }
    }
}
