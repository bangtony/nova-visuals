package nova.visuals;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.zip.ZipFile;
import net.minecraft.client.renderer.state.LightmapRenderState;

/** Targeted headless test for Fullbright, MotionBlur, TargetEsp, Zoom, Freelook, the features made of panels, the way of a shot, icons, dialogs, search, and Patch bytecode. */
public final class ExtraVisualsTest {
    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        String mcJar=args.length>0?args[0]:"";

        // 1. Fullbright state, lightmap apply, hit/drag/adjust, load/save
        Fullbright.reset();
        var lm=new LightmapRenderState();
        lm.brightness=0.1f; lm.blockFactor=0.2f; lm.skyFactor=0.3f;
        lm.darknessEffectScale=0.8f; lm.bossOverlayWorldDarkening=0.5f; lm.needsUpdate=true;
        Fullbright.enabled=false;
        Fullbright.apply(lm);
        check(lm.brightness==0.1f && lm.darknessEffectScale==0.8f,"Disabled Fullbright modified lightmap");
        Fullbright.enabled=true; Fullbright.mode=0; Fullbright.strength=120; Fullbright.noDarkness=true;
        Fullbright.apply(lm);
        check(Math.abs(lm.brightness-Fullbright.brightness(.1f))<1e-4f && lm.brightness>1 && lm.darknessEffectScale==0f && lm.bossOverlayWorldDarkening==0f,"Gamma Fullbright failed");
        Fullbright.mode=1; Fullbright.strength=80; lm.nightVisionEffectIntensity=0f;
        Fullbright.apply(lm);
        check(Math.abs(lm.nightVisionEffectIntensity-0.8f)<1e-4f,"Night vision Fullbright failed");
        lm.needsUpdate=false; lm.nightVisionEffectIntensity=0f;
        Fullbright.apply(lm);
        check(lm.nightVisionEffectIntensity==0f,"Fullbright changed a lightmap that nobody draws");
        check(Fullbright.hit(206,Fullbright.MODE_Y)==Fullbright.MODE,"Fullbright mode 0 hit");
        check(Fullbright.hit(554,Fullbright.MODE_Y)==Fullbright.MODE+1,"Fullbright mode 1 hit");
        check(Fullbright.hit(380,Fullbright.OPT_Y)==Fullbright.OPT,"Fullbright opt hit");
        check(Fullbright.hit(AuroraPanel.START,Fullbright.STRENGTH_Y)==Fullbright.TRACK,"Fullbright track hit");
        check(Fullbright.hit(AuroraPanel.MINUS,Fullbright.STRENGTH_Y)==Fullbright.LESS,"Fullbright less hit");
        check(Fullbright.hit(AuroraPanel.PLUS,Fullbright.STRENGTH_Y)==Fullbright.MORE,"Fullbright more hit");
        Fullbright.drag(AuroraPanel.END);
        check(Fullbright.strength==150,"Fullbright drag max");
        Fullbright.adjust(-1);
        check(Fullbright.strength==145,"Fullbright adjust -1");
        var props=new Properties();
        Fullbright.enabled=true; Fullbright.mode=1; Fullbright.noDarkness=false; Fullbright.strength=65;
        Fullbright.save(props);
        Fullbright.reset();
        Fullbright.enabled=false;
        Fullbright.load(props);
        check(Fullbright.enabled && Fullbright.mode==1 && !Fullbright.noDarkness && Fullbright.strength==65,"Fullbright load/save");

