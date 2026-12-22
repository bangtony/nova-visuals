package nova.visuals;

import java.util.Properties;

/** Targeted check for UiSounds WAV loading, persistence and headless safety. Run with -ea. */
public final class UiSoundsTest {
    public static void main(String[] args) throws Exception {
        UiSounds.warmUp();
        long deadline=System.nanoTime()+5_000_000_000L;
        while (!UiSounds.isLoaded() && System.nanoTime()<deadline) Thread.sleep(10);
        assert UiSounds.isLoaded() : "UiSounds did not finish loading";

        for (var kind:UiSounds.Kind.values()) {
            int samples=UiSounds.sampleCount(kind);
            assert samples>1000 : "Missing or empty WAV for "+kind+" ("+samples+")";
            UiSounds.play(kind); // Must not throw in headless mode
        }

        Properties p=new Properties();
        UiSounds.enabled=false;
        UiSounds.volume=42;
        UiSounds.save(p);
        UiSounds.enabled=true;
        UiSounds.volume=100;
        UiSounds.load(p);
        assert !UiSounds.enabled && UiSounds.volume==42;

        UiSounds.enabled=true;
        UiSounds.volume=75;
        UiSounds.release();
        System.out.println("UiSounds OK (6 WAV clips decoded)");
    }
}
