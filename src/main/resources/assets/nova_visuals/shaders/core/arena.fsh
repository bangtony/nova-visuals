#version 330
#extension GL_ARB_separate_shader_objects : require
#extension GL_ARB_gpu_shader5 : require
#include <nova_visuals:arena.glsl>
#include <nova_visuals:arena_sky.glsl>
#include <nova_visuals:sunlight.glsl>
#include <nova_visuals:calm.glsl>
uniform sampler2D Blocks;
layout(location=0) in vec2 uv;
layout(location=1) in vec4 tint;
layout(location=2) in vec3 light;
layout(location=3) in vec3 world;
layout(location=4) flat in int kind;
layout(location=5) in float far;
layout(location=6) in vec3 lamp;
layout(location=7) in vec3 own;
layout(location=0) out vec4 fragColor;
const int PLAIN=0,SKY=1,HALO=2,LAVA=9,FIRE=10,SIGN=11,ROCK=12,FALL=13,METAL=14,GRID=15,SAND=16,BRUSH=17,CLOTH=18,LAMP=19;

/** Dark plates drift on the lava and break apart, and between them it glows. */
vec3 lava(vec2 p,float away) {
    float t=seconds();
    p+=vec2(t*.10,-t*.06);
    vec2 bend=vec2(cloud(p*.16+t*.012),cloud(p*.16+9.-t*.010))*2.6;
    vec2 q=p*.40+bend,i=floor(q);
    float one=9.,two=9.,id=0.;
    for (int y=-1;y<=1;y++) for (int x=-1;x<=1;x++) {
        vec2 c=i+vec2(x,y),o=c+vec2(hash(c),hash(c+31.7))*.86+.07-q;
        float d=dot(o,o);
        if (d<one) { two=one; one=d; id=hash(c+5.); }
        else two=min(two,d);
    }
    float crack=sqrt(two)-sqrt(one),grain_=cloud(p*1.9+bend),open=smoothstep(.30,.02,crack+.16*(grain_-.5)),warm=cloud(p*.09-t*.006);
    // Far away only the mean of it is left.
    float fine=smoothstep(150.,40.,away);
    open=mix(.34,open,fine);
    float heat=clamp(open*(.55+.75*warm)+.20*smoothstep(.55,.80,warm)+.09*id,0.,1.);
    vec3 plate=vec3(.075,.026,.020)*(.6+.8*grain_)+vec3(.42,.075,.014)*smoothstep(.42,.75,warm)*.55;
    return mix(plate,mix(vec3(.95,.20,.025),vec3(1.65,.92,.30),heat*heat),smoothstep(.04,.62,heat));
}
/** How much of a pixel lies on the lines of a grid. The place is counted in fields. */
float lines(vec2 p,float wide) {
    vec2 soft=fwidth(p)+1e-5,d=abs(fract(p-.5)-.5);
    vec2 k=clamp((wide*.5+soft*.5-d)/soft,0.,1.)*min(vec2(1.),wide/soft+.0);
    // Far away the lines melt into an even tone.
    k=mix(k,vec2(wide),smoothstep(.25,.9,soft));
    return max(k.x,k.y);
}
/** The colors of the effect go around the middle. */
vec3 colors(float r,float a) { return mix(arena_.ColorModulator.rgb,arena_.TextureMat[2].rgb,.5+.5*sin(r*1.9+a*TAU*2.)); }
float wave_(float r) { return abs(arena_.TextureMat[0].z)*exp(-pow((r-arena_.TextureMat[0].w*7.5)*1.4,2.)); }
/** The haze of the world has the color of the sky behind it. */
vec3 air(vec3 look) { return horizon(look)*1.05; }
void main() {
    vec2 across=dFdx(uv),down_=dFdy(uv);
    vec3 nrm=cross(dFdx(world),dFdy(world));
#ifdef MIRRORED
    if (kind!=SKY && own.y<WATER) discard;
#endif
    float t=seconds();
    if (kind==SKY) {
        fragColor=vec4(calmed(heaven(own)),1.);
        return;
    }
    vec3 look=back(world+arena_.ModelOffset);
    if (kind==HALO) {
        float r=dot(uv,uv);
        if (r>=1.) discard;
        float soft=(1.-r)*(1.-r);
        fragColor=vec4(tint.rgb*(soft*.30+.70*exp(-r*9.))*flicker(light.r*20.)*seen_(),1.);
        return;
    }
    if (kind==FIRE) {
        vec4 f=texture(Blocks,uv);
        if (f.a<.1) discard;
        fragColor=vec4(f.rgb*f.rgb*tint.rgb*1.5,1.);
        return;
    }
    if (kind==LAVA) {
        vec3 c=lava(own.xz,far);
        float gone=1.-exp(-far*.0085);
        fragColor=vec4(calmed(mix(c,air(look),gone)),1.);
        return;
    }
    nrm=normalize(nrm);
    vec3 v=normalize(world+arena_.ModelOffset);
    if (dot(nrm,v)>0.) nrm=-nrm;
    if (kind==FALL) {
        // Lava that falls from the rocks.
        vec2 q=vec2(uv.x*7.,uv.y*2.2+t*.55);
        float k=cloud(q*vec2(1.,.55)),side=smoothstep(0.,.22,uv.x)*smoothstep(1.,.78,uv.x);
        if (side<.25+.5*noise(q*1.7)) discard;
        vec3 c=mix(vec3(.80,.16,.02),vec3(1.6,.86,.28),smoothstep(.35,.72,k)*side);
        fragColor=vec4(calmed(mix(c,air(look),1.-exp(-far*.0085))),1.);
        return;
    }
#ifdef DOJO
    if (kind==BRUSH) {
        // A circle painted with one stroke. Every hit fills it with light.
        float r=length(own.xz),a=fract(atan(own.x,own.z)/TAU+.06),charge=arena_.TextureMat[2].w,wide=mix(.30,.10,pow(a,.8))*(.9+.25*noise(vec2(a*9.,3.)));
        float at=(r-2.75-.05*sin(a*TAU+1.))/wide,thin=fwidth(length(own.xz))/wide;
        // Hairs that are finer than a pixel melt into their mean, otherwise they fall apart into dots.
        float dry=mix(noise(vec2(at*8.+20.,a*5.)),.5,smoothstep(.09,.22,thin))*.65+mix(noise(vec2(at*19.,a*13.)),.5,smoothstep(.035,.10,thin))*.35;
        float ink=smoothstep(1.,.86,abs(at))*step(smoothstep(.25,1.,a)*.68,dry+.10)*step(.012,a)*step(a,.965),wave=wave_(r);
        // Splashes beside the stroke.
        vec2 g=own.xz*3.4,i=floor(g);
        float h=hash(i+7.),drop=smoothstep(.02,-.02,length(fract(g)-.5-.3*(vec2(hash(i),hash(i+3.))-.5))-.17*h*h)*step(.80,h)*smoothstep(1.1,.2,abs(r-2.9));
        ink=max(ink,drop);
        if (ink<.28) discard;
        ink=.55+.45*ink;
        float full=smoothstep(.0,.03,charge-a);
        vec3 c=colors(r,a)*(arena_.ModelViewMat[0].w*(.24+.10*sin(t*1.7)+1.05*full)*ink+wave*.9)+vec3(.05)*full;
        fragColor=vec4(calmed(c*1.3+vec3(.035,.04,.06)*ink),1.);
        return;
    }
    if (kind==SAND) {
        // Raked sand: rings around the stones, and straight lines everywhere else.
        vec3 stones[4]=vec3[4](vec3(-9.6,-3.2,1.5),vec3(9.9,-1.0,1.2),vec3(-9.2,6.4,1.1),vec3(8.8,8.6,1.4));
        vec2 p=own.xz,way=vec2(0.,1.);
        float k=p.y;
        for (int i=0;i<4;i++) {
            vec2 to=p-stones[i].xy;
            float d=length(to);
            if (d<stones[i].z+1.35) { k=d; way=to/d; }
        }
        float fine=smoothstep(26.,9.,far),s=sin(k*TAU*3.2)*fine,grain_=hash(floor(p*42.))*fine;
        nrm=normalize(vec3(-way.x*s*.42,1.,-way.y*s*.42));
        nrm=turned(nrm);
        float sun=light.g*(far>45.?1.:sunlight(arena_.ModelViewMat[1],arena_.ModelViewMat[2],arena_.ModelViewMat[3],world,vec3(0.,1.,0.),gl_FragCoord.xy));
        vec3 c=tint.rgb*(.90+.16*grain_)*(1.-.18*(.5-.5*cos(k*TAU*3.2))*fine)*(lit(nrm,world,light.r,sun)+bowls(nrm,world));
        fragColor=vec4(calmed(mix(c,air(look),1.-exp(-max(far-14.,0.)*.030))),1.);
        return;
    }
#endif
    if (kind==SIGN) {
        // The signs in the floor have the color of the effect. Every hit fills them further, and a death runs through them as a wave.
        float r=length(own.xz),beat=.72+.28*sin(t*1.7-r*2.2),charge=arena_.TextureMat[2].w,age=arena_.TextureMat[0].w;
        float wave=abs(arena_.TextureMat[0].z)*exp(-pow((r-age*7.5)*1.4,2.));
        float a=atan(own.x,own.z)/TAU+.5,full=smoothstep(.0,.03,charge-fract(a+light.r));
        vec3 c=mix(arena_.ColorModulator.rgb,arena_.TextureMat[2].rgb,.5+.5*sin(r*1.9+a*TAU*2.));
        float power=arena_.ModelViewMat[0].w*(.22+.30*beat+.85*full)+wave*2.2;
        fragColor=vec4(calmed(c*power*1.25+vec3(.03,.02,.02)+.35*wave),1.);
        return;
    }
    vec4 texel=vec4(1.);
#ifdef TEST
    float marks=0.;
    if (kind==GRID) {
        // Grey blocks with a grid: a strong line around every field and thin ones in it.
        float big=lines(uv,.026),small_=lines(uv*5.,.040);
        texel.rgb=vec3(.93+.07*noise(own.xz*1.7+own.y))*mix(1.,.80,small_)*mix(1.,.34,big);
        if (nrm.y>.9 && own.y<.02) marks=big;
    } else
#endif
    texel=calm(Blocks,uv,across,down_);
    if (texel.a<.3) discard;
#ifdef DOJO
    // In the blue light of the night the brown of the boards falls apart into green and pink spots. They keep only their grain.
    if (kind==PLAIN && nrm.y>.9 && abs(own.y)<.06) texel.rgb=vec3(1.24,.96,.56)*mix(.367,dot(texel.rgb,vec3(.30,.59,.11)),.60);
#endif
#ifdef STAGE
    vec3 dye=arena_.ColorModulator.rgb;
    if (kind==LAMP) {
        // The lamps on the wall are the wheel: those of one place burn together, and the brightest ones have this emote.
        vec2 in_=own.xy-back(nrm).xy*.1,at=floor(in_)+.5-vec2(0.,2.5);
        at.x=floor(in_.x+.5);
        float part=TAU/arena_.TextureMat[2].x,place=floor(mod(atan(-at.y,at.x)-arena_.TextureMat[2].z+part*.5+.01,TAU)/part);
        float mine=abs(place-arena_.TextureMat[2].y)<.5?1.:0.,beat=1.+.07*sin(t*2.3+place*2.)*mine;
        float bright=dot(texel.rgb,vec3(.40,.40,.20)),edge=smoothstep(.30,.62,bright);
        vec3 glass=mix(dye*dye*.8+dye*.2,mix(dye,vec3(1.),.62),edge)*(.30+.95*bright);
        vec3 c_lamp=glass*mix(.34,1.85+.25*arena_.TextureMat[2].w,mine)*beat;
        fragColor=vec4(calmed(c_lamp),1.);
        return;
    }
    // Wool in the color of the menu.
    if (kind==CLOTH) texel.rgb*=mix(vec3(dot(dye,vec3(.30,.55,.15))),dye,.92)*.72+.03;
#endif
    if (kind==ROCK) {
        vec3 c=texel.rgb*tint.rgb*1.7;
        vec3 way=normalize(arena_.ModelViewMat[3].xyz);
#if defined(SHRINE)
        c*=vec3(.46,.78,.84)*max(dot(nrm,way),0.)+vec3(.050,.100,.112)*(.6+.4*nrm.y);
#elif defined(LAKE)
        c*=vec3(1.55,.80,.46)*max(dot(nrm,way),0.)+vec3(.205,.150,.250)*(.6+.4*nrm.y)+vec3(.20,.10,.07)*max(back(nrm).z,0.);
#elif defined(DOJO)
        c*=vec3(.42,.58,.92)*max(dot(nrm,way),0.)+vec3(.060,.090,.170)*(.6+.4*nrm.y);
#else
        c*=vec3(1.5,.66,.30)*max(dot(nrm,way),0.)+vec3(.24,.115,.105)*(.5+.5*nrm.y)+vec3(1.9,.56,.12)*exp(-max(own.y+6.8,0.)*.19)*(.55-.45*nrm.y);
#endif
        // Somebody still lives in the citadel.
        c=mix(c,tint.rgb*1.7,light.b);
        fragColor=vec4(calmed(mix(c,air(look),1.-exp(-far*.0125))),1.);
        return;
    }
    float sun=dot(nrm,arena_.ModelViewMat[3].xyz)<=0.?0.:far>45.?1.:light.g*sunlight(arena_.ModelViewMat[1],arena_.ModelViewMat[2],arena_.ModelViewMat[3],world,nrm,gl_FragCoord.xy);
    vec3 c=kind==METAL?tint.rgb:kind==GRID?texel.rgb*tint.rgb:texel.rgb*tint.rgb*1.95;
    vec3 shine_=c*light.b;
    vec3 l=lit(nrm,world,light.r,sun);
    if (lamp.r+lamp.g+lamp.b>0.) l+=lamp*3.4*flicker(floor(atan(own.x,own.z)/TAU*4.));
#ifdef HELD
    l+=bowls(nrm,world);
#endif
    c*=l;
    vec3 way=normalize(arena_.ModelViewMat[3].xyz),half_=normalize(way-v);
    // Polished stone and steel catch the corona.
    float gloss=kind==METAL?.85:.20*smoothstep(.10,.30,dot(texel.rgb,vec3(.33)))+.10*max(nrm.y,0.);
#ifdef TEST
    gloss*=kind==GRID?.12:.5;
#endif
    if (sun>0.) c+=STARLIGHT*.78*pow(max(dot(nrm,half_),0.),kind==METAL?26.:46.)*sun*gloss;
#ifdef TEST
    // The floor itself is the sign here: hits light its lines from the middle outwards.
    if (marks>0.) {
        float r=length(own.xz),a=atan(own.x,own.z)/TAU+.5,full=smoothstep(.0,.5,arena_.TextureMat[2].w*4.6-r)*step(.01,arena_.TextureMat[2].w),wave=wave_(r);
        c=mix(c,colors(r,a)*(1.1+.5*wave),marks*min(1.,full*.92+wave*1.3));
    }
#else
    if (nrm.y>.9 && kind==PLAIN) {
        // Seen flat, the floor shows the red sky.
        float flat_=1.-max(-v.y,0.);
        flat_=flat_*flat_*flat_*flat_*flat_;
        if (flat_>.0005) c+=horizon(back(reflect(v,nrm)))*flat_*.42*light.r;
    }
#endif
#ifdef DOJO
    // A death runs over the wood as light.
    if (nrm.y>.9 && abs(own.y)<.06) {
        float r=length(own.xz);
        c+=colors(r,atan(own.x,own.z)/TAU)*wave_(r)*(.10+2.6*texel.rgb*tint.rgb);
    }
#endif
#ifdef TEST
    const vec2 HAZE=vec2(15.,.0125);
#elif defined(STAGE)
    const vec2 HAZE=vec2(17.,.030);
#elif defined(SHRINE)
    const vec2 HAZE=vec2(15.,.034);
#elif defined(LAKE)
    const vec2 HAZE=vec2(16.,.012);
#elif defined(DOJO)
    const vec2 HAZE=vec2(14.,.022);
#else
    const vec2 HAZE=vec2(1e9,0.);
#endif
    // Close to the camera there is none, and nobody asks for its color.
    if (far>HAZE.x) c=mix(c,air(look),1.-exp(-(far-HAZE.x)*HAZE.y));
    fragColor=vec4(calmed(c+shine_),1.);
}