        // 2. MotionBlur modes, options, sliders, hit/drag/adjust/save/load
        MotionBlur.reset();
        for (int i=0;i<MotionBlur.MODES.length;i++)
            check(MotionBlur.hit(32+696.0*(i+0.5)/MotionBlur.MODES.length,MotionBlur.MODE_Y)==MotionBlur.MODE+i,"MotionBlur mode "+i+" hit");
        for (int i=0;i<MotionBlur.OPTIONS.length;i++)
            check(MotionBlur.hit(Menu.optionX(i,MotionBlur.OPTIONS.length),MotionBlur.OPT_Y)==MotionBlur.OPT+i,"MotionBlur opt "+i+" hit");
        for (int i=0;i<MotionBlur.LABELS.length;i++) {
            check(MotionBlur.hit(AuroraPanel.START,MotionBlur.rowY(i))==MotionBlur.TRACK+i,"MotionBlur track "+i);
            MotionBlur.drag(MotionBlur.TRACK+i,AuroraPanel.END);
            check(MotionBlur.values[i]==MotionBlur.MAX[i],"MotionBlur drag max "+i);
            MotionBlur.adjust(MotionBlur.TRACK+i,-1);
            check(MotionBlur.values[i]==MotionBlur.MAX[i]-(i==1?1:5),"MotionBlur adjust "+i);
        }
        props.clear();
        MotionBlur.enabled=true; MotionBlur.mode=2; MotionBlur.options[0]=false; MotionBlur.options[1]=false; MotionBlur.options[2]=false;
        MotionBlur.values[0]=70; MotionBlur.values[1]=16; MotionBlur.values[2]=140; MotionBlur.values[3]=35;
        MotionBlur.save(props);
        MotionBlur.reset(); MotionBlur.enabled=false;
        MotionBlur.load(props);
        check(MotionBlur.enabled && MotionBlur.mode==2 && !MotionBlur.options[0] && !MotionBlur.options[1] && !MotionBlur.options[2]
                && MotionBlur.values[0]==70 && MotionBlur.values[1]==16 && MotionBlur.values[2]==140 && MotionBlur.values[3]==35,"MotionBlur load/save");

        // 3. TargetEsp modes, targets, color buttons, sliders, save/load
        TargetEsp.reset();
        for (int i=0;i<TargetEsp.PAGES.length;i++)
            check(TargetEsp.hit(0,32+696.0*(i+0.5)/TargetEsp.PAGES.length,TargetEsp.PAGE_Y)==TargetEsp.PAGE+i,"TargetEsp page "+i+" hit");
        for (int i=0;i<TargetEsp.count(0);i++)
            check(TargetEsp.hit(0,TargetEsp.modeX(i),TargetEsp.modeY(i))==TargetEsp.MODE+i,"TargetEsp mode "+i+" hit");
        check(TargetEsp.hit(1,380,TargetEsp.HERO_Y+TargetEsp.HERO_H/2)==TargetEsp.MODE+6,"TargetEsp outline hero hit");
        check(TargetEsp.page(5)==0 && TargetEsp.page(6)==1,"TargetEsp page lookup");
        for (int i=0;i<TargetEsp.TARGETS.length;i++)
            check(TargetEsp.hit(0,32+696.0*(i+0.5)/TargetEsp.TARGETS.length,TargetEsp.TARGET_Y)==TargetEsp.TARGET+i,"TargetEsp target "+i+" hit");
        check(TargetEsp.hit(0,144,TargetEsp.COLOR_Y)==TrackerDialog.ACCENT,"TargetEsp accent hit");
        check(TargetEsp.hit(0,380,TargetEsp.COLOR_Y)==TrackerDialog.COLOR,"TargetEsp custom hit");
        check(TargetEsp.hit(0,616,TargetEsp.COLOR_Y)==TrackerDialog.STOP,"TargetEsp rainbow hit");
        check(TargetEsp.hit(0,380,TargetEsp.HIT_Y)==TargetEsp.HIT,"TargetEsp hit animation switch");
        for (int i=0;i<TargetEsp.LABELS.length;i++) {
            check(TargetEsp.hit(0,AuroraPanel.START,TargetEsp.rowY(i))==TargetEsp.TRACK+i,"TargetEsp track "+i);
            TargetEsp.drag(TargetEsp.TRACK+i,AuroraPanel.END);
            check(TargetEsp.values[i]==TargetEsp.MAX[i],"TargetEsp drag max "+i);
            TargetEsp.adjust(TargetEsp.TRACK+i,-1);
            check(TargetEsp.values[i]==TargetEsp.MAX[i]-5,"TargetEsp adjust "+i);
        }
        props.clear();
        TargetEsp.enabled=true; TargetEsp.mode=6; TargetEsp.targetMode=2; TargetEsp.custom=-2; TargetEsp.values[0]=155;
        TargetEsp.save(props);
        TargetEsp.reset(); TargetEsp.enabled=false;
        TargetEsp.load(props);
        check(TargetEsp.enabled && TargetEsp.mode==6 && TargetEsp.targetMode==2 && TargetEsp.custom==-2 && TargetEsp.values[0]==155,"TargetEsp load/save");

