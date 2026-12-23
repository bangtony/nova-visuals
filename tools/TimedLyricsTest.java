package nova.visuals;

/** LRC timestamps, offsets, repeated lines, seeking and pauses. Run with -ea. */
public final class TimedLyricsTest {
    public static void main(String[] args) {
        var song=TimedLyrics.parse("[offset:+125]\n[00:10.625]Крок\n[00:01.25][00:20.0]Дорога\n[00:15]\n[00:82]invalid");
        assert song.lines().length==4;
        assert song.index(0)==-1;
        assert song.index(1.125)==0;
        assert song.index(10.499)==0;
        assert song.index(10.5)==1;
        assert song.lines()[song.index(15)].words().isEmpty();
        assert song.lines()[song.index(21)].words().equals("Дорога");
        assert song.index(10.5)==1;
        var line=TimedLyrics.parse("[00:01]<00:01.2>Світло <00:02.08>зірок<00:03.25>").lines()[0];
        assert line.words().equals("Світло зірок");
        assert line.marks().length==3 && line.marks()[1].offset()==7;
        assert line.marks()[2].time()==3.25;
        var chorus=TimedLyrics.parse("[00:04][00:24]<00:04.10>One <00:04.50>two<00:05.20>\n[00:06]Next");
        assert chorus.lines()[2].marks()[1].time()==24.5;
        assert chorus.lines()[2].marks()[2].time()==25.2;
        assert chorus.index(6)==1 && chorus.focus(1,6)==1;
        assert chorus.focus(0,5.93)>0 && chorus.focus(0,5.93)<1;
        assert chorus.index(5.85)==0 && chorus.index(24.5)==2;
        assert chorus.focus(0,5.65)==0;
        assert TimedLyrics.parse("[00:02]Line [backing]").lines()[0].words().equals("Line [backing]");
        assert TimedLyrics.parse("not timed")==null;
        assert TimedLyrics.parse("[offset:-300]\n[01:23.45]Start").index(83.74)==-1;
    }
}
