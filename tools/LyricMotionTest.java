package nova.visuals;

/** Every cue has a single, uniformly lit surface, including during a scroll. Run with -ea. */
public final class LyricMotionTest {
    public static void main(String[] args) {
        var song=TimedLyrics.parse("[00:01]First\n[00:02]<00:02.1>Second <00:02.5>line\n[00:04]Third");
        var pen=new Quads();
        float[] widths={0,0,0,134,209,86,0};
        double previous=0;
        for (int tick=0;tick<=400;tick++) {
            double t=1.65+tick*.001;
            double focus=song.focus(song.index(t),t);
            assert focus>=previous && focus<=1 && focus-previous<.007;
            previous=focus;
            LyricStrip.compose(pen,widths,focus+3,210,0xffffff);
            var shape=pen.shape();
            var p=shape.places();
            assert p.length>=16 && p.length<=24;
            for (int i=0;i<p.length;i+=8) {
                assert p[i]>=246 && p[i+2]<=456.001 && p[i+1]>=5 && p[i+3]<=127;
                assert shape.colors()[i/4]==shape.colors()[i/4+1];
                assert p[i+4]==0;
                if (i>0) assert p[i+1]>=p[i-5]-.001;
            }
        }
        assert previous==1 && song.focus(1,2.1)==1;
        var still=pen.shape();
        LyricStrip.compose(pen,widths,3+song.focus(1,2.6),210,0xffffff);
        assert java.util.Arrays.equals(still.places(),pen.shape().places());
        assert java.util.Arrays.equals(still.colors(),pen.shape().colors());
        System.out.println("PASS 401 transition frames, no sweep or per-word changes");
    }
}