        // 4. Zoom hit/drag/adjust/save/load + disabled fov identity
        Zoom.reset();
        Zoom.enabled=false;
        check(Zoom.fov(70f)==70f,"Disabled Zoom modified FOV");
        for (int i=0;i<Zoom.OPTIONS.length;i++)
            check(Zoom.hit(Menu.optionX(i,Zoom.OPTIONS.length),Zoom.OPT_Y)==Zoom.OPT+i,"Zoom opt "+i+" hit");
        check(Zoom.hit(TrackerDialog.EDIT_X+50,Zoom.KEY_Y)==Zoom.KEY,"Zoom key hit");
        for (int i=0;i<Zoom.LABELS.length;i++) {
            check(Zoom.hit(AuroraPanel.START,Zoom.rowY(i))==Zoom.TRACK+i,"Zoom track "+i);
            Zoom.drag(Zoom.TRACK+i,AuroraPanel.END);
            check(Zoom.values[i]==Zoom.MAX[i],"Zoom drag max "+i);
        }
        props.clear();
        Zoom.enabled=true; Zoom.options[0]=true; Zoom.values[0]=7; Zoom.keyCode=10;
        Zoom.save(props);
        Zoom.reset(); Zoom.enabled=false;
        Zoom.load(props);
        check(Zoom.enabled && Zoom.options[0] && Zoom.values[0]==7 && Zoom.keyCode==10,"Zoom load/save");

        // 5. Freelook hit/save/load
        Freelook.reset();
        for (int i=0;i<Freelook.OPTIONS.length;i++)
            check(Freelook.hit(Menu.optionX(i,Freelook.OPTIONS.length),Freelook.OPT_Y)==Freelook.OPT+i,"Freelook opt "+i+" hit");
        check(Freelook.hit(TrackerDialog.EDIT_X+50,Freelook.KEY_Y)==Freelook.KEY,"Freelook key hit");
        props.clear();
        Freelook.enabled=true; Freelook.options[0]=true; Freelook.options[2]=false; Freelook.keyCode=12;
        Freelook.save(props);
        Freelook.reset(); Freelook.enabled=false;
        Freelook.load(props);
        check(Freelook.enabled && Freelook.options[0] && !Freelook.options[2] && Freelook.keyCode==12,"Freelook load/save");

        // 5b. FakePlayer hit/drag/adjust/save/load
        FakePlayer.reset();
        for (int i=0;i<FakePlayer.ARMOR.length;i++)
            check(FakePlayer.hitUi(32+696.0*(i+0.5)/FakePlayer.ARMOR.length,FakePlayer.ARMOR_Y)==FakePlayer.ARMOR_ID+i,"FakePlayer armor "+i+" hit");
        for (int i=0;i<FakePlayer.OPTIONS.length;i++)
            check(FakePlayer.hitUi(Menu.optionX(i,FakePlayer.OPTIONS.length),FakePlayer.OPT_Y)==FakePlayer.OPT+i,"FakePlayer opt "+i+" hit");
        check(FakePlayer.hitUi(AuroraPanel.START,FakePlayer.DIST_Y)==FakePlayer.TRACK,"FakePlayer track hit");
        check(FakePlayer.hitUi(TrackerDialog.EDIT_X+50,FakePlayer.MOVE_Y)==FakePlayer.MOVE,"FakePlayer move hit");
        FakePlayer.drag(AuroraPanel.END);
        check(FakePlayer.distance==8,"FakePlayer drag max");
        FakePlayer.adjust(-1);
        check(FakePlayer.distance==7,"FakePlayer adjust");
        props.clear();
        FakePlayer.enabled=true; FakePlayer.armorMode=1; FakePlayer.options[0]=false; FakePlayer.distance=5;
        FakePlayer.save(props);
        FakePlayer.reset(); FakePlayer.enabled=false;
        FakePlayer.load(props);
        check(FakePlayer.enabled && FakePlayer.armorMode==1 && !FakePlayer.options[0] && FakePlayer.distance==5,"FakePlayer load/save");

