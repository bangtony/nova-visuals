#version 330
#extension GL_ARB_separate_shader_objects : require
#extension GL_ARB_gpu_shader5 : require
#include <nova_visuals:space.glsl>
#include <nova_visuals:sunlight.glsl>
uniform sampler2D Blocks;
uniform sampler2D Deep;
#if defined(CAMP) || defined(MIRAGE)
#define LOBBY
#include <nova_visuals:joined.glsl>
#endif
#ifdef MIRAGE
uniform sampler2D Mirror;
#endif
layout(location=0) in vec2 uv;
layout(location=1) in vec4 tint;
layout(location=2) in vec3 light;
layout(location=3) in vec3 world;
layout(location=4) flat in int kind;
layout(location=5) in float far;
layout(location=6) in vec3 lamp;
layout(location=0) out vec4 fragColor;
const int SKY=1,HALO=2,WORLD=3,STONE=4,LEAF=5,GLASS=6,FLESH=7,DUST=8,FLOOR=9,JELLY=10;

/** A comet needs a quarter of a minute for its way. Its gas flies away from the sun, its dust stays behind in a bow. */
vec3 comet(vec2 d,float t) {
    float every=52.,n=floor(t/every+.35),own=(t/every+.35-n)*every;
    if (own>21. || hash(n*1.9+2.)<.22) return vec3(0.);
    float side=hash(n*3.1)<.5?-1.:1.;
    vec2 at=vec2(side*(1.02-own*.098),.238-.09*hash(n+7.)-.0052*own+.0004*own*own),w=normalize(at-STAR+vec2(side*.30,.10)),r=d-at;
    float x=dot(r,w),y=dot(r,vec2(-w.y,w.x)),q=dot(r,r);
    vec3 c=vec3(.86,.96,1.)*(exp(-q*42000.)*1.3+exp(-q*2600.)*.38);
    if (x>-.004 && x<.6) {
        x=max(x,0.);
        float thin=.0016+.022*x,wide=.0026+.072*x,bow=y+side*.62*x*x;
        c+=vec3(.36,.66,1.)*exp(-y*y/(thin*thin))*exp(-x*7.5)*(.40+.34*noise(vec2(x*30.-t*1.6,y/thin*1.4+9.)));
        c+=vec3(1.,.88,.68)*exp(-bow*bow/(wide*wide))*exp(-x*10.)*.24;
    }
    return c*smoothstep(0.,1.5,own)*smoothstep(21.,18.,own);
}
/** Three numbers for a cell, which have nothing to do with the ones of its neighbors. */
vec3 dice(vec2 p) {
    vec3 q=fract(p.xyx*vec3(.1031,.1030,.0973));
    q+=dot(q,q.yxz+33.33);
    return fract((q.xxy+q.yzz)*q.zyx);
}
/** The stars of title_sky.fsh, 1.5 times smaller. One can stand anywhere in its cell, so no rows can be seen. */
vec3 stars(vec2 at,vec2 pull,float turns,float move,float cell,float share,float size,float rays,vec3 color,float t) {
    float a=t*TAU/4096.*turns+cell*1.7,s=sin(a),k=cos(a);
    mat2 spin=mat2(k,-s,s,k);
    at=spin*((at-vec2(.45,2.1))*540.+pull*move);
    vec2 first=floor(at/cell-.5);
    vec3 sum=vec3(0.);
    for (int i=0;i<4;i++) {
        vec2 c=first+vec2(i&1,i>>1);
        vec3 r=dice(c+cell*7.);
        if (r.z>share) continue;
        vec2 d=at-(c+r.xy)*cell;
        float far=length(d)/(cell*.5);
        if (far>=1.) continue;
        float own=fract(r.z*137.),shine=fract(r.z*311.),there=smoothstep(share,share-.05,r.z);
        if (rays>0.) d=d*spin;
        float w=size/1.5*(.65+.75*own*own),q=dot(d,d)/(w*w),beat=.72+.28*sin(t*(.5+2.3*own)+own*90.);
        float light=exp(-q*1.1)+rays*(.055/(1.+q*.16)+.30*(exp(-abs(d.y)/w*2.6-abs(d.x)/w*.34)+exp(-abs(d.x)/w*2.6-abs(d.y)/w*.34)));
        sum+=mix(color,vec3(1.,.97,.94),fract(r.z*59.))*light*beat*there*(.16+1.10*shine*shine*shine)*(1.-far*far);
    }
    return sum;
}
vec3 night(vec2 d,float t) {
    vec2 at=d*ModelViewMat[0].w,pull=TextureMat[1].xy,k=turn(.34)*(d-vec2(-.10,.10));
    float crowd=smoothstep(.20,.80,noise(d*4.+7.)*.65+noise(d*9.+3.)*.35),broad=exp(-k.y*k.y*13.);
    vec3 blue=vec3(.62,.66,1.);
    return stars(at,pull,4.,3.,10.,.10+.36*crowd+.42*broad,.80,0.,blue,t)*(1.15+.95*broad)
        +stars(at,pull,5.,7.,19.,.10+.34*crowd+.10*broad,1.05,0.,blue,t)*1.9
        +stars(at,pull,7.,13.,61.,.18+.30*crowd,1.50,.30,blue,t)*2.5
        +stars(at,pull,9.,22.,190.,.42,2.10,1.,vec3(.90,.92,1.),t)*2.4;
}
vec3 heaven(vec2 d,float t) {
    vec3 far_=night(d,t),c=textureLod(Deep,vec2(2./3.+clamp((d.y+.50)/1.1,.002,.998)/3.,d.x/2.4+.5),0.).rgb;
    vec2 p=onto(d);
    float r=dot(p,p);
    if (r<.98) {
        // Only the gas between the blocks of title_galaxy.vsh, so it is soft and weak.
        vec4 g=vec4(0.);
        for (int i=0;i<8;i++) {
            float a=float(i)*2.4+1.;
            g+=textureLod(Deep,(clamp(p+vec2(cos(a),sin(a))*.0055*sqrt(float(i)+.5),-.999,.999)*.5+.5)*vec2(2./3.,1.),0.);
        }
        g*=vec4(.25,.18,.20,.75)/8.;
        far_*=1.-.75*min(g.a*1.2,1.);
        c=c*(1.-g.a*.85)+g.rgb;
    }
    // Its heart is a ball, not flat, and shines a little into the space around it.
    vec2 h=turn(.35)*(d+HEART.xy/HEART.z);
    h.y/=.72;
    float k=dot(h,h);
    c+=vec3(1.,.80,.54)*(exp(-k*3000.)*.14+exp(-k*420.)*.09)+vec3(.70,.40,.46)*exp(-k*52.)*.055+vec3(.46,.46,.95)*exp(-k*14.)*.045;
    c=1.-(1.-min(c,1.))*exp(-far_);
    if (ModelViewMat[0].x>.5) c+=comet(d,t);
#ifdef MIRAGE
    // Only a soft light of the galaxy lies on the horizon.
    float low=abs(d.y);
    return c+(vec3(.30,.15,.52)*exp(-low*17.)*.30+vec3(.52,.32,.80)*exp(-low*70.)*.16)*(.45+.55*exp(-d.x*d.x*5.));
#endif
    // The sun of this place: small, round and far away.
    vec2 m=d-STAR;
    float q=dot(m,m);
    c+=vec3(.62,.74,1.)*(exp(-q*160.)*.13+exp(-q*1500.)*.32);
    c=mix(c,vec3(1.4,1.45,1.55),smoothstep(.0108,.0086,length(m)));
    // The air of the giant shines a little into the dark around it.
    vec3 g_=GIANT+ModelOffset;
    vec2 to=d+g_.xy/g_.z;
    float rim_=length(to)+GIANT_R/g_.z;
    c+=vec3(.20,.52,1.)*(exp(-max(rim_,0.)*95.)*.42+exp(-max(rim_,0.)*24.)*.11)*smoothstep(-.35,.75,dot(normalize(to),normalize(GIANT_SUN.xy)));
    // A thin coat of air around the planet, brighter on the side of the sun.
    vec3 eye=-ModelOffset,v=normalize(world-eye),o=vec3(0.,-ROUND,0.)-eye;
#ifdef CAMP
    // The planet is flat in its middle, so its edge is further away on every side.
    o+=vec3(normalize(v.xz)*PLAIN_R,0.).xzy;
#endif
    float along=dot(o,v),above=max(sqrt(max(dot(o,o)-along*along,0.))-ROUND+.10,0.);
#ifdef CAMP
    float day=.34+.66*smoothstep(-.65,.40,d.x);
    c=c*(1.-.45*exp(-above*2.4))+(vec3(.86,.34,.26)*exp(-above*.95)*.22+vec3(1.,.70,.52)*exp(-above*4.5)*.26)*day;
    return c;
#else
    float day=.34+.66*smoothstep(.75,-.45,d.x);
    c=c*(1.-.45*exp(-above*3.2))+(vec3(.10,.34,.86)*exp(-above*1.15)*.40+vec3(.42,.78,1.)*exp(-above*5.5)*.42)*day;
    return c;
#endif
}
/** The light on something: from the sun, from the galaxy behind on the right, and a little from the front. */
vec3 lit(vec3 n,float open,float sun,vec3 lamps) {
    float up=.5+.5*n.y;
#ifdef MIRAGE
    return vec3(.98,.84,1.22)*max(dot(n,SUN),0.)*sun
        +(vec3(.200,.150,.360)*(.45+.55*up)+vec3(.255,.205,.330)*max(n.z,0.))*open+lamps*1.55;
#endif
    return vec3(1.16,1.18,1.30)*max(dot(n,SUN),0.)*sun
        +(vec3(.155,.165,.335)*(.40+.60*up)+vec3(.33,.27,.42)*max(dot(n,vec3(.62,.50,-.60)),0.)+vec3(.225,.215,.275)*max(n.z,0.))*open+lamps*1.55;
}
#include <nova_visuals:calm.glsl>
void main() {
    vec2 across=dFdx(uv),down_=dFdy(uv);
    vec3 nrm=cross(dFdx(world),dFdy(world));
    float t=seconds();
#ifdef MIRAGE
    bool mirrored=TextureMat[0].y>.5;
    if (mirrored && (kind==FLOOR || kind!=SKY && world.y<.004)) discard;
    if (kind==FLOOR) {
        // Dark glass with a thin layer of water. It shows everything once more, softer the further away it is from what stands on it.
        vec3 look=normalize(world+ModelOffset);
        vec2 g=world.xz,place=gl_FragCoord.xy/TextureMat[0].zw,bend=vec2(0.);
        float close=smoothstep(34.,3.,far);
        // Rings go out from the feet of the first two, and now and then from a drop somewhere.
        for (int i=0;i<4;i++) {
            vec2 at=i==0?TextureMat[3].xy:TextureMat[3].zw;
            float beat=t/3.4,n=floor(beat),age=(beat-n)*3.4,power=.55;
            if (i==1) power*=TextureMat[2].z;
            if (i>1) {
                beat=t/(4.7+1.3*float(i))+.4*float(i);
                n=floor(beat);
                age=(beat-n)*(4.7+1.3*float(i));
                at=vec2(hash(n+float(i)*7.)*9.-4.5,-hash(n*1.7+float(i))*7.+1.5);
                power=1.;
            }
            vec2 r=g-at;
            float d=length(r),x=d-age*.95;
            bend+=r/max(d,1e-3)*cos(x*17.)*exp(-x*x*11.)*exp(-age*.75)*power;
        }
        bend+=.35*(vec2(noise(g*1.7+t*.17),noise(g*1.7-t*.15+9.))-.5)+.20*(vec2(noise(g*5.1-t*.31),noise(g*5.1+t*.27+5.))-.5);
        vec2 move=vec2(bend.x,bend.y*.55)*mix(.0025,.0100,close);
        vec3 seen=vec3(0.);
        // Four neighbours share the points, as in sunlight(). Random ones would be grain.
        vec2 four=mod(floor(gl_FragCoord.xy),2.);
        float a0=(four.x+2.*four.y)*.6283185;
        for (int i=0;i<10;i++) {
            float a=a0+float(i)*2.39996,r=sqrt((float(i)+.5)/10.);
            seen+=textureLod(Mirror,clamp(place+move+vec2(cos(a),sin(a)*1.7)*r*.0020,vec2(.001),vec2(.999)),0.).rgb;
        }
        seen/=10.;
        float flat_=1.-max(-look.y,0.),shine=.30+.52*flat_*flat_*flat_;
        float sun=sunlight(ModelViewMat[1],ModelViewMat[2],ModelViewMat[3],world,vec3(0.,1.,0.),gl_FragCoord.xy);
        vec3 c=vec3(.020,.012,.046)+vec3(.030,.018,.062)*sun*close+seen*shine;
        // Fine light where a small wave turns to the galaxy.
        c+=vec3(.70,.55,1.)*smoothstep(.62,.95,noise(g*vec2(9.,15.)+bend*3.)*noise(g*vec2(17.,23.)-t*.4)+.30*abs(bend.y))*.20*close;
        c+=lamp*light.r*.10;
        fragColor=vec4(calmed(joined(c,g)),1.);
        return;
    }
    if (kind==JELLY) {
        // It is made of light, and its edge is brighter than its middle.
        nrm=normalize(nrm);
        float rim=pow(1.-abs(dot(nrm,normalize(world+ModelOffset))),1.6);
        fragColor=vec4(tint.rgb*light.b*(.30+.85*rim),1.);
        return;
    }
#endif
    if (kind==SKY) {
        fragColor=vec4(calmed(heaven((world.xy+ModelOffset.xy)/far,t)),1.);
        return;
    }
    if (kind==HALO) {
        float r=dot(uv,uv);
        if (r>=1.) discard;
        float soft=(1.-r)*(1.-r);
        fragColor=vec4(tint.rgb*(soft*.34+.66*exp(-r*11.))*(.90+.10*sin(t*(.7+light.r)+light.r*40.)),1.);
        return;
    }
    nrm=normalize(nrm);
    vec3 v=normalize(world+ModelOffset);
    if (dot(nrm,v)>0.) nrm=-nrm;
    if (kind==DUST) {
        // The fine dust of the ring in many thin tracks.
        vec3 q=world-GIANT;
        float k=uv.x,fine=.62+.38*noise(vec2(k*190.,3.))*(.6+.8*noise(vec2(k*70.,9.)));
        vec3 warm=mix(vec3(.92,.78,.60),vec3(.62,.66,.86),smoothstep(.35,.85,k+.2*(noise(vec2(k*30.,1.))-.5)));
        fragColor=vec4(warm*ringed(k)*fine*dusk(q)*.62,1.);
        return;
    }
    if (kind==GLASS) {
        // Hardly anything but its edge and the sun on it.
        float rim=pow(1.-abs(dot(nrm,v)),2.4),shine=pow(max(dot(reflect(v,nrm),SUN),0.),26.);
        fragColor=vec4(vec3(.55,.74,1.)*(.020+.42*rim)+vec3(.95,.97,1.)*(shine*.8+.30*smoothstep(.055,.0,abs(uv.x-.36))*smoothstep(0.,.3,uv.y)*smoothstep(1.,.55,uv.y)),1.);
        return;
    }
    vec4 texel=calm(Blocks,uv,across,down_);
    if (kind==LEAF) texel=vec4(mix(vec3(.50),texel.rgb*1.10+.10,step(.3,texel.a)),1.);
    if (texel.a<.3) discard;
    vec3 c=texel.rgb*tint.rgb;
    if (kind==WORLD || kind==STONE) {
        // Other worlds have the sun on their own side, and hardly any light reaches their night.
#ifdef CAMP
        bool giant=length(world-GIANT)<GIANT_R*1.2;
#else
        bool giant=world.x<0.;
#endif
        vec3 q=world-GIANT,L=giant?GIANT_SUN:normalize(vec3(-.93,.30,.16));
        vec3 round_=kind==STONE?nrm:normalize(giant?q:world-moon());
        float key=kind==STONE?.38+.72*max(dot(nrm,L),0.):1.10*pow(max(dot(round_,L),0.),.80)*(.95+.07*dot(nrm,L));
        key*=kind==STONE?(length(q)<GIANT_R*2.6?dusk(q):1.):smoothstep(-.12,.22,dot(round_,L));
#ifndef CAMP
        if (kind==WORLD && giant) {
            // The shadow of its ring.
            vec3 a=upright(q),b=upright(L);
            float go=-a.y/b.y;
            if (go>0.) {
                key*=1.-.72*ringed((length((a+b*go).xz)/GIANT_R-1.36)/.98);
            }
        }
#endif
        // Where the day ends its light is warmer.
        float side=dot(round_,L);
        c*=mix(vec3(1.10,1.12,1.17),vec3(1.22,.94,.86),kind==WORLD && giant?smoothstep(.38,.02,side)*.75:0.)*key+vec3(.026,.036,.082);
#ifdef CAMP
        if (kind==WORLD && giant) {
            float night_=smoothstep(.06,-.24,side);
            // On the land people have lit their lamps, close together at some places.
            if (night_>0. && light.b<.01 && tint.b<tint.g && uv.x>=0.) {
                vec3 u=upright(round_);
                u.xz=turn(-t*.030)*u.xz;
                vec3 cell=floor(u*105.);
                float own=hash(cell.xy+cell.z*7.3),town=noise(u.xy*7.+u.z*5.);
                c+=vec3(1.,.70,.34)*step(1.-.42*smoothstep(.45,.80,town),own)*night_*(.45+.75*hash(cell.yz+3.));
            }
            // Water shines where the sun meets it.
            if (tint.b>tint.g*1.12 && light.b<.01) c+=vec3(1.,.95,.88)*pow(max(dot(reflect(v,round_),L),0.),22.)*.85*max(side,0.);
        }
#else
        if (kind==WORLD && giant) {
            float night_=smoothstep(.10,-.22,side);
            vec3 u=upright(round_);
            if (night_>0.) {
                // Lightning in the clouds of the night, here and there.
                vec2 cell=floor(vec2(atan(u.z,u.x)*5.+t*.1,u.y*9.));
                float n=floor(t*.9+hash(cell)*7.),f=fract(t*.9+hash(cell)*7.);
                float flash=step(.90,hash(cell+n*.37))*exp(-f*7.)*(.6+.4*sin(f*70.)),near_=length(fract(vec2(atan(u.z,u.x)*5.+t*.1,u.y*9.))-.5);
                c+=vec3(.50,.62,1.)*flash*exp(-near_*near_*14.)*night_*.8;
            }
            // Light at its pole, as at the poles of the earth.
            float ang=atan(u.z,u.x),ringy=u.y-.865-.022*sin(ang*3.+t*.23)-.012*sin(ang*7.-t*.31);
            c+=mix(vec3(.16,1.,.72),vec3(.55,.36,1.),smoothstep(-.01,.07,ringy))*exp(-abs(ringy)*(ringy>0.?22.:70.))*(.45+.55*noise(vec2(ang*7.+t*.35,t*.21)))*(.22+.60*smoothstep(.45,-.1,side));
        }
#endif
        // Its air catches the light at the edge.
        if (kind==WORLD) c+=(giant?vec3(.26,.62,1.):vec3(.16,.18,.26))*pow(1.-max(dot(round_,-v),0.),3.4)*smoothstep(-.25,.55,dot(round_,L))*(giant?.95:.25);
        fragColor=vec4(calmed(c),1.);
        return;
    }
    float sun=dot(nrm,SUN)<=0.?0.:far>30.?1.:light.g*sunlight(ModelViewMat[1],ModelViewMat[2],ModelViewMat[3],world,nrm,gl_FragCoord.xy);
    vec3 own=c;
    c*=lit(nrm,light.r,sun,lamp);
    if (kind==LEAF) c+=own*vec3(.60,.72,.85)*max(-dot(nrm,SUN),0.)*.35*light.g;
    // The whale has the light of the galaxy on its back and a pale edge.
    if (kind==FLESH) c+=own*(vec3(.62,.70,1.05)*(.42+.50*max(nrm.y,0.))+vec3(.40,.55,1.)*pow(1.-max(dot(nrm,-v),0.),2.));
    // What shines itself: crystals, blossoms, moss.
    c=mix(c,own*1.18+.04,light.b*(.90+.10*sin(t*.8+world.x*2.3+world.z*1.7)));
#ifdef CAMP
    if (world.y<.35 && nrm.y>.8 && far<30.) c=joined(c,world.xz);
#endif
    fragColor=vec4(calmed(max(c,0.)),1.);
}