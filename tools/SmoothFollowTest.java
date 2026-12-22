package nova.visuals;

import java.util.Properties;
import net.minecraft.world.phys.AABB;
import static nova.visuals.OutlinePanel.*;

public final class SmoothFollowTest {
    private static final AABB A=new AABB(0,0,0,1,1,1), B=new AABB(1,0,0,2,.5,1);
    private static double at100ms(int fps,int speed) {
        var m=new OutlineMotion();
        m.advance(A,0,speed);
        assert m.opacity()==0;
        m.advance(A,200_000_000,speed);
        double x=0;
        for(int i=1;i<=fps/10;i++) {
            var box=m.advance(B,200_000_000L+i*1_000_000_000L/fps,speed);
            assert box.minX>=x && box.minX<=1 && box.maxY>=.5;
            assert Math.abs(box.maxY-(1-.5*box.minX))<1e-6;
            x=box.minX;
        }
        return x;
    }
    public static void main(String[] args) {
        double mid=at100ms(60,100);
        assert mid>.4 && mid<.75;
        assert Math.abs(mid-at100ms(240,100))<1e-6;
        assert at100ms(60,25)<mid && at100ms(60,300)>mid;
        var m=new OutlineMotion();
        m.advance(A,0,100);
        assert m.advance(B,20_000_000,100).minX==0;
        double x=m.advance(B,120_000_000,100).minX;
        assert Math.abs(m.advance(A,121_000_000,100).minX-x)<.02;
        for (int i=1;i<=40;i++) m.advance(A,121_000_000+i*10_000_000L,100);
        assert m.advance(A,530_000_000,100).equals(A);
        assert m.advance(B,1_000_000_000,100).equals(B);
        m.reset();
        assert m.advance(A,1_010_000_000,100).equals(A);

        Properties p=new Properties();
        load(p);
        assert smooth && Param.FOLLOW.value==100;
        assert hit(687,FOLLOW_Y)==SMOOTH;
        assert hit(450,rowY(3))==TRACK+3;
        for(int i=5;i<10;i++) {
            assert hit(center(i),top(i)+60)==STYLE+i;
            assert (v(4095,i)/4&15)==i;
            mode=MODES[i];
            smooth=false;
            Param.FOLLOW.set(145);
            save(p);
            mode=null;
            smooth=true;
            Param.FOLLOW.set(30);
            load(p);
            assert mode==MODES[i] && !smooth && Param.FOLLOW.value==145;
        }
        System.out.println("Smooth Follow OK");
    }
}
