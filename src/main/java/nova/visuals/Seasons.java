package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.opengl.GlBuffer;
import com.mojang.renderpearl.backend.opengl.GlSampler;
import com.mojang.renderpearl.backend.opengl.GlTextureView;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.opengl.GL31C;
import org.lwjgl.opengl.GL32C;
import org.lwjgl.opengl.GL33C;
import org.lwjgl.opengl.GL45C;

/**
 * Snow and autumn inside of a shader pack. They change the color of the blocks in the pack's own program, before it does the light, so its sun,
 * its shadows and its fog fall on them as on everything else. The place comes from before the pack moves the leaves, so what lies on a leaf moves with it.
 * Only a second program of the blocks has it, which is made beside the game. Without a season the pack runs its own one, as fast as ever.
 */
final class Seasons {
    /** Places on the graphics card that neither the game nor a pack uses. */
    private static final int BLOCK=70,UNIT=74;
    private static final Pattern PICTURE=Pattern.compile("\\b(\\w+)\\s*\\(\\s*(?:tex|gtexture|gcolor)\\s*,");
    /** What the shaders of the weather call their own. A pack may use the same names for something else. */
    private static final Pattern OWN=Pattern.compile("(?<![.\\w])(ToClip|ToWorld|Eye|Fall|Wind|Amount|Air|Above|Flakes|Screen|Trace|Drift|Lamp|Measure|Leaf|Autumn|Ground|Noise|Prints|Column|column|floor0|roof|"
            +"noise|noise0|hash|hash3|seasonOf|leafColor|grassColor|unproject|light|done|tinge|greenness|Spot|Face|Tint|over)\\b");
    private static String code,name;
    /** Whether the blocks should have a season, whether their second programs are there, and whether the blocks of this frame were drawn with them. */
    static boolean wanted,ready,seen;

    private Seasons() {}

    // ---- The code. Any thread ----
    /** The same text with the seasons in it, when it is one that can have them. */
    static String into(String vertex,String fragment,String text) {
        if (!vertex.contains("vec4 getVertexPosition()") || !vertex.contains("_vert_color") || !PICTURE.matcher(fragment).find()) return text;
        // A driver takes 32 pictures in one program. One that is too full would be lost with everything in it.
        if (Pattern.compile("(?m)^\\s*(?:layout\\s*\\([^)]*\\)\\s*)?uniform\\s+\\w*sampler").matcher(fragment).results().count()>26) return text;
        String own=code();
        if (own==null) return text;
        int begin=begin(text);
        int main=text.lastIndexOf("void main()");
        if (main<0) return text;
        if (text.equals(vertex)) {
            int end=text.lastIndexOf('}');
            return text.substring(0,begin)+"out vec3 nova_At;\nout vec3 nova_Own;\n"+text.substring(begin,end)+"\n\tnova_At = getVertexPosition().xyz;\n\tnova_Own = _vert_color.rgb;\n}\n";
        }
        int open=text.indexOf('{',main)+1;
        String rest=text.substring(begin,open)+"\n\tnova_season();\n"+text.substring(open);
        var out=new StringBuilder(text.length()+own.length()+400).append(text,0,begin).append("#extension GL_ARB_shading_language_420pack : enable\n").append(own);
        int at=0;
        for (var m=PICTURE.matcher(rest);m.find(at);) {
            int end=m.end();
            // A pack may look at the picture of the blocks through a function of its own.
            if (m.group(1).startsWith("texture") || m.group(1).equals("texelFetch") || Pattern.compile("\\bvec4\\s+"+m.group(1)+"\\s*\\(").matcher(rest).find()) {
                for (int deep=1;deep>0 && end<rest.length();end++) deep+=rest.charAt(end)=='('?1:rest.charAt(end)==')'?-1:0;
                out.append(rest,at,m.start()).append("nova_painted(").append(rest,m.start(),end).append(')');
            } else out.append(rest,at,end);
            at=end;
        }
        return out.append(rest,at,rest.length()).toString();
    }
    /** After the version and the extensions. */
    private static int begin(String text) {
        int at=0;
        for (int from=0;from<text.length();) {
            int end=text.indexOf('\n',from);
            if (end<0) break;
            String line=text.substring(from,end).strip();
            if (line.startsWith("#version") || line.startsWith("#extension")) at=end+1;
            else if (!line.isEmpty()) break;
            from=end+1;
        }
        return at;
    }
    private static synchronized String code() {
        if (code!=null) return code.isEmpty()?null:code;
        try {
            String all="#define PACK\nin vec3 nova_At;\nin vec3 nova_Own;\nvec3 Spot,Face,Tint;\nvec4 over;\n"+file("weather.glsl")
                    +file("weather_autumn.fsh").replace("void main()","void nova_autumn()")
                    +file("weather_cover.fsh").replace("void main()","void nova_snow()").replace("fragColor=","over=");
            // Neither of them may drop the pixel of the pack.
            all=all.replace("discard;","return;")
                    .replace("layout(std140) uniform Weather","layout(std140,binding="+BLOCK+") uniform nova_WeatherNAME")
                    .replace("uniform sampler2D Ground;","layout(binding="+UNIT+") uniform sampler2D Ground;")
                    .replace("uniform sampler2D Noise;","layout(binding="+(UNIT+1)+") uniform sampler2D Noise;")
                    .replace("uniform sampler2D Prints;","layout(binding="+(UNIT+2)+") uniform sampler2D Prints;")
                    +file("weather_pack.glsl")+"#undef PACK\n";
            all=OWN.matcher(all).replaceAll("nova_$1");
            // Another version of the mod may have left another code in a pack that still runs.
            name="nova_Weather"+Integer.toHexString(all.hashCode());
            code=all.replace("nova_WeatherNAME",name);
        } catch (IOException e) {
            System.err.println("[Nova Visuals] The seasons stay outside of the shaders: "+e);
            code="";
        }
        return code.isEmpty()?null:code;
    }
    private static String file(String name) throws IOException {
        try (var in=Seasons.class.getResourceAsStream("/assets/nova_visuals/shaders/core/"+name)) {
            if (in==null) throw new IOException("no "+name);
            return new String(in.readAllBytes(),StandardCharsets.UTF_8).replaceAll("(?m)^#(version|extension|include).*$","")+"\n";
        }
    }

