package nova.visuals;

import java.util.Map;
import java.util.Properties;

/**
 * What a config does to the valley behind its preview: the turn of the sun, where noon is 0 and the sun goes down at a quarter
 * of a turn, the rain, its own fog or null, and the nebula. Without a time of its own it is the end of an afternoon.
 */
record ConfigScene(double sun,boolean rain,FogPanel.Settings fog,boolean nebula) {
    private static final double AFTERNOON=1.18,EVENING=1.47,NIGHT=3.55;

    static ConfigScene of(Map<String,String> values) {
        double sun=AFTERNOON;
        boolean rain=false;
        if (ConfigPreview.yes(values,"timeWeather")) {
            sun=switch((int)ConfigPreview.number(values,"timeWeather.timeMode",0)) {
                case 1 -> .55;
                case 2 -> EVENING;
                case 3 -> NIGHT;
                case 4 -> (ConfigPreview.number(values,"timeWeather.customTime",6000)-6000)/24000*2*Math.PI;
                default -> AFTERNOON;
            };
            rain=ConfigPreview.number(values,"timeWeather.weatherMode",0)>=2;
        }
        FogPanel.Settings fog=null;
        if (ConfigPreview.yes(values,"fog")) {
            var own=new Properties();
            own.putAll(values);
            fog=FogPanel.Settings.of(own);
        }
        return new ConfigScene(sun,rain,fog,ConfigPreview.yes(values,"nebulaSky"));
    }
}
