package nova.visuals;

public final class WeatherSoundsTest {
    public static void main(String[] args) {
        WeatherAir air=new WeatherAir();
        air.shown=1;
        air.windX=3;
        float[] dry=new float[4],covered=new float[4];
        for (int mode=0;mode<4;mode++) {
            air.storm=mode==WeatherAir.BLIZZARD?1:0;
            air.rain=mode==WeatherAir.DRIZZLE?1:0;
            air.leaf=mode==WeatherAir.AUTUMN?1:0;
            WeatherSounds.mix(dry,air,.6f,.65f,0);
            WeatherSounds.mix(covered,air,.6f,.65f,1);
            for (int i=0;i<4;i++) {
                assert (dry[i]>0)==(i==0 || i==mode);
                assert covered[i]>=0 && covered[i]<=dry[i];
                if (dry[i]>0) assert covered[i]<dry[i];
            }
            WeatherSounds.mix(covered,air,1,0,0);
            for (float v:covered) assert v==0;
        }
        air.leaf=0;
        air.storm=1;
        WeatherSounds.mix(dry,air,1,1,0);
        air.windX=12;
        WeatherSounds.mix(covered,air,1,1,0);
        assert covered[0]>dry[0] && covered[1]>dry[1];
        float light=covered[1];
        air.fall=4.2;
        WeatherSounds.mix(covered,air,1,1,0);
        assert covered[1]>light;
        WeatherSounds.mix(dry,air,.1f,1,0);
        assert covered[1]>dry[1] && covered[0]>dry[0];
        air.shown=0;
        WeatherSounds.mix(dry,air,1,1,0);
        for (float v:dry) assert v==0;
        System.out.println("Weather mix PASS");
    }
}
