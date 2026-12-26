package nova.visuals;

import java.util.Properties;
import static nova.visuals.EnemyEvents.Event.*;
import static nova.visuals.TargetCard.*;

/** Card state, saved controls and projected bounds without a server or a graphics context. */
public final class TargetCardTest {
    private static final long SECOND=1_000_000_000L;

    public static void main(String[] args) {
        EnemyEvents events=new EnemyEvents();
        assert events.state(0,20,0,20,false,null)==IDLE;
        // The number of health points comes after the hit, or shortly before it.
        events.hit(SECOND);
        assert events.state(SECOND+1,16,0,20,false,null)==FIGHT;
        assert events.dealt()==4;
        assert events.state(2*SECOND-1,13.5f,0,20,false,null)==FIGHT;
        events.hit(2*SECOND);
        assert events.state(2*SECOND,13.5f,0,20,false,null)==COMBO;
        assert events.hits()==2 && events.dealt()==6.5f;
        // The combo is more important than a low target, and it ends when the target hits back.
        events.hit(3*SECOND);
        assert events.state(3*SECOND,3,0,20,false,null)==COMBO;
        events.hurt(3*SECOND+1);
        assert events.state(3*SECOND+2,3,0,20,false,null)==LOW;
        assert events.hits()==0 && events.dealt()==0;
        assert events.state(3*SECOND+3,3,0,20,true,null)==DANGER;
        assert events.state(7*SECOND,3,0,20,true,null)==LOW;
        assert events.state(7*SECOND,3,0,20,false,APPLE)==APPLE;
        // Absorption is not health, and a hit takes it first.
        assert events.state(7*SECOND+1,3,4,20,false,null)==LOW;
        events.hit(8*SECOND);
        assert events.state(8*SECOND,3,0,20,false,null)==LOW && events.dealt()==4;
        // Slow healing is only food, quick healing is an event.
        for (int i=1;i<=4;i++) assert events.state((8+2*i)*SECOND,3+i,0,20,false,null)!=HEAL;
        for (int i=1;i<=3;i++) assert events.state(18*SECOND+i,7+i,0,20,false,null)==(i<3?IDLE:HEAL);
        events.flash(PEARL,19*SECOND);
        assert events.state(20*SECOND,10,0,20,false,null)==PEARL;
        events.flash(TOTEM,20*SECOND);
        assert events.state(21*SECOND,1,0,20,false,null)==TOTEM;
        assert events.state(23*SECOND,1,0,20,false,null)==LOW;
        events.clear();
        assert events.state(24*SECOND,20,0,20,false,null)==IDLE;
        events.hit(25*SECOND);
        events.hit(28*SECOND);
        assert events.state(28*SECOND,20,0,20,false,null)==FIGHT;
        // The clock of the computer may begin below zero.
        events.clear();
        events.hit(-50*SECOND);
        assert events.state(-50*SECOND+1,16,0,20,false,null)==FIGHT;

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
        // The editor only forgets the place.
        toggle(PING);
        behind=false;
        set(TURN,20);
        resetPlace();
        assert !show[PING] && !behind && values[TURN]==0;
        // Going back to the chosen side needs a little more room than leaving it.
        reset();
        dock=-1;
        place(1920,1080,960,540,236,3,1.8f,1);
        float need=shoulder+180*zoom+3;
        place(1920,1080,need-1,540,236,3,1.8f,1);
        assert x>need;
        place(1920,1080,need+20,540,236,3,1.8f,1);
        assert x>need;
        place(1920,1080,need+60,540,236,3,1.8f,1);
        assert x<need;
        // The largest card still fits onto the stage of the window.
        reset();
        set(SIZE,200);
        stage(696,200,348,120,190,2,1.8f,.8f);
        assert zoom*184<=200 && Math.abs(y-100)<.01f;
        set(SIZE,100);
        stage(696,200,460,120,190,2,1.8f,.8f);
        assert x+180*zoom<460-190*.5f && y+92*zoom<=200;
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
