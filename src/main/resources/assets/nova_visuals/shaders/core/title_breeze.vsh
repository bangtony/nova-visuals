#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform Projection { mat4 ProjMat; };
#include <nova_visuals:beach.glsl>
layout(location=0) out vec2 st;
layout(location=1) flat out vec4 paint; // the color, and how much of what is behind it is hidden
layout(location=2) flat out float soft;    // up to 1 how soft it is, 2 a cross of light, 3 a leaf

// Spray, dust in the sun, falling leaves, the splashes of the dolphins, flames, fireflies and points of light on the sea. The number
// of all of them is in BeachScene.
const int SPRAY=240,DUST=SPRAY+150,LEAVES=DUST+16,SPLASH=LEAVES+150,FLAMES=SPLASH+102,FLIES=FLAMES+60,GLINTS=FLIES+72,CLOSE=GLINTS+64;
#ifdef BAY
// Two torches, and the fire between the logs, which has most of the flames.
const vec2 TORCH[3]=vec2[3](vec2(-3.70,-3.35),vec2(-6.4,-1.9),vec2(3.05,-2.75));
#else
const vec2 TORCH[3]=vec2[3](vec2(-2.55,-3.9),vec2(-5.2,.2),vec2(7.7,-9.3));
#endif
void light(vec3 color,float power) { paint=vec4(color*power,0.); }