        // 5c. The damage of a mace: 5 + 1 for the first three blocks are 4 each, then 2, then 1
        check(Math.abs(MaceHelper.damage(6,3,0,1,true,false)-18)<1e-4f,"Mace after 3 blocks");
        check(Math.abs(MaceHelper.damage(6,8,0,1,true,false)-28)<1e-4f,"Mace after 8 blocks");
        check(Math.abs(MaceHelper.damage(6,10,2,1,true,true)-(6+24+10)*1.5f)<1e-3f,"Mace with density and a critical hit");

        // 5d. Everything made of panels keeps its settings and goes back to the first ones
        for (int page=0;page<Menu.LINK_COUNT;page++) for (var panel:Panels.on(page)) {
            var before=new Properties();
            panel.enabled=true;
            panel.save(before);
            check(!before.isEmpty(),panel.title+" saves nothing");
            panel.load(before);
            var after=new Properties();
            panel.save(after);
            check(before.equals(after),panel.title+" does not keep its settings: "+before+" and "+after);
            panel.enabled=false;
            check(Panels.of(panel.widget)==panel && Panels.page(panel.widget)==page,panel.title+" has no window");
        }

        // 5e. The way of a shot: the search and the frame agree, and a flat floor is hit where the numbers of the game say
        for (var kind:ShotPath.Kind.values()) {
            double vy=.9,vz=1.1,x=0,y=11.5,z=0,sy=vy,sz=vz;
            var hit=new ShotPath().trace(kind,0,11.5,0,0,vy,vz,new double[0],-50,(px,py,pz)->false,(fx,fy,fz,dx,dy,dz,face)->{
                if (dy<0 && fy+dy<10) { face[0]=(10-fy)/dy; face[1]=face[3]=0; face[2]=1; }
            });
            if (kind.gravity==0) { check(!hit.surface(),kind+" came down"); continue; }
            check(hit.surface() && Math.abs(hit.y()-10)<1e-6 && hit.body()<0,kind+" missed the floor");
            var path=new ShotPath();
            double end=path.fly(kind,0,11.5,0,0,vy,vz,hit);
            check(Math.abs(end-hit.ticks())<1e-6 && Math.abs(path.at(end,2)-hit.z())<1e-6,kind+" differs in the frame");
            // Step by step as in the game.
            while (true) {
                if (!kind.arrow) { sy=(sy-kind.gravity)*kind.air; sz*=kind.air; }
                if (y+sy<10) { z+=sz*(10-y)/sy; break; }
                y+=sy; z+=sz;
                if (kind.arrow) { sy=sy*kind.air-kind.gravity; sz*=kind.air; }
            }
            check(Math.abs(z-hit.z())<1e-6,kind+" falls at "+hit.z()+" instead of "+z);
            // Somebody stands in the way.
            var body=new ShotPath().trace(kind,0,11.5,0,0,0,vz,new double[]{-.3,10,3,.3,11.8,3.6},-50,(px,py,pz)->false,(fx,fy,fz,dx,dy,dz,face)->{});
            check(body.body()==0 && body.nz()==-1,kind+" passes through a player");
        }

