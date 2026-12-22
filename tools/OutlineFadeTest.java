package nova.visuals;

public final class OutlineFadeTest {
    public static void main(String[] args) {
        var motion=new OutlineMotion();
        long t=1_000_000_000L;
        assert motion.fade(true,t)==0;
        assert Math.abs(motion.fade(true,t+85_000_000)-.5f)<.001;
        assert motion.fade(true,t+171_000_000)==1;
        float half=motion.fade(false,t+286_000_000);
        assert Math.abs(half-.5f)<.001;
        assert motion.fade(true,t+286_000_000)==half;
        float up=motion.fade(true,t+310_000_000);
        assert up>half && up<1;
        assert motion.fade(false,t+555_000_000)==0;
        for(int fps:new int[]{30,60,144,240}) {
            motion.reset();
            float prev=0;
            for(int i=0;i<=fps;i++) {
                float level=motion.fade(i<=fps/2,t+i*1_000_000_000L/fps);
                assert i<=fps/2?level>=prev:level<=prev;
                if(i==fps/2) assert level==1;
                prev=level;
            }
            assert prev==0;
        }
        System.out.println("Outline fade OK");
    }
}
