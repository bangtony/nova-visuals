#version 330
#extension GL_ARB_separate_shader_objects : require
#extension GL_ARB_gpu_shader5 : require

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
uniform sampler2D Blocks;
#define SUN_BLOCK Sun
#include <nova_visuals:scene_light.glsl>
#include <nova_visuals:sunlight.glsl>
layout(location=0) in vec2 uv;
layout(location=1) in vec4 tint;
layout(location=2) in vec3 light;
layout(location=3) in vec3 world;
layout(location=4) flat in int kind;
layout(location=5) in float far;
layout(location=0) out vec4 fragColor;

const int LIT=1,BLINK=2,SIGN=4,GROUND=6,SKY=7,HALO=8,SPARK=9,FIRE=10;
const float TURN=6.28318530718;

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
/** The evening: violet above, a last warm light behind the hills. */
vec3 evening(float up) {
    vec3 c=mix(vec3(.60,.50,.66),vec3(.335,.335,.60),smoothstep(-.02,.17,up));
    return mix(c,vec3(.125,.135,.325),smoothstep(.10,.44,up));
}
/** Lamps change slowly, each in its own time. */
float blink(float own) {
    float t=TextureMat[0].x;
    return .62+.38*sin(t*(1.1+1.7*fract(own*7.3))+own*TURN*3.);
}