        // 6. Living icons + IconMotion across 12 phases
        var pose=new IconMotion.Pose();
        for (var icon:MenuIcon.values()) {
            var sketch=icon.sketch();
            check(sketch!=null,"Null sketch for "+icon);
            check(IconMotion.seconds(icon)>0,"Non-positive period for "+icon);
            for (int part=0;part<4;part++) {
                for (int step=0;step<=12;step++) {
                    double t=step/12.0;
                    IconMotion.pose(icon,part,t,pose);
                    check(Double.isFinite(pose.dx) && Double.isFinite(pose.dy) && Double.isFinite(pose.angle)
                            && Double.isFinite(pose.growX) && Double.isFinite(pose.growY) && Double.isFinite(pose.opacity),
                            "Non-finite pose for "+icon+" part="+part+" t="+t);
                }
            }
        }

        // 7. Paint the dialogs in dark & light themes and all pages with cards
        for (boolean light:new boolean[]{false,true}) {
            var style=light?Appearance.DEFAULT.withLight(true):Appearance.DEFAULT;
            var windows=new ArrayList<>(List.of(TrackerDialog.Widget.FULLBRIGHT,TrackerDialog.Widget.MOTION_BLUR,
                    TrackerDialog.Widget.TARGET_ESP,TrackerDialog.Widget.ZOOM,TrackerDialog.Widget.FREELOOK));
            for (int page=0;page<Menu.LINK_COUNT;page++) for (var panel:Panels.on(page)) windows.add(panel.widget);
            for (var w:windows) {
                var dialog=new TrackerDialog();
                dialog.show(w);
                var img=new BufferedImage(dialog.textureWidth(),dialog.textureHeight(),BufferedImage.TYPE_INT_ARGB);
                Menu.paintTrackerDialog(img,dialog,style);
            }
            for (int page:new int[]{Menu.VISUALS,Menu.FIRST_PERSON,Menu.COMBAT,Menu.HUD,Menu.HELPER}) {
                var img=new BufferedImage(Menu.WIDTH,Menu.HEIGHT,BufferedImage.TYPE_INT_ARGB);
                Menu.paintBase(img,page,-1,style);
            }
        }

        // 8. MenuSearch EN/RU queries
        for (String q:new String[]{"fullbright","фулбрайт","motion blur","блюр","targetesp","призраки","zoom","зум","freelook","фрилук","fakeplayer","манекен",
                "траектория","хитбокс","динамит","лечение","cooldown","hands"}) {
            var s=new MenuSearch();
            s.insert(q,1_000_000L);
            check(!s.results.isEmpty(),"MenuSearch missed query: "+q);
        }

        // 9. Verify Weaver.weave() succeeds on real MC 26.3 bytecode for every @Patch in Patches.java
        if (!mcJar.isEmpty()) {
            var byClass=new java.util.HashMap<String,List<Object>>();
            var placeCtor=Class.forName("nova.visuals.Weaver$Place").getDeclaredConstructors()[0];
            placeCtor.setAccessible(true);
            for (Method m:Patches.class.getDeclaredMethods()) {
                var p=m.getAnnotation(Patch.class);
                if (p==null) continue;
                var place=placeCtor.newInstance(p,m,p.in()+"."+p.method());
                byClass.computeIfAbsent(p.in().replace('.','/')+".class",k->new ArrayList<>()).add(place);
            }
            var weaveMethod=Weaver.class.getDeclaredMethod("weave",byte[].class,List.class);
            weaveMethod.setAccessible(true);
            try (var zip=new ZipFile(mcJar)) {
                for (var entry:byClass.entrySet()) {
                    var ze=zip.getEntry(entry.getKey());
                    check(ze!=null,"Missing class in MC jar: "+entry.getKey());
                    byte[] raw;
                    try (InputStream in=zip.getInputStream(ze)) { raw=in.readAllBytes(); }
                    byte[] out=(byte[])weaveMethod.invoke(null,raw,entry.getValue());
                    check(out!=null && out.length>0,"Weaver returned null for "+entry.getKey());
                    System.out.println("Woven OK: "+entry.getKey()+" ("+entry.getValue().size()+" patch(es), "+raw.length+" -> "+out.length+" bytes)");
                }
            }
        }

        System.out.println("ExtraVisualsTest PASSED (all 9 checks)");
    }
}
