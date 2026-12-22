import javax.imageio.ImageIO; import java.io.File; import java.awt.image.BufferedImage;
class ShotDiff { public static void main(String[] a) throws Exception {
  // dir, old tag, new tag, crop x y w h, tolerance
  var dir=new File(a[0]); int X=Integer.parseInt(a[3]),Y=Integer.parseInt(a[4]),W=Integer.parseInt(a[5]),H=Integer.parseInt(a[6]),T=Integer.parseInt(a[7]);
  var names=dir.list((d,n)->n.startsWith("minimap-"+a[1]+"-")); java.util.Arrays.sort(names);
  for(var n:names) { var f=new File(dir,n.replace("-"+a[1]+"-","-"+a[2]+"-")); if(!f.exists()) { System.out.println("missing "+f.getName()); continue; }
    var p=ImageIO.read(new File(dir,n)); var q=ImageIO.read(f); int c=0,l=9999,t=9999,r=-1,b=-1,max=0;
    for(int y=Y;y<Y+H;y++) for(int x=X;x<X+W;x++) { if(y>930 && x<560) continue; // live FPS readout
      int u=p.getRGB(x,y),v=q.getRGB(x,y),d=0; for(int k=0;k<24;k+=8) d=Math.max(d,Math.abs((u>>k&255)-(v>>k&255)));
      max=Math.max(max,d); if(d>T) { c++; l=Math.min(l,x); t=Math.min(t,y); r=Math.max(r,x); b=Math.max(b,y); } }
    System.out.printf("%-28s diff>%d: %6d  max %3d  %s%n",n.replace("minimap-"+a[1]+"-","").replace(".png",""),T,c,max,c==0?"":l+","+t+" .. "+r+","+b); } } }