#include <nova_visuals:calm.glsl>
void main() {
    vec2 across=dFdx(uv),down=dFdy(uv);
    vec3 nrm=cross(dFdx(world),dFdy(world));
    vec3 A=ColorModulator.rgb,bright=mix(A,vec3(1.),.40);
    float t=TextureMat[0].x,way=ColorModulator.a;
    if (kind==SKY) {
        // The far picture stands still while the camera moves, so it comes from the direction.
        vec2 d=(world.xy+ModelOffset.xy)/far;
        float up=d.y;
        vec3 c=evening(up);
        vec2 cell=floor(d*95.),q=fract(d*95.)-.5;
        float h=hash(cell);
        if (h>.93) c+=vec3(.8,.85,1.)*step(max(abs(q.x),abs(q.y)),.09+.10*fract(h*91.))*(.45+.55*sin(t*(.6+h)+h*80.))*smoothstep(.12,.34,up)*.8;
        // Curtains of light in the color of the menu.
        float x=d.x*2.6+.35*noise(vec2(d.x*3.+t*.05,t*.07)),wave=.27+.055*sin(x*2.1+t*.13)+.03*sin(x*4.7-t*.17);
        float over=up-wave,ray=.45+.55*noise(vec2(x*15.+t*.12,t*.10));
        c+=mix(A,vec3(.35,.95,.80),.25+.3*smoothstep(0.,.16,over))*smoothstep(-.012,.02,over)*exp(-max(over,0.)*13.)*ray*(.34+.20*way);
        // The square moon of the game.
        vec2 m=d-vec2(.305,.236),s=abs(m);
        float body=step(max(s.x,s.y),.0235);
        vec2 crater=floor((m+.0235)/.0059);
        c+=vec3(.55,.60,.85)*exp(-dot(m,m)*210.)*.34;
        c=mix(c,vec3(.93,.95,1.)*(.86+.14*hash(crater+3.)),body);
        fragColor=vec4(c,1.);
        return;
    }
    if (kind==HALO || kind==SPARK) {
        float r=dot(uv,uv);
        if (r>=1.) discard;
        float glow=(1.-r)*(1.-r);
        glow=glow*.34+.66*exp(-r*11.);
        float own=light.r*.5,power=kind==SPARK?blink(own):.90+.07*sin(t*7.3+own*40.)*sin(t*3.1+own*17.);
        fragColor=vec4(tint.rgb*glow*tint.a*power*exp(-far*.012),1.);
        return;
    }
    vec4 texel=calm(Blocks,uv,across,down);
    if (texel.a<.3) discard;
    // The ground has two numbers there: the shadows of the presents in both of their places.
    vec3 c=texel.rgb*(kind==GROUND?vec3(mix(tint.r,tint.g,TextureMat[1].w)):tint.rgb);
    if (kind==SIGN) {
        // The signs of the banners have the color of the menu and shine while two friends come together.
        float run=.5+.5*sin(t*.9-world.y*1.3);
        c=texel.rgb*tint.rgb*mix(A,bright,.25+.35*run*way)*(.58+.24*run+.55*way);
    } else if (kind==LIT) c=mix(c,tint.rgb,.35)*1.12;
    else if (kind==BLINK) {
        // The same place gives the same time as the light around it.
        c=mix(tint.rgb,vec3(1.),.38)*(.55+.55*blink(fract(floor(world.x*6.)*.37+floor(world.y*6.)*.61)));
    } else if (kind==FIRE) {
        // Somebody has lit a fire inside.
        float f=.90+.06*sin(t*7.3+world.x*2.)+.05*sin(t*11.7+world.x*5.);
        c=mix(c,tint.rgb,.45)*f*1.18;
    } else {
        // The light of the moon is above the light of all lamps, and only it throws shadows.
        nrm=normalize(nrm);
        if (dot(nrm,world+ModelOffset)>0.) nrm=-nrm;
        float moon=sunlight(light_.ModelViewMat[1],light_.ModelViewMat[2],light_.ModelViewMat[3],world,nrm,gl_FragCoord.xy);
        c*=light*mix(.62,.80,moon)+vec3(.17,.19,.33)*max(dot(nrm,normalize(light_.ModelViewMat[3].xyz)),0.)*moon;
    }
    if (kind==GROUND) {
        // Everyone has a soft shadow below the feet.
        int count=int(TextureMat[3].z+.5);
        for (int i=0;i<count;i++) {
            vec4 one=i==0?vec4(TextureMat[1].x,TextureMat[3].x,1.,TextureMat[0].z):i==1?vec4(TextureMat[1].y,TextureMat[3].y,TextureMat[1].z,TextureMat[0].w)
                    :i<6?ModelViewMat[i-2]:TextureMat[2];
            float there=one.z*(i==1?mix(.45,1.,TextureMat[0].y):1.),flash=one.w,r=length(world.xz-one.xy);
            c*=1.-.32*there*smoothstep(.50,.04,r);
            // The snow is lit for a moment when somebody comes.
            if (flash>.006) c+=bright*exp(-r*r*1.9)*flash*.42;
        }
        // The way between them.
        if (way>0.) {
            vec2 a=vec2(TextureMat[1].x,TextureMat[3].x),b=vec2(TextureMat[1].y,TextureMat[3].y),d=b-a,q=world.xz-.5*(a+b);
            float far2=max(length(d),1e-3);
            d/=far2;
            float off=dot(q,vec2(-d.y,d.x)),along=1.-abs(dot(q,d))/max(.5*far2-.55,1e-3);
            if (abs(off)<.09 && along>0.) c=mix(c,bright,way*smoothstep(0.,.35,along)*exp(-off*off*900.)*(.35+.65*pow(.5+.5*sin(dot(world.xz,d)*14.-t*5.),3.)));
        }
        // Sparks of ice.
        vec2 cell=floor(world.xz*22.);
        float h=hash(cell);
        // Only the snow has them, and only as long as one of them is larger than a pixel.
        if (h>.975) c+=smoothstep(.72,.88,texel.g)*smoothstep(11.,6.,far-TextureMat[3].w)*vec3(.75,.85,1.)*pow(.5+.5*sin(t*(.5+h)+h*170.+world.x*3.),12.)*.55*smoothstep(1.2,-.4,world.z);
    }
    // Mist: thicker far away and near the ground, and it moves.
    // It belongs to the clearing, so it does not become thicker when the camera goes back.
    float deep=far-TextureMat[3].w;
    if (deep>7.5) {
        float mist=1.-exp((7.5-deep)*.036);
        if (deep>8. && world.y<3.6) mist+=.26*smoothstep(3.6,-.2,world.y)*smoothstep(8.,22.,deep)*(.55+.45*noise(vec2(world.x*.22-t*.10,deep*.3+t*.03)));
        c=mix(c,evening(max((world.y+ModelOffset.y)/far*.55,-.01))*.94,min(mist,.95));
    }
    fragColor=vec4(c,1.);
}
