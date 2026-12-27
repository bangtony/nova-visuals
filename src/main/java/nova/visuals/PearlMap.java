package nova.visuals;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** A thrown pearl on the minimap: a line from the player to the place where it falls, and a view that glides there. */
public final class PearlMap {
    public static final RenderPipeline PIPELINE=RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("nova_visuals","pipeline/map_pearl"))
            .withVertexShader(Identifier.fromNamespaceAndPath("nova_visuals","core/map_pearl"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("nova_visuals","core/map_pearl"))
            .withBindGroupLayout(BindGroupLayout.builder().withUniform("MapView",UniformType.UNIFORM_BUFFER).build())
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL,false))
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
            .withCull(false).build();
    /** Repeated in map_pearl.vsh: the line, the target and the pearl. */
    private static final int VERTICES=6*(40+2);
    private static final float ZOOM=.55f;

    /** From the player to the middle of the map, and how fast it changes. */
    private static final double[] away=new double[3],pace=new double[3],goal=new double[3];
    /** The extra zoom, from 0 to 1, and how fast it changes. */
    private static double near,nearPace;
    private static Vec3 last,shownLast;
    /** The last pearl that has already taken the player along. */
    private static PearlRenderer.Flight arrived;
    private static long previous;

    private PearlMap() {}

    private static boolean shown() { return PearlHelper.effective() && PearlHelper.map && !PearlRenderer.flights().isEmpty(); }
    /** How much closer than usual the map is. */
    static float zoom() { return 1+ZOOM*(float)near; }

    /**
     * The middle of the map. Without a pearl in the air this is the player.
     * The view moves like a weight on a spring: it starts and stops softly, whatever the pearls do.
     */
    static Vec3 focus(Vec3 player) {
        boolean shown=shown();
        if(!shown && last==null) return player;
        long now=System.nanoTime();
        double dt=last==null?0:Math.clamp((now-previous)*1e-9,0.,.1),hold=0;
        previous=now;
        boolean teleport=last!=null && last.distanceToSqr(player)>36;
        if(teleport) {
            // The player jumps, the view stays where it is.
            away[0]+=last.x-player.x;
            away[1]+=last.y-player.y;
            away[2]+=last.z-player.z;
        }
        last=player;
        goal[0]=goal[1]=goal[2]=0;
        if(shown) {
            var flight=PearlRenderer.flights().getLast();
            double x=flight.goal(0),y=flight.goal(1),z=flight.goal(2);
            // Once the pearl has brought the player here, the map follows the player again.
            double dx=player.x-x,dy=player.y-y,dz=player.z-z;
            boolean here=dx*dx+dy*dy+dz*dz<9;
            // With several pearls, a teleport may belong to an earlier one.
            if((teleport || flight.fell) && here || teleport && (flight.fell || !flight.chained)) arrived=flight;
            if(arrived!=flight) {
                double t=Math.clamp((flight.progress()-.08)/.8,0.,1.);
                t=t*t*(3-2*t);
                // The view returns together with the last light. Between two pearls it does not go back to the player.
                double strength=flight.strength();
                hold=(flight.chained?1:t)*strength;
                double fromX=flight.chained?flight.fromX-player.x:0,fromY=flight.chained?flight.fromY-player.y:0,fromZ=flight.chained?flight.fromZ-player.z:0;
                goal[0]=(fromX+(x-player.x-fromX)*t)*strength;
                goal[1]=(fromY+(y-player.y-fromY)*t)*strength;
                goal[2]=(fromZ+(z-player.z-fromZ)*t)*strength;
            }
        }
        final double stiff=9.5,soft=hold<near?4:7;
        double k=Math.exp(-dt*stiff),rest=0;
        for(int i=0;i<3;i++) {
            double off=away[i]-goal[i],step=(pace[i]+stiff*off)*dt;
            pace[i]=(pace[i]-stiff*step)*k;
            away[i]=goal[i]+(off+step)*k;
            rest+=away[i]*away[i]+pace[i]*pace[i]*.01;
        }
        double off=near-hold,step=(nearPace+soft*off)*dt;
        k=Math.exp(-dt*soft);
        nearPace=(nearPace-soft*step)*k;
        near=hold+(off+step)*k;
        if(!shown && rest<4e-4 && Math.abs(near)<.0004) {
            reset();
            return player;
        }
        return shownLast=new Vec3(player.x+away[0],player.y+away[1],player.z+away[2]);
    }
    static void reset() {
        near=nearPace=0;
        java.util.Arrays.fill(away,0);
        java.util.Arrays.fill(pace,0);
        last=shownLast=null;
        arrived=null;
    }

    /** Runs inside the pass of the map, above the terrain. */
    static void draw(RenderPass pass,MapTerrain terrain) {
        if(!shown()) return;
        pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
        int rgb=PearlHelper.color();
        for(var flight:PearlRenderer.flights()) {
            var look=flight.look;
            var from=new Vec3(flight.fromX,flight.fromY,flight.fromZ);
            var to=new Vec3(flight.goal(0),flight.goal(1),flight.goal(2));
            double wx=to.x-from.x,wz=to.z-from.z,way=wx*wx+wz*wz;
            double[] at=look.path.at(Math.min(look.now,look.end));
            float reached=flight.fell || way<1?1:flight.chained?(float)flight.progress():(float)Math.clamp(((at[0]-from.x)*wx+(at[2]-from.z)*wz)/way,0.,1.);
            double top=look.path.at(look.end*.5)[1];
            float ax=terrain.mapX(from),ay=terrain.mapY(from),bx=terrain.mapX(to),by=terrain.mapY(to);
            float bow=Math.max(0,terrain.mapY(new Vec3((from.x+to.x)*.5,top,(from.z+to.z)*.5))-(ay+by)*.5f);
            float open=Math.clamp((look.now-1)/9,0f,1f);
            var view=new Matrix4f(PearlHelper.rainbow()?-1:(rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f,flight.strength()*(1-.45f*flight.calm()),
                    ax,ay,bx,by,
                    reached,PearlRenderer.clock(),flight.fell?flight.age:-1,bow,
                    .0078f,flight.fell?1:1-(1-open)*(1-open),flight.calm(),0);
            pass.setUniform("MapView",RenderSystem.getDynamicUniforms().writeTransform(view).slice(0,64));
            pass.draw(VERTICES,1,0,0);
        }
    }
}
