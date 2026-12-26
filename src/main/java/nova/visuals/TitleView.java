package nova.visuals;

import java.util.Properties;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.joml.Matrix3x2f;

/** The own title screen of the game: the night before the new year or a violet sky, and you in front of it. TitleStage draws it, TitleMenu has its buttons. */
final class TitleView extends Panel {
    static final int PLAYER=0,COMETS=1,PARALLAX=2,OWN=1,WINTER=0,GALAXY=1,BEACH=2,PLANET=3,OWN_LAMPS=3,SUNSET=1,MIDNIGHT=2;
    final Choice scene=add(new Choice("scene",names("New Year","Galaxy","Beach","Planet"),icons(MenuIcon.FIR,MenuIcon.NEBULA,MenuIcon.PALM,MenuIcon.PLANET),WINTER));
    final Options show=add(new Options("show",names("Player","Sky show","Parallax"),
            icons(MenuIcon.PERSON,MenuIcon.COMET,MenuIcon.MOVE),true,true,true));
    final Slider light=add(new Slider("light","Brightness","%",50,150,100,5)),
            speed=add(new Slider("speed","Motion","%",0,300,100,10));
    /** The colors of all lamps in the winter, and the one of the violet sky. */
    final Choice lamps=only(this::winter,add(new Choice("lamps",names("Festive","Golden","Frost","Own"),
            icons(MenuIcon.GARLAND,MenuIcon.SUN,MenuIcon.SNOWFLAKE,MenuIcon.DROPPER),0)));
    /** The hour on the beach. */
    final Choice hours=only(this::beach,add(new Choice("hours",names("Day","Sunset","Night"),icons(MenuIcon.SUN,MenuIcon.SUNSET,MenuIcon.NIGHT),0)));
    final Choice colors=only(()->scene.value==GALAXY,add(new Choice("colors",names("Violet","Own color"),icons(MenuIcon.STAR,MenuIcon.DROPPER),0)));
    final Tint tint=only(()->winter()?lamps.value==OWN_LAMPS:scene.value==GALAXY && colors.value==OWN,add(new Tint("color")));

    private long last;
    private double time;

    TitleView() {
        super("title_screen","Title Screen",MenuIcon.NIGHT,
                "Start the game in a living scene: the night before the new year, a violet galaxy, a beach in the Caribbean, or a small planet among the stars. You stand in it in everything you wear.",
                "planet space cosmos astronaut fox rose telescope whale comet asteroid saturn планета космос лисиця троянда телескоп кит комета астероїд лиса роза астероид beach summer sea ocean palm island caribbean sunset waves пляж літо море пальма острів захід лето пальмы остров закат main menu start background new year christmas xmas winter snow tree garland santa новий рік різдво зима сніг ялинка гірлянда новый год рождество снег елка гирлянда panorama galaxy sky night violet milky way stars space головне меню титульний екран фон небо ніч фіолетовий галактика зірки космос главное меню титульный экран звезды панорама");
        enabled=true;
    }

    boolean winter() { return scene.value==WINTER; }
    boolean beach() { return scene.value==BEACH; }
    boolean planet() { return scene.value==PLANET; }

    /** It is on until somebody switches it off. */
    @Override void loaded(Properties p) { enabled=Boolean.parseBoolean(p.getProperty(id,"true")); }

    @Override void preview(GuiGraphicsExtractor g,double opacity,Appearance style) {
        long now=System.nanoTime();
        time+=last==0?0:Math.clamp((now-last)*1e-9,0.,.05);
        last=now;
        var pose=new Matrix3x2f(g.pose());
        double unit=pose.m00*Minecraft.getInstance().getWindow().getGuiScale();
        int w=Math.clamp((int)Math.round(MiniWorld.W*unit),64,2784),h=Math.max(16,w*STAGE_H/MiniWorld.W);
        // Nobody holds a cursor there, so it wanders by itself.
        var picture=TitleStage.preview(w,h,.85*Math.sin(time*.55),.5*Math.sin(time*.38+1));
        if (picture!=null) WindowFrame.draw(picture,pose.translate(32,Menu.STAGE_Y),0,MiniWorld.W,STAGE_H,MiniWorld.W,STAGE_H,22,(int)Math.round(255*opacity));
    }
}
