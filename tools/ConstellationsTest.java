package nova.visuals;

import java.util.Properties;

import static nova.visuals.TrailPanel.*;

/** Only the Constellations card, controls, persisted options and figure layout. Run with -ea. */
public final class ConstellationsTest {
    /** Progress of every star from the body to its place, as the shader computes it. */
    private static float[] place(ConstellationFigure figure,java.nio.ByteBuffer bytes,float now) {
        figure.write(bytes);
        var out=new float[figure.stars];
        int leave=(2*ConstellationFigure.MAX_STARS+ConstellationFigure.MAX_LINKS)*16;
        for(int i=0;i<out.length;i++)
            out[i]=ConstellationFigure.flight((now-bytes.getFloat(i*16+12))/ConstellationFigure.FLIGHT)
                    *(1-ConstellationFigure.ease((now-bytes.getFloat(leave+4*i))/1.15f));
        return out;
    }
    /** A sprinting enemy pulls the stars apart by different distances. They gather again when it stops. */
    private static void swarm(float dt) {
        var shape=new ConstellationFigure(5);
        for(int i=0;i<14;i++) shape.add((float)Math.cos(i*2.4)*.25f,(float)Math.sin(i*2.4)*.7f,.2f,0);
        var swarm=new ConstellationSwarm(9);
        swarm.step(shape,1,0,0,0,0,0,0,dt);
        float near=9,far=0,jump=0;
        float[] before=new float[14];
        for(float t=0;t<6;t+=dt) {
            float speed=t<3?5.6f:0;
            for(int i=0;i<14;i++) before[i]=swarm.x[i];
            swarm.step(shape,1,0,speed*dt,0,0,speed,0,dt);
            for(int i=0;i<14;i++) jump=Math.max(jump,Math.abs(swarm.x[i]-before[i])/dt);
            if(t<2.8f && t+dt>=2.8f) for(int i=0;i<14;i++) {
                float lag=shape.x[i]-swarm.x[i];
                near=Math.min(near,lag);
                far=Math.max(far,lag);
            }
        }
        assert near>.15f && far<1.4f && far>near*1.8f:"lag "+near+" to "+far;
        assert jump<14:"jerk "+jump;
        for(int i=0;i<14;i++) assert Math.hypot(swarm.x[i]-shape.x[i],swarm.z[i]-shape.z[i])<.03:"star "+i+" did not return";
        System.out.printf(java.util.Locale.ROOT,"swarm at %.0f fps: lag %.2f to %.2f blocks%n",1/dt,near,far);
    }
    public static void main(String[] args) {
        swarm(1/500f);
        swarm(1/60f);
        swarm(1/12f);
        int x=Menu.switchX(1),y=Menu.cellY(1);
        assert Menu.rowCount(Menu.COMBAT)==4;
        assert "Constellations".equals(Menu.featureAt(Menu.COMBAT,x,y+Menu.SWITCH_Y).title());
        assert Menu.controlAt(Menu.COMBAT,x,y+Menu.ACTION_Y)==Menu.ARMOR_GEAR;
        for(String query:new String[]{"Constellations","сузір","Shatter","Pearl Helper","перл","Widget size","Widget position"}) {
            var search=new MenuSearch();
            search.insert(query,1L);
            var hit=search.results.getFirst();
            int index=query.equals("Shatter")?2:query.equals("Pearl Helper")||query.equals("перл")?3:query.equals("Widget size")?4:query.equals("Widget position")?5:1;
            assert hit.page()==Menu.COMBAT && hit.index()==index:query+" "+hit;
        }

        Properties p=new Properties();
        Constellations.load(p);
        assert !Constellations.enabled && !Constellations.playersOnly && Constellations.style==0;
        Constellations.enabled=true;
        assert Constellations.select(Constellations.hit(JumpPulse.triggerX(1),Constellations.TARGET_Y)) && Constellations.playersOnly;
        for(int i=0;i<Constellations.STYLES.length;i++) {
            assert Constellations.select(Constellations.hit(TrailPanel.styleX(i),AuraPanel.tileY(i))) && Constellations.style==i;
            Constellations.color(0,0x112233+i);
            Constellations.color(1,0x445566+i);
        }
        assert Constellations.hit(182,Constellations.COLORS)==COLOR && Constellations.hit(380,Constellations.COLORS)==SWAP;
        for(int i=0;i<Constellations.PARAMS.length;i++) {
            var param=Constellations.PARAMS[i];
            int row=Constellations.rowY(i),id=Constellations.hit(AuroraPanel.START,row);
            assert id==TRACK+i && row+27<Constellations.HEIGHT;
            Constellations.drag(id,-100);
            assert param.value==param.min;
            Constellations.drag(id,900);
            assert param.value==param.max;
            assert Constellations.adjust(Constellations.hit(AuroraPanel.MINUS,row),-1) && param.value==param.max-param.step;
        }
        Constellations.save(p);
        Constellations.load(new Properties());
        Constellations.load(p);
        assert Constellations.enabled && Constellations.playersOnly && Constellations.style==2;
        for(int i=0;i<3;i++) assert Constellations.swatch(i,0)==0x112233+i && Constellations.swatch(i,1)==0x445566+i;
        for(var param:Constellations.PARAMS) assert param.value==param.max-param.step;
        assert Constellations.select(RESET) && Constellations.enabled && !Constellations.playersOnly && Constellations.style==2;
        for(var param:Constellations.PARAMS) assert param.value==param.initial;
        p.setProperty("constellations.stars","999");
        p.setProperty("constellations.style","-4");
        Constellations.load(p);
        assert Constellations.style==0 && Constellations.Param.STARS.value==ConstellationFigure.MAX_STARS;

        // Any fight must stay within the buffers and connect every star.
        var random=new java.util.Random(5);
        var bytes=java.nio.ByteBuffer.allocateDirect(ConstellationFigure.BYTES);
        for(int fight=0;fight<3000;fight++) {
            var figure=new ConstellationFigure(fight);
            int count=1+random.nextInt(ConstellationFigure.MAX_STARS);
            boolean same=fight%3==0;
            for(int i=0;i<count;i++) figure.add(same?0:random.nextFloat()-.5f,same?.1f:random.nextFloat()*2-1,.2f,i*.5f);
            assert figure.stars==count && figure.links<=ConstellationFigure.MAX_LINKS;
            figure.write(bytes);
            assert bytes.remaining()==ConstellationFigure.BYTES;
            boolean[] joined=new boolean[count];
            joined[0]=true;
            for(int i=0;i<figure.links;i++) {
                int at=(2*ConstellationFigure.MAX_STARS+i)*16;
                int a=(int)bytes.getFloat(at),b=(int)bytes.getFloat(at+4);
                assert a!=b && a<count && b<count;
                if(joined[a] || joined[b]) joined[a]=joined[b]=true;
            }
            for(int i=0;i<count;i++) {
                assert joined[i]:"star "+i+" of fight "+fight+" is alone";
                assert Float.isFinite(bytes.getFloat(i*16)) && Math.abs(bytes.getFloat(i*16))<=1.51f;
            }
        }

        // Healing: stars leave newest first, a new hit turns one around without a jump, all are gone at the end.
        for(int fight=0;fight<500;fight++) {
            var figure=new ConstellationFigure(fight);
            float now=0;
            for(int i=0;i<12;i++) figure.add(random.nextFloat()-.5f,random.nextFloat(),.2f,now+=random.nextFloat());
            for(int i=0;i<400;i++) {
                now+=.05f;
                int action=random.nextInt(12);
                float[] before=place(figure,bytes,now);
                if(action==0 && figure.alive>0) figure.retire(now);
                else if(action==1 && figure.alive<figure.stars) figure.revive(now);
                float[] after=place(figure,bytes,now);
                for(int s=0;s<figure.stars;s++) assert Math.abs(before[s]-after[s])<.004f:before[s]+" "+after[s];
                figure.settle(now);
                if(figure.stars==figure.alive && figure.stars<ConstellationFigure.MAX_STARS && action==2) figure.add(.1f,.2f,.2f,now);
                assert figure.alive<=figure.stars && figure.links<=ConstellationFigure.MAX_LINKS;
                assert figure.stars<2 || figure.links>=figure.stars-1;
            }
            while(figure.alive>0) figure.retire(now);
            figure.settle(now+2);
            assert figure.stars==0 && figure.links==0;
        }
        System.out.println("Constellations PASS");
    }
}