    // ---- The drawing. Render thread ----
    private static boolean held;
    private static long needed;
    /** Before the blocks of every frame. The stage is null without a pack, and dresses is false when nothing lies on the blocks. */
    static void frame(WeatherStage stage,boolean dresses) {
        seen=ready=false;
        wanted=stage!=null && dresses;
        if (!wanted && !held) return;
        long now=System.nanoTime();
        if (wanted) needed=now;
        // The second programs wait a minute for the next snow.
        else if (now-needed>60_000_000_000L) {
            close();
            return;
        }
        held=true;
        boolean all=IrisBridge.twins();
        if (!wanted || !all || !(RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST) instanceof GlSampler near)) return;
        ready=true;
        block(stage.block());
        picture(0,stage.ground.view(),near);
        picture(1,stage.clumps(),(GlSampler)RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR,true));
        picture(2,stage.printed(),(GlSampler)RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR));
    }
    private static void block(GpuBuffer some) { GL30C.glBindBufferBase(GL31C.GL_UNIFORM_BUFFER,BLOCK,((GlBuffer)some).handle()); }
    private static void picture(int i,GpuTextureView view,GpuSampler how) {
        int id=((GlTextureView)view).glId();
        if (GL.getCapabilities().OpenGL45) GL45C.glBindTextureUnit(UNIT+i,id);
        else {
            int was=GL11C.glGetInteger(GL32C.GL_ACTIVE_TEXTURE);
            GL32C.glActiveTexture(GL32C.GL_TEXTURE0+UNIT+i);
            GL11C.glBindTexture(GL11C.GL_TEXTURE_2D,id);
            GL32C.glActiveTexture(was);
        }
        GL33C.glBindSampler(UNIT+i,((GlSampler)how).getId());
    }
    static void close() {
        if (held) IrisBridge.part();
        held=wanted=ready=seen=false;
    }
}