void main() {
    int q=gl_VertexIndex/6,c=gl_VertexIndex%6;
    vec2 corner=vec2(c==1||c==2||c==4?1.:-1.,c==2||c==4||c==5?1.:-1.);
    float n=float(q),t=seconds(),a=hash(n),b=hash(n+317.),d=hash(n+911.),e=hash(n+53.),size=0.,turned=0.,tall=1.;
    st=corner;
    soft=0.;
    paint=vec4(0.);
    vec3 p=vec3(0.),white=vec3(.98,1.,1.)*daytime()+vec3(1.,.86,.72)*evening()+vec3(.30,.62,.86)*midnight();
    if (q<SPRAY) {
        // Drops fly up from the waves that break.
#ifdef BAY
        float k=t*(1.1+.5*a)+b,life=fract(k),own=n+floor(k)*61.,x=mix(-13.,17.,hash(own)),at=x;
        float wave=floor(beat())+1.+float(q%2),f=front(wave,at),breaks=smoothstep(3.3,2.2,f)*smoothstep(.75,1.2,f);
        p=vec3(x+(d-.5)*.3*life,SEA+.10*power(wave)+(.55+.75*hash(own+9.))*life*.55-1.05*life*life*.55,coast(x)-(f+.05-life*.35));
        size=mix(.010,.026,e*e)*(1.+.03*(-ModelOffset.z-p.z));
#else
        float k=t*(1.1+.5*a)+b,life=fract(k),own=n+floor(k)*61.,z=mix(4.,-24.,hash(own)*hash(own+3.)),at=along(vec2(coast(z),z));
        float wave=floor(beat())+1.+float(q%2),f=front(wave,at),breaks=smoothstep(3.3,2.2,f)*smoothstep(.75,1.2,f);
        p=vec3(coast(z)+(f+.05-life*.35)/.85,SEA+.10*power(wave)+(.55+.75*hash(own+9.))*life*.55-1.05*life*life*.55,z+(d-.5)*.3*life);
        size=mix(.010,.026,e*e)*(1.+.03*(6.5-z));
#endif
        float hide=.9*breaks*sin(life*3.14159);
        paint=vec4(white*hide,hide);
    } else if (q<DUST) {
        // Fine dust that shines in the light.
        float far=2.8+14.*d*d,wide=far*.78+.6;
        p=vec3((fract(a+t*.013*(1.+e)+.05*sin(t*.3+n))*2.-1.)*wide,.1+3.4*fract(b+t*.007*(e-.4))+.08*sin(t*.7+n),-ModelOffset.z-far);
        size=mix(.004,.011,e*e)*(1.+.08*far);
        light(vec3(1.,.95,.78)*daytime()*.55+vec3(1.,.72,.36)*evening()*.95,.65*pow(.5+.5*sin(t*(.6+a)+n*3.),2.));
        soft=.8;
    } else if (q<LEAVES) {
        // Now and then a small piece of a leaf comes down.
        float k=t*.075*(.7+.6*a)+b,life=fract(k),own=n+floor(k)*61.;
        p=vec3(-5.5+3.*hash(own)+life*5.6*(hash(own+2.)*1.3-.35)+.35*sin(life*17.+n),4.6*(1.-life)-.02,-2.-5.*hash(own+5.)+.3*cos(life*13.+n));
        size=.040+.022*e;
        tall=.36;
        turned=life*19.*(a-.5)+sin(life*21.);
        float hide=smoothstep(0.,.05,life)*smoothstep(1.,.96,life);
        paint=vec4(mix(vec3(.50,.76,.24),vec3(.86,.78,.32),d)*(daytime()+.72*evening()+.22*midnight())*hide,hide);
    } else if (q<SPLASH) {
        // Where a dolphin leaves the water and where it comes back, see title_beach.vsh.
        float who=float(q%3),every=21.,k=t/every+.35,trip=floor(k),own=(k-trip)*every-who*.62-.4,way=hash(trip+4.)<.5?-1.:1.,leap=1.55;
        float turn_=floor(own/leap),age=own-turn_*leap;
        if (hash(trip*3.1+2.)<.80 && own>0. && turn_<6.5 && age<1.15) {
            vec2 out_=vec2(cos(a*TAU),sin(a*TAU))*(.25+1.0*b);
            p=vec3(way*(turn_*leap*4.3-19.)+3.+out_.x*age+way*.7*age,SEA+(1.3+2.1*d)*age-3.4*age*age,-19.5-who*1.5-3.*hash(trip+9.)+out_.y*age);
            size=mix(.025,.075,e*e);
            float hide=p.y>SEA-.05?.92*smoothstep(1.15,.5,age):0.;
            paint=vec4(white*hide,hide);
        }
    } else if (q<FLAMES) {
        // The torches burn from the evening on.
        float on=evening()*.85+midnight(),own=n-float(SPLASH);
#ifdef BAY
        if (own>=28.) {
            // The fire on the ground: wide below, with tongues of different height.
            float k=t*(.95+.55*a)+b,life=fract(k),r=.24*sqrt(d)*(1.-life*.85),w=e*TAU;
            vec2 mid=TORCH[0];
            p=vec3(mid.x+r*cos(w)+.05*sin(t*4.3+life*7.+n)*life+life*life*.10*gust(mid),.06+(.45+.50*(1.-sqrt(d)))*life,mid.y+r*sin(w)*.8);
            size=.105*(1.-life*.70)*smoothstep(0.,.12,life);
            light(mix(vec3(1.,.80,.36),vec3(1.,.27,.07),smoothstep(.05,.8,life)),on*(1.-life)*.62);
            soft=.35;
            turned=t*2.*(a-.5)+n;
        } else {
        vec2 at=TORCH[1+int(mod(own,2.))];
#else
        {
        vec2 at=TORCH[int(mod(own,3.))];
#endif
        float k=t*(1.05+.5*a)+b,life=fract(k);
        p=vec3(at.x+(d-.5)*.085*(1.-life)+.045*sin(t*5.+life*7.+n)*life+life*life*.09*gust(at),sand(at,shore(at))+1.45+.46*life*(.6+.6*e),at.y+(e-.5)*.08*(1.-life));
        size=.062*(1.-life*.72)*smoothstep(0.,.12,life);
        light(mix(vec3(1.,.80,.36),vec3(1.,.27,.07),smoothstep(.1,.85,life)),on*(1.-life)*.85);
        soft=.35;
        turned=t*2.*(a-.5)+n;
        }
    } else if (q<FLIES) {
#ifdef BAY
        // Sparks fly up from the fire and go out above it.
        float k=t*(.16+.20*a)+b,life=fract(k),own=n+floor(k)*61.;
        vec2 mid=TORCH[0];
        p=vec3(mid.x+(hash(own)-.5)*.34+life*(hash(own+3.)-.35)*1.0+.10*sin(t*2.3+n)*life,.20+2.9*life*(.5+.5*hash(own+7.)),mid.y+(hash(own+5.)-.5)*.3+.08*cos(t*1.9+n)*life);
        size=.017+.012*e;
        light(mix(vec3(1.,.74,.30),vec3(1.,.32,.08),life),evening()*smoothstep(0.,.05,life)*(1.-life)*(1.-life)*(.75+.35*sin(t*11.+n*7.))*1.25);
        soft=.55;
#else
        float w=t*(.23+.2*a)+n*3.;
        p=vec3(-8.6+5.6*a+.8*sin(w)+.3*sin(w*2.3),.35+1.9*b+.3*sin(w*1.7),-2.-9.*d+.7*cos(w*.8));
        size=.052;
        light(vec3(.86,1.,.36),midnight()*pow(max(0.,sin(t*(.8+.7*e)+n*5.)),3.)*1.2);
        soft=1.;
#endif
    } else if (q>=GLINTS) {
        // Now and then, mostly in a gust, some leaves shoot past the camera, so close that they are blurred. One leaf is eight pictures
        // of itself, all from the time in which the camera is open.
        int own=q-GLINTS;
        float leaf=float(own/8),trip=floor(t/6.1),start=trip*6.1+.4+3.6*hash(trip*1.7+5.),open=(float(own%8)/7.-.5)*.017;
        float g=hash(trip*37.+leaf*5.3),h2=hash(trip*19.+leaf*7.9+2.),k=hash(trip*11.+leaf*3.1+4.);
        bool whirl=hash(trip*13.+3.)<.36;
        float takes=whirl?1.5+.5*g:.50+.65*g,age=t+open-start-leaf*.10-.35*k,life=age/takes;
        bool blows=gale(vec2(0.,6.),start)>.78 || hash(trip*2.9+8.)<.34;
        if (blows && leaf<1.5+6.5*hash(trip*5.1+1.) && life>0. && life<1.) {
            float far;
            vec2 at;
            if (whirl) {
                // A small whirlwind: they circle around something that goes past the camera itself.
                float w=age*(6.5+2.5*g)*(hash(trip*3.7)<.5?-1.:1.)+leaf*.9,wide=.16+.30*k;
                far=1.15+wide*sin(w);
                at=vec2((hash(trip*8.1)-.5)*1.1+(life-.5)*1.3*(hash(trip*4.3)<.5?-1.:1.)+wide*cos(w)/far,(-.75+life*1.5)*(h2<.5?.9:.6)+.05*sin(w*2.));
            } else {
                // Every time from another side: across, down, up, towards the camera or away from it. No two fly side by side.
                float way=TAU*hash(trip*7.3+9.)+(g-.5)*1.3;
                vec2 on=vec2(cos(way),sin(way)),beside=vec2(-on.y,on.x);
                far=max(.48,.62+1.20*h2*h2+(life-.5)*(hash(trip*3.1+6.)-.5)*1.7);
                at=on*(life*2.5-1.25)+beside*((k-.5)*1.1+.15*sin(age*6.+k*TAU))+.09*vec2(cos(age*12.+g*TAU),sin(age*12.+g*TAU));
                at.y-=.30*life*life;
            }
            p=vec3(-ModelOffset.x+at.x*far,-ModelOffset.y+at.y*far,-ModelOffset.z-far);
            size=.034+.026*g;
            tall=.46*(.22+.78*abs(cos(age*(9.+7.*k)+g*9.)));
            turned=age*(k-.5)*13.+g*TAU;
            float hide=.34;
            paint=vec4(mix(vec3(.42,.72,.20),vec3(.90,.76,.28),step(.62,h2)*.85)*(daytime()*1.02+vec3(.95,.62,.40)*evening()+vec3(.16,.23,.34)*midnight())*hide,hide);
            soft=3.;
        }
    } else {
        // Crosses of light on the sea, closer together below the sun.
        float k=t*(.55+.45*a)+b,life=fract(k),own=n+floor(k)*61.,far=9.+70.*pow(hash(own),1.8),x=hash(own+3.)*2.-1.;
        vec2 to=vec2(x*.60*far,-ModelOffset.z-far);
        if (evening()>.5) to.x=(LOW.x+x*x*x*.16)*far-ModelOffset.x;
        if (midnight()>.5) to.x=(MOON.x+x*x*x*.10)*far-ModelOffset.x;
        float s=shore(to);
        if (s>1.2) {
            p=vec3(to.x,SEA+swell(s,along(to))+.02,to.y);
            size=(.030+.0085*far)*sin(life*3.14159)*(.5+.6*hash(own+21.));
            light(vec3(1.,.99,.94)*daytime()+vec3(1.,.82,.50)*evening()+vec3(.62,.78,1.)*midnight()*.7,sin(life*3.14159)*.95);
        }
        soft=2.;
    }
    vec2 r=turn(turned)*(corner*size*vec2(1.,tall));
    gl_Position=size<=0.?vec4(0.,0.,-2.,1.):ProjMat*vec4(p+ModelOffset+vec3(r,0.),1.);
}