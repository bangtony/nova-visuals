#version 330
#extension GL_ARB_separate_shader_objects : require
#extension GL_ARB_gpu_shader5 : require

#include <nova_visuals:winter.glsl>
uniform sampler2D Blocks;
uniform sampler2D Mirror;
uniform sampler2D Ice;
uniform sampler2D Fishes;
#define SUN_BLOCK Sun
#include <nova_visuals:scene_light.glsl>
#include <nova_visuals:sunlight.glsl>
layout(location=0) in vec2 uv;
layout(location=1) in vec4 tint;
layout(location=2) in vec3 light;
layout(location=3) in vec3 world;
layout(location=4) flat in int kind;
layout(location=5) in float far;
layout(location=6) flat in vec3 glow;
layout(location=0) out vec4 fragColor;

const int LIT=1,BULB=2,CRYSTAL=3,NEEDLE=4,SKY=5,SNOWY=6,ICE=7,HALO=8,SPARK=9,BALL=10,RAYS=11;
float hash(vec2 p) {
    vec3 q=fract(p.xyx*.1031);
    q+=dot(q,q.yzx+33.33);
    return fract((q.x+q.y)*q.z);
}
float noise(vec2 p) {
    vec2 i=floor(p),f=p-i;
    f=f*f*(3.-2.*f);
    return mix(mix(hash(i),hash(i+vec2(1.,0.)),f.x),mix(hash(i+vec2(0.,1.)),hash(i+1.),f.x),f.y);
}
/** The night: a cold light behind the hills, nearly black above. */
vec3 night(float up) {
    vec3 c=mix(vec3(.225,.265,.520),vec3(.105,.125,.335),smoothstep(-.02,.20,up));
    return mix(c,vec3(.026,.032,.115),smoothstep(.12,.50,up));
}
/** One curtain of the northern light. */
vec3 curtain(vec2 d,float t,float own,float low,vec3 foot,vec3 head) {
    float x=d.x*1.9+own*3.1,fold=.42*noise(vec2(x*1.5+t*.045,t*.06+own))+.12*noise(vec2(x*5.-t*.09,own*7.));
    float wave=low+.075*sin(x*1.7+t*.11+own)+.13*(fold-.27),over=d.y-wave;
    // Below its foot and far above it there is nothing of it.
    if (over<-.010 || over>.9) return vec3(0.);
    float ray=.30+.70*pow(noise(vec2(x*17.+fold*9.+t*.16,t*.13+own)),1.3);
    float body=smoothstep(-.010,.016,over)*exp(-max(over,0.)*8.5),alive=.55+.45*noise(vec2(x*.9-t*.10,t*.05+own*5.));
    return mix(foot,head,smoothstep(0.,.20,over))*body*ray*alive;
}
vec3 heaven(vec2 d,float t) {
    float up=d.y;
    vec3 c=night(up);
    // Stars in two sizes, anywhere in their cells.
    for (int i=0;i<2;i++) {
        float size=i==0?58.:27.;
        vec2 at=d*size+float(i)*17.,cell=floor(at),q=fract(at)-.5;
        float h=hash(cell+3.),a=hash(cell+61.),b=hash(cell+97.);
        if (h>(i==0?.80:.90)) {
            q-=(vec2(a,b)-.5)*.7;
            float r=dot(q,q)*(i==0?300.:150.)*(1.2+a),cross_=i==1?.35*exp(-abs(q.x*q.y)*900.-r*.10):0.;
            c+=mix(vec3(.70,.82,1.),vec3(1.,.90,.76),step(.7,b))*(exp(-r*2.2)+cross_)*(.45+.55*sin(t*(.7+1.9*a)+h*90.))*smoothstep(.10,.30,up);
        }
    }
    float show=ModelViewMat[0].x;
    c+=(curtain(d,t,0.,.165,vec3(.12,1.,.58),vec3(.24,.42,1.))*.95+curtain(d,t*1.15,1.7,.265,vec3(.16,.85,.80),vec3(.72,.26,1.))*.72)*mix(.55,1.,show);
    // The square moon of the game with a ring of light.
    vec2 m=d-vec2(-.290,.345),s=abs(m);
    float body=step(max(s.x,s.y),.0265),r=dot(m,m);
    c+=vec3(.55,.64,.95)*(exp(-r*170.)*.42+.07*exp(-pow((sqrt(r)-.125)*55.,2.)));
    c=mix(c,vec3(.96,.97,1.)*(.84+.16*hash(floor((m+.0265)/.0066)+3.)),body);
    // Thin clouds move over all of it.
    float cloud=noise(vec2(d.x*2.6-t*.020,d.y*9.))*.6+noise(vec2(d.x*6.3-t*.034,d.y*21.))*.4;
    c=mix(c,vec3(.155,.180,.385),smoothstep(.56,.92,cloud)*.42*smoothstep(.55,.18,up));
    return c;
}
/** How milky the wall of a crack is, so far along it and so deep. It is torn: clouds, holes, and fibres that fan out downwards. */
float torn(float s,float down,float own,float number) {
    if (own<=.02) return 0.;
    float end=(.40+.80*own)*(.45+.75*noise(vec2(s*.9,number*31.))+.35*noise(vec2(s*3.7,number*17.))+.12*noise(vec2(s*13.,number*7.)));
    float fade=smoothstep(end,end*.15,down);
    if (fade<=0.) return min(.42*exp(-down*30.)*own,.88)*smoothstep(.02,.34,own);
    vec2 m=vec2(s,down*1.7)+number*vec2(37.,11.);
    m+=.45*vec2(noise(m*1.9),noise(m*1.9+9.))+.12*vec2(noise(m*7.),noise(m*7.+5.));
    float cloud=noise(m*1.6)*.50+noise(m*3.7)*.27+noise(m*8.9)*.15+noise(m*21.)*.08;
    float fan=s*11.+down*(9.*noise(vec2(s*.8,number*9.))-4.5);
    float fibre=pow(1.-abs(2.*noise(vec2(fan,down*2.2))-1.),5.)*.6+pow(1.-abs(2.*noise(vec2(fan*2.7,down*5.))-1.),6.)*.4;
    float vein=pow(1.-abs(2.*noise(m*3.1+3.)-1.),9.);
    float body=(.07+.75*smoothstep(.36,.72,cloud)+.26*fibre+.30*vein)*fade*(.45+.55*own);
    // Where a crack ends, it fades away.
    return min(body+.42*exp(-down*30.)*own,.88)*smoothstep(.02,.34,own);
}
#include <nova_visuals:fishes.glsl>
float feet(vec2 at) { return 1.-.30*TextureMat[1].z*smoothstep(.62,.06,length(at)); }

#include <nova_visuals:calm.glsl>
void main() {
    vec2 across=dFdx(uv),down_=dFdy(uv);
    vec3 nrm=cross(dFdx(world),dFdy(world));
    float t=seconds();
    bool mirrored=TextureMat[0].y>.5;
    if (mirrored && (kind==ICE || kind!=SKY && world.y<0.)) discard;
    if (kind==SKY) {
        // The far picture stands still while the camera moves, so it comes from the direction.
        vec3 c=heaven((world.xy+ModelOffset.xy)/far,t);
        fragColor=vec4(c+flashes()*.10,1.);
        return;
    }
    if (kind==HALO || kind==SPARK || kind==RAYS) {
        float r=dot(uv,uv);
        if (r>=1.) discard;
        float soft=(1.-r)*(1.-r);
        vec3 c;
        if (kind==SPARK) c=glow*(soft*.30+.75*exp(-r*13.));
        else if (kind==RAYS) {
            // Rays that turn against each other around the star.
            float a=atan(uv.y,uv.x),d=sqrt(r);
            float ray=pow(.5+.5*cos(a*5.+t*.35),9.)+.7*pow(.5+.5*cos(a*7.-t*.5),14.);
            c=tint.rgb*(exp(-r*16.)*.85+soft*.20+ray*(1.-d)*(1.-d)*.62*(.8+.2*sin(t*2.3)));
        } else c=tint.rgb*(soft*.34+.66*exp(-r*11.))*(.90+.07*sin(t*7.3+light.r*20.)*sin(t*3.1+light.r*9.));
        fragColor=vec4(c*tint.a*exp(-far*.012),1.);
        return;
    }
    vec4 texel=calm(Blocks,uv,across,down_);
    vec3 c;
    // The light of the moon is above the light of all lamps, and only it throws shadows.
    nrm=normalize(nrm);
    if (dot(nrm,world+ModelOffset)>0.) nrm=-nrm;
    float moon=sunlight(light_.ModelViewMat[1],light_.ModelViewMat[2],light_.ModelViewMat[3],world,nrm,gl_FragCoord.xy);
    vec3 cold=vec3(.46,.56,.92)*max(dot(nrm,normalize(light_.ModelViewMat[3].xyz)),0.)*moon,lit=light*mix(.70,.84,moon)+cold;
    if (kind==NEEDLE) {
        // Between the needles it is dark, not empty.
        c=mix(vec3(.10,.17,.15),texel.rgb,step(.3,texel.a))*tint.rgb*lit;
        c+=mix(vec3(.18),texel.rgb,step(.3,texel.a))*glow*1.55;
    } else {
        if (texel.a<.3) discard;
        c=texel.rgb*tint.rgb;
        if (kind==LIT) c=mix(c,tint.rgb,.35)*1.14;
        else if (kind==BULB) {
            float high=max(glow.r,max(glow.g,glow.b));
            c=mix(glow,vec3(high),.17)*1.10+.05;
        } else if (kind==CRYSTAL) {
            // Light lives in the ice and climbs to its tip.
            float high=glow.y,go=(high-fract(t*.11+glow.x*3.7)*1.6+.3)*5.;
            vec3 chill=mix(tint.rgb,glowOfTree(),.18);
            c=texel.rgb*tint.rgb*lit*.75+chill*(.10+.36*high*high+.55*exp(-go*go))*(.55+.75*dot(texel.rgb,vec3(.33)));        } else if (kind==BALL) {
            // Glass: the night above, the snow below, and points of light that wander over it.
            c*=lit*1.10+.16;
            float glint=pow(.5+.5*sin(t*1.3+world.x*9.+world.y*13.),18.);
            c+=mix(tint.rgb,vec3(1.),.6)*(.10+.75*glint);
        } else c*=lit;
    }
    if (kind==SNOWY) {
        // The lamps of the tree paint the snow around it.
        float r=length(world.xz-TREE_AT);
        c+=glow*c*1.1*exp(-pow(max(r-4.3,0.),2.)*.14)*step(world.y,.8);
        c*=feet(world.xz);
        // Sparks of ice, and thin snow that the wind drives over the ground.
        vec2 cell=floor(world.xz*20.);
        float h=hash(cell);
        if (h>.972) c+=vec3(.75,.86,1.)*pow(.5+.5*sin(t*(.5+h)+h*170.+world.x*3.),12.)*.60*smoothstep(26.,6.,far);
        float drift=noise(vec2(world.x*.55-t*1.5,world.z*2.6+.5*sin(world.x*.4+t*.3)));
        c=mix(c,vec3(.55,.63,.88),smoothstep(.62,.95,drift)*.26);
    } else if (kind==ICE) {
        // Clear dark ice over deep water. A crack is a dull, milky wall that stands in it. It begins at the surface as a thin line and
        // goes down until it is lost in the dark.
        vec2 place=gl_FragCoord.xy/TextureMat[0].zw,g=world.xz;
        vec3 look=normalize(world+ModelOffset);
        float steep=-look.y,close=smoothstep(30.,7.,far);
        // Light bends when it goes into the ice, so one looks into it steeper than at it. The walls are not quite upright.
        vec2 below=normalize(look.xz)*sqrt(1.-steep*steep)/sqrt(.72+steep*steep)+vec2(.30,-.16);
        vec3 lamplight=.34+.60*vec3(dot(light,vec3(.30,.45,.25)))+.10*light+glow*.06;
        vec4 top=texture(Ice,g/24.),now=top;
        float reach=length(below),clear=1.,down=0.,fades=smoothstep(26.,11.,far);
        vec3 walls=vec3(0.);
        // The picture tells how far the next crack is, so the look goes from one to the next without missing any.
        for (int i=0;i<30 && fades>0. && clear>.05 && down<1.5;i++) {
            float z=length(now.xy);
            vec2 n=now.xy/max(z,1e-4);
            float to=dot(n,below);
            bool through=false;
            if (z<.16 && to>.05 && z/to<.6) {
                // Once more from the place that was found, which makes it exact.
                float hit=down+z/to;
                vec4 there=texture(Ice,(g+below*hit)/24.);
                float off=dot(there.xy,n);
                if (abs(off)<.07) {
                    through=true;
                    hit=max(hit+off/to,0.);
                    vec2 along=vec2(-n.y,n.x);
                    along*=sign(along.x+along.y*.37);
                    float body=torn(dot(g+below*hit,along),hit,there.b,there.a)*fades;
                    walls+=clear*body*mix(vec3(.80,.94,.97),vec3(.26,.58,.74),smoothstep(0.,.85,hit))*(lamplight+.22)*exp(-hit*.8);
                    clear*=1.-body;
                    down=hit+.03/to;
                }
            }
            if (!through) down+=(z>=.16?z*.7:max(z*.6,.02))/reach;
            now=texture(Ice,(g+below*down)/24.);
        }        vec3 deep=mix(vec3(.034,.118,.225),vec3(.085,.250,.395),noise(g*.23+5.)*.55+noise(g*vec2(.7,1.9)+2.)*.35)*(.85+.4*light.b);
        // Bent light would press them flat from so low, so they are seen straight on.
        vec4 swims=fish(g,look.xz/max(steep,.02),t,far,deep);
        c=mix(deep,swims.rgb,swims.a)*clear+walls;
        // Thin cracks from another place of the same picture.
        vec4 hair=texture(Ice,mat2(1.62,.94,-.94,1.62)*g/24.+.37);
        float wear=noise(g*3.1),line=smoothstep(.013+.0022*far,.002,length(top.xy))*top.b*smoothstep(.18,.62,wear+.25*top.b)*.55
                +smoothstep(.012+.0020*far,.002,length(hair.xy))*hair.b*1.6*smoothstep(.45,.75,wear)*.16*close;
        c=mix(c,vec3(.74,.82,.86)*lamplight,line*smoothstep(32.,12.,far));
        // Bubbles that froze on their way up.
        vec2 b=(g+below*.22)*15.,cell=floor(b);
        float h=hash(cell);
        c+=vec3(.42,.52,.56)*step(.88,h)*smoothstep(.030+.09*fract(h*77.),.01,length(b-cell-vec2(.25+.5*fract(h*31.),.25+.5*fract(h*57.))))*.35*close*lamplight;
        // Waves that froze while the wind drove them. They bend what is seen in them.
        vec2 w=g+.35*vec2(noise(g*.6),noise(g*.6+9.));
        float wave=noise(w*vec2(1.3,3.6))*.65+noise(w*vec2(3.4,8.5))*.35,px=noise((w+vec2(.05,0.))*vec2(1.3,3.6))*.65+noise((w+vec2(.05,0.))*vec2(3.4,8.5))*.35-wave,
              pz=noise((w+vec2(0.,.05))*vec2(1.3,3.6))*.65+noise((w+vec2(0.,.05))*vec2(3.4,8.5))*.35-wave;
        vec2 rough=vec2(px,pz)*mix(.010,.034,close);
        vec3 seen=vec3(0.);
        for (int i=0;i<5;i++) {
            float k=(float(i)-2.)*.5;
            seen+=textureLod(Mirror,place+rough+vec2(0.,k*.0032),0.).rgb*(1.-.4*abs(k));
        }
        seen/=3.8;
        // The flatter one looks at it, the more it shows of what is above.
        float shine=.04+.80*pow(1.-steep,5.4);
        // Broken ice is dull: it shows less of what is above.
        shine*=mix(.45,1.,clear)*(1.-.62*swims.a*clear);
        c=c*(1.-shine*.50)+seen*shine;
        c+=vec3(.42,.52,.66)*pow(clamp(.5+5.*pz,0.,1.),4.)*.050*close;
        // Snow lies on it in narrow torn tongues, and the wind drives a little more over it.
        float lie=noise(vec2(g.x*.42+3.,g.y*1.9+.5*sin(g.x*.35)))*.62+noise(vec2(g.x*1.5,g.y*7.))*.24+noise(g*vec2(7.,17.))*.09+noise(g*vec2(23.,48.))*.05;
        float tongue=smoothstep(.715,.750,lie-.12*smoothstep(5.,1.5,length(g*vec2(.55,1.)))-.09*smoothstep(.2,1.8,g.y));
        c=mix(c,vec3(.94,.97,1.)*mix(vec3(dot(light,vec3(.33))),light,.40)*(.82+.34*noise(g*vec2(5.,14.)+3.)),tongue*.92);
        float drift=noise(vec2(g.x*.7-t*.75,g.y*3.2+.4*sin(g.x*.6+t*.35)));
        c+=vec3(.50,.60,.78)*smoothstep(.66,.98,drift)*.10*light;        c*=mix(vec3(.60,.64,.74),vec3(1.05),moon);
        c*=feet(g);
        float r=length(g);
        c+=vec3(.70,.82,1.)*exp(-r*r*1.4)*TextureMat[1].w*.6;    }
    // Mist lies between the hills. It is thicker near the ground, and it moves.
    if (far>15.) {
        float mist=1.-exp((15.-far)*.015);
        if (world.y<4.) mist+=.13*smoothstep(4.,0.,world.y)*smoothstep(16.,34.,far)*(.5+.5*noise(vec2(world.x*.20-t*.10,far*.3+t*.03)));
        // Lamps shine through it.
        if (kind==LIT || kind==BULB) mist*=.35;
        c=mix(c,night(max((world.y+ModelOffset.y)/far*.55,-.01)),min(mist,.92));
    }
    fragColor=vec4(c,1.);
}