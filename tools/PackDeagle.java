import com.google.gson.*;
import java.awt.*;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import javax.imageio.*;

/** Turns desert_eagle.glb by ELIZION (CC-BY-4.0, see CREDITS.txt) into the small files of the mod.
 * java -cp gson.jar tools/PackDeagle.java desert_eagle.glb src/main/resources/assets/nova_visuals/deagle [picture.png] */
public class PackDeagle {
    /** Units of the model to sixteenths of a block, with the barrel along x. */
    static final double SCALE=.36,X=3.3,Y=-7.65;
    /** The bones, as in ExecutionScene. */
    static final int GUN=13,SLIDE=14,HAMMER=15,BRASS=16;
    /** Where the hammer turns, in the units of the model: up and along the barrel. */
    static final double[] PIN={21.62,-12.75};
    /** Where the material of each number lies in the atlas, and how large. */
    static final int WIDE=2048,TALL=1536;
    static final int[][] PLACE={{0,0,1024},{1024,0,1024},{0,1024,512},{512,1024,256}};

    static JsonObject json;
    static ByteBuffer data;
    record Vertex(double[] p,double[] n,double u,double v,int code) {}
    static final List<Vertex> vertices=new ArrayList<>();
    static final List<Integer> indices=new ArrayList<>();

    static double[] times(double[] a,double[] b) {
        var o=new double[16];
        for (int c=0;c<4;c++) for (int r=0;r<4;r++) for (int k=0;k<4;k++) o[c*4+r]+=a[k*4+r]*b[c*4+k];
        return o;
    }
    static float[] floats(int accessor,int size) {
        var a=json.getAsJsonArray("accessors").get(accessor).getAsJsonObject();
        var view=json.getAsJsonArray("bufferViews").get(a.get("bufferView").getAsInt()).getAsJsonObject();
        int at=num(view,"byteOffset")+num(a,"byteOffset"),stride=view.has("byteStride")?num(view,"byteStride"):4*size,n=num(a,"count");
        var out=new float[n*size];
        for (int i=0;i<n;i++) for (int k=0;k<size;k++) out[i*size+k]=data.getFloat(at+i*stride+4*k);
        return out;
    }
    static int num(JsonObject o,String key) { return o.has(key)?o.get(key).getAsInt():0; }
    static void walk(int index,double[] above,boolean slide) {
        var node=json.getAsJsonArray("nodes").get(index).getAsJsonObject();
        var own=above;
        if (node.has("matrix")) {
            var m=new double[16];
            for (int i=0;i<16;i++) m[i]=node.getAsJsonArray("matrix").get(i).getAsDouble();
            own=times(above,m);
        }
        String name=node.get("name").getAsString();
        slide|=name.equals("Group001");
        if (node.has("mesh")) add(name,json.getAsJsonArray("meshes").get(num(node,"mesh")).getAsJsonObject(),own,slide);
        if (node.has("children")) for (var child:node.getAsJsonArray("children")) walk(child.getAsInt(),own,slide);
    }
    static void add(String name,JsonObject mesh,double[] m,boolean slide) {
        // The bullet itself is inside of somebody.
        if (name.startsWith("Bullet_low")) return;
        int bone=name.startsWith("BulletCase")?BRASS:name.startsWith("Hammer")?HAMMER:slide?SLIDE:GUN;
        // What a painted gun has in another color.
        boolean painted=name.matches("(Barrel|Slide|Frame|BackPart|SlidePart)_low.*");
        for (var part:mesh.getAsJsonArray("primitives")) {
            var p=part.getAsJsonObject();
            var at=p.getAsJsonObject("attributes");
            float[] place=floats(num(at,"POSITION"),3),normal=floats(num(at,"NORMAL"),3),uv=floats(num(at,"TEXCOORD_0"),2);
            int first=vertices.size(),material=num(p,"material");
            double lowU=9,highU=-9,lowV=9,highV=-9;
            var low=new double[]{1e9,1e9,1e9};
            var high=new double[]{-1e9,-1e9,-1e9};
            for (int i=0;i<place.length/3;i++) {
                var w=new double[3];
                var n=new double[3];
                for (int r=0;r<3;r++) {
                    for (int c=0;c<3;c++) {
                        w[r]+=m[c*4+r]*place[3*i+c];
                        n[r]+=m[c*4+r]*normal[3*i+c];
                    }
                    w[r]+=m[12+r];
                }
                double x=w[2]*SCALE+X,y=w[1]*SCALE+Y,z=-w[0]*SCALE;
                if (bone==HAMMER) { x=(w[2]-PIN[1])*SCALE; y=(w[1]-PIN[0])*SCALE; }
                if (bone==BRASS) { x=(w[2]-.675-1.63)*SCALE; y=(w[1]-17.706)*SCALE; }
                var q=new double[]{x,y,z};
                for (int k=0;k<3;k++) { low[k]=Math.min(low[k],q[k]); high[k]=Math.max(high[k],q[k]); }
                double length=Math.sqrt(n[0]*n[0]+n[1]*n[1]+n[2]*n[2]),u=uv[2*i],v=uv[2*i+1];
                if (u<-1e-3) u++;
                lowU=Math.min(lowU,u); highU=Math.max(highU,u); lowV=Math.min(lowV,v); highV=Math.max(highV,v);
                var to=PLACE[material];
                vertices.add(new Vertex(q,new double[]{n[2]/length,n[1]/length,-n[0]/length},(to[0]+u*to[2])/WIDE,(to[1]+v*to[2])/TALL,bone+32*(painted?0:1)));
            }
            var a=json.getAsJsonArray("accessors").get(num(p,"indices")).getAsJsonObject();
            int from=num(json.getAsJsonArray("bufferViews").get(num(a,"bufferView")).getAsJsonObject(),"byteOffset")+num(a,"byteOffset"),kind=num(a,"componentType");
            for (int i=0;i<num(a,"count");i++) indices.add(first+(kind==5125?data.getInt(from+4*i):data.getShort(from+2*i)&65535));
            System.out.printf(Locale.ROOT,"%-28s bone %d  x %.2f..%.2f  y %.2f..%.2f  z %.2f..%.2f  uv %.2f..%.2f %.2f..%.2f%n",name,bone,low[0],high[0],low[1],high[1],low[2],high[2],lowU,highU,lowV,highV);
        }
    }
    static BufferedImage image(JsonObject texture) throws IOException {
        int source=num(json.getAsJsonArray("textures").get(num(texture,"index")).getAsJsonObject(),"source");
        var view=json.getAsJsonArray("bufferViews").get(num(json.getAsJsonArray("images").get(source).getAsJsonObject(),"bufferView")).getAsJsonObject();
        var bytes=new byte[num(view,"byteLength")];
        data.get(num(view,"byteOffset"),bytes);
        var raw=ImageIO.read(new ByteArrayInputStream(bytes));
        System.out.println("picture "+source+" "+raw.getWidth()+"x"+raw.getHeight()+" type "+raw.getType());
        return raw;
    }
    /** The mean of every square, channel after channel, without any change of brightness. */
    static int[][] small(BufferedImage in,int size) {
        int step=in.getWidth()/size;
        var raster=in.getRaster();
        int bands=raster.getNumBands(),depth=raster.getSampleModel().getSampleSize(0)-8;
        var out=new int[3][size*size];
        var row=new int[in.getWidth()*bands*step];
        for (int y=0;y<size;y++) {
            raster.getPixels(0,y*step,in.getWidth(),step,row);
            for (int x=0;x<size;x++) for (int c=0;c<3;c++) {
                long sum=0;
                for (int j=0;j<step;j++) for (int i=0;i<step;i++) sum+=row[(j*in.getWidth()+x*step+i)*bands+Math.min(c,bands-1)]>>depth;
                out[c][y*size+x]=(int)((sum+step*step/2)/(step*step));
            }
        }
        return out;
    }
    public static void main(String[] args) throws Exception {
        var file=ByteBuffer.wrap(Files.readAllBytes(Path.of(args[0]))).order(ByteOrder.LITTLE_ENDIAN);
        int length=file.getInt(12);
        json=JsonParser.parseString(new String(file.array(),20,length,"UTF-8")).getAsJsonObject();
        data=file.slice(28+length,file.capacity()-28-length).order(ByteOrder.LITTLE_ENDIAN);
        var one=new double[]{1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1};
        walk(0,one,false);
        var out=Path.of(args[1]);
        Files.createDirectories(out);
        var mesh=ByteBuffer.allocate(8+36*vertices.size()+4*indices.size()).order(ByteOrder.LITTLE_ENDIAN);
        mesh.putInt(vertices.size()).putInt(indices.size());
        for (var v:vertices) {
            for (double d:v.p) mesh.putFloat((float)d);
            mesh.putFloat((float)v.u).putFloat((float)v.v);
            for (double d:v.n) mesh.putFloat((float)d);
            mesh.putFloat(v.code);
        }
        for (int i:indices) mesh.putInt(i);
        Files.write(out.resolve("deagle.mesh"),mesh.array());

        var color=new BufferedImage(WIDE,TALL,BufferedImage.TYPE_INT_RGB);
        // Four grey pictures in one, because a JPEG keeps grey sharp: the normal to the right and up, below them roughness and metal.
        var detail=new BufferedImage(2*WIDE,2*TALL,BufferedImage.TYPE_BYTE_GRAY);
        for (int i=0;i<4;i++) {
            var material=json.getAsJsonArray("materials").get(i).getAsJsonObject();
            var pbr=material.getAsJsonObject("pbrMetallicRoughness");
            int size=PLACE[i][2];
            int[][] base=small(image(pbr.getAsJsonObject("baseColorTexture")),size),rough=small(image(pbr.getAsJsonObject("metallicRoughnessTexture")),size),normal=small(image(material.getAsJsonObject("normalTexture")),size);
            for (int k=0;k<size*size;k++) {
                int x=PLACE[i][0]+k%size,y=PLACE[i][1]+k/size;
                color.setRGB(x,y,base[0][k]<<16|base[1][k]<<8|base[2][k]);
                var grey=detail.getRaster();
                grey.setSample(x,y,0,normal[0][k]);
                grey.setSample(x+WIDE,y,0,normal[1][k]);
                grey.setSample(x,y+TALL,0,rough[1][k]);
                grey.setSample(x+WIDE,y+TALL,0,rough[2][k]);
            }
        }
        jpeg(color,out.resolve("color.jpg"),.93f);
        jpeg(detail,out.resolve("detail.jpg"),.92f);
        System.out.println(vertices.size()+" corners, "+indices.size()/3+" triangles");
        if (args.length>2) picture(color,Path.of(args[2]));
    }
    static void jpeg(BufferedImage image,Path file,float quality) throws IOException {
        var writer=ImageIO.getImageWritersByFormatName("jpg").next();
        var how=writer.getDefaultWriteParam();
        how.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        how.setCompressionQuality(quality);
        Files.deleteIfExists(file);
        try (var to=ImageIO.createImageOutputStream(file.toFile())) {
            writer.setOutput(to);
            writer.write(null,new IIOImage(image,null,null),how);
        }
        writer.dispose();
    }
    /** A look from the right side, the hammer in green, and from the left with the slide pushed back. */
    static void picture(BufferedImage color,Path file) throws IOException {
        int w=1400,h=1700;
        var image=new BufferedImage(w,h,BufferedImage.TYPE_INT_RGB);
        for (int view=0;view<2;view++) {
            var depth=new double[w*h];
            Arrays.fill(depth,-1e9);
            for (int t=0;t<indices.size();t+=3) {
                var c=new Vertex[]{vertices.get(indices.get(t)),vertices.get(indices.get(t+1)),vertices.get(indices.get(t+2))};
                int bone=c[0].code%32;
                if (bone==BRASS) continue;
                var s=new double[3][3];
                for (int k=0;k<3;k++) {
                    double x=c[k].p[0],y=c[k].p[1],z=c[k].p[2];
                    if (bone==HAMMER) { x+=(PIN[1]*SCALE+X); y+=PIN[0]*SCALE+Y; }
                    if (bone==SLIDE && view==1) x-=2.2;
                    s[k][0]=view==0?60+(x+4.5)*105:w-60-(x+4.5)*105;
                    s[k][1]=450+view*830-y*105;
                    s[k][2]=view==0?z:-z;
                }
                double area=(s[1][0]-s[0][0])*(s[2][1]-s[0][1])-(s[2][0]-s[0][0])*(s[1][1]-s[0][1]);
                if (Math.abs(area)<1e-9) continue;
                int x0=(int)Math.max(0,Math.min(s[0][0],Math.min(s[1][0],s[2][0]))),x1=(int)Math.min(w-1,Math.max(s[0][0],Math.max(s[1][0],s[2][0])));
                int y0=(int)Math.max(0,Math.min(s[0][1],Math.min(s[1][1],s[2][1]))),y1=(int)Math.min(h-1,Math.max(s[0][1],Math.max(s[1][1],s[2][1])));
                for (int y=y0;y<=y1;y++) for (int x=x0;x<=x1;x++) {
                    double b=((x-s[0][0])*(s[2][1]-s[0][1])-(s[2][0]-s[0][0])*(y-s[0][1]))/area,d=((s[1][0]-s[0][0])*(y-s[0][1])-(x-s[0][0])*(s[1][1]-s[0][1]))/area,a=1-b-d;
                    if (a<0 || b<0 || d<0) continue;
                    double z=a*s[0][2]+b*s[1][2]+d*s[2][2];
                    if (z<=depth[y*w+x]) continue;
                    depth[y*w+x]=z;
                    double u=a*c[0].u+b*c[1].u+d*c[2].u,v=a*c[0].v+b*c[1].v+d*c[2].v;
                    int rgb=color.getRGB(Math.clamp((int)(u*WIDE),0,WIDE-1),Math.clamp((int)(v*TALL),0,TALL-1));
                    double light=.75+.5*(a*c[0].n[1]+b*c[1].n[1]+d*c[2].n[1])+.35*Math.abs(a*c[0].n[2]+b*c[1].n[2]+d*c[2].n[2]);
                    int r=(int)Math.min(255,(rgb>>16&255)*light),g=(int)Math.min(255,(rgb>>8&255)*light+(bone==HAMMER?70:0)),e=(int)Math.min(255,(rgb&255)*light);
                    image.setRGB(x,y,r<<16|g<<8|e);
                }
            }
        }
        ImageIO.write(image,"png",file.toFile());
    }
}
