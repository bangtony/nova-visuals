package nova.visuals;

import java.util.Properties;
import static nova.visuals.EnemyEvents.Event.*;
import static nova.visuals.TargetCard.*;

/** Card state, saved controls and projected bounds without a server or a graphics context. */
public final class TargetCardTest {
    private static final long SECOND=1_000_000_000L;

    public static void main(String[] args) {
        EnemyEvents events=new EnemyEvents();
        events.clear();
        assert events.state(0,20,20,false,null)==IDLE;
        events.hit(SECOND);
        assert events.state(SECOND,16,20,false,null)==FIGHT;
        events.hit(2*SECOND);
        assert events.state(2*SECOND,14,20,false,null)==COMBO;
        assert events.count().equals("x2");
        events.hurt(2*SECOND+1);
        events.hit(2*SECOND+2);
        assert events.state(2*SECOND+3,13,20,false,null)==FIGHT;
        assert events.state(3*SECOND,14,20,false,null)==HEAL;
        assert events.state(3*SECOND,14,20,true,null)==DANGER;
        assert events.state(6*SECOND,4,20,false,null)==LOW;
        assert events.state(6*SECOND,4,20,false,APPLE)==APPLE;
        events.flash(PEARL,6*SECOND);
        assert events.state(7*SECOND,4,20,false,null)==PEARL;
        events.flash(TOTEM,7*SECOND);
        assert events.state(8*SECOND,1,20,false,null)==TOTEM;
        assert events.state(9*SECOND,1,20,false,null)==LOW;
        events.clear();
        assert events.state(10*SECOND,20,20,false,null)==IDLE;
        events.hit(11*SECOND);
        events.hit(14*SECOND);
        assert events.state(14*SECOND,20,20,false,null)==FIGHT;

        var p=new Properties();
        load(p);
        assert !anchored;
        anchored=true;
        toggle(PING);
        set(SIDE,112);
        set(SIZE,142);
        save(p);
        reset();
        load(p);
        assert anchored && !show[PING] && values[SIDE]==112 && values[SIZE]==142;
        p.setProperty("enemy.Size","invalid");
        load(p);
        assert values[SIZE]==100;
        for (int i=0;i<EVENT;i++) if (show[i]) toggle(i);
        int fields=0;
        for(int i=0;i<EVENT;i++) if(show[i]) fields++;
        assert fields==1;
        reset();
        place(1920,1080,960,540,236,3,1.8f,1);
        assert x+zoom*180<960-100;
        place(1920,1080,40,540,236,3,1.8f,1);
        assert x>40+180*zoom;
        assert dock==0 && behind;
        dock=-1;
        save(p);
        reset();
        load(p);
        assert dock==-1 && behind;
        for (int size:new int[]{50,100,200}) {
            set(SIZE,size);
            place(1920,1080,960,540,236,3,1.8f,1);
            assert Math.abs(960-x-zoom*180-3-236*.55f+Math.min(24*zoom,59))<.01f;
            assert tuckedLeft() && snap(x)==-1 && snap(1920-x)==1 && snap(960)==0;
            place(1920,1080,80,540,236,3,1.8f,1);
            assert x>80 && dock==-1 && !tuckedLeft();
        }
        dock=1;
        behind=false;
        save(p);
        reset();
        load(p);
        place(1920,1080,960,540,236,3,1.8f,1);
        assert dock==1 && !behind && x-180*zoom>960+236*.38f;
        p.setProperty("enemy.attach","invalid");
        load(p);
        assert dock==0;
        reset();
        for(int param=0;param<values.length;param++) {
            set(param,Integer.MAX_VALUE);
            assert values[param]==MAX[param];
            set(param,Integer.MIN_VALUE);
            assert values[param]==MIN[param];
        }
        for (int size:new int[]{50,200}) for(int turn:new int[]{-30,0,30})
        for(int side:new int[]{-300,300}) for(int pitch:new int[]{0,45})
        for(int depth:new int[]{-150,150}) for(int height:new int[]{-120,300}) {
            set(SIZE,size);set(TURN,turn);set(TILT,pitch);set(SIDE,side);set(DEPTH,depth);set(HEIGHT,height);
            place(960,540,40,50,145,2,1.8f,.5f);
            for (float dx:new float[]{-180,180}) for(float dy:new float[]{-92,56}) {
                double px=x+zoom*(dx*Math.cos(angle)-dy*tilt*Math.sin(angle));
                double py=y+zoom*(dx*Math.sin(angle)+dy*tilt*Math.cos(angle));
                assert px>=0 && px<=960 && py>=0 && py<=540;
            }
        }
        System.out.println("Target card passed");
    }
}
