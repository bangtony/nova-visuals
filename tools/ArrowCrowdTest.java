package nova.visuals;

/** Run with -ea. No Minecraft instance required. */
public final class ArrowCrowdTest {
    public static void main(String[] args) {
        for(double size:new double[]{.013,.0238,.026,.034,.052,.068}) {
            for(double orbit:new double[]{.10,.25,.325,.375}) {
                check(orbit,size,0);
                check(orbit,size,.015);
                check(orbit,size,.18);
            }
        }
        System.out.println("PASS dense 2D/3D arrows, radius and size limits, wrap and release");
    }

    private static void check(double orbit,double size,double spread) {
        var layout=new ArrowLayout();
        var positions=new ArrowLayout.Position[24];
        double[] x=new double[24],y=new double[24];
        for(int i=0;i<24;i++) positions[i]=new ArrowLayout.Position();
        for(int frame=0;frame<100;frame++) {
            double angle=2.9+frame*.006;
            layout.begin(1,orbit,size,.01);
            for(int i=0;i<24;i++) {
                double a=Math.IEEEremainder(angle+spread*Math.sin(i),Math.TAU);
                var p=positions[i];
                double oldShift=p.shift,oldRadius=p.radius;
                layout.place(p,a);
                assert p.radius-size*.63>.04 && p.radius+size*.63<.5 : p.radius;
                if(frame>0) {
                    assert Math.abs(p.radius-oldRadius)<1e-7 : "lane changed during rotation";
                    assert Math.abs(p.shift-oldShift)<1e-7 : "jump at wrap "+orbit+" / "+size+" / "+spread+" frame "+frame+" index "+i+" "+oldShift+" -> "+p.shift;
                }
                x[i]=p.radius*Math.cos(a+p.shift);
                y[i]=p.radius*Math.sin(a+p.shift);
                for(int j=0;j<i;j++) {
                    double distance=Math.hypot(x[i]-x[j],y[i]-y[j]);
                    assert distance>=1.35*size : orbit+" / "+size+" / "+spread+" gap "+distance+" at "+i+" and "+j;
                }
            }
        }
        var last=positions[23];
        for(int i=0;i<100;i++) {
            layout.begin(1,orbit,size,.01);
            layout.place(last,0);
        }
        assert Math.abs(last.radius-orbit)<1e-7 && Math.abs(last.shift)<1e-7;
    }
}
