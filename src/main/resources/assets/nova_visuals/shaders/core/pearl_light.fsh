#version 330
#extension GL_ARB_separate_shader_objects : require
// Light of one pearl on the finished surfaces, and a soft glow in the air around it.
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;     // 0: the pearl, its power. 1: the landing, its power. 2: height of the beam, light, glow, share of the glow for the pearl
    vec4 ColorModulator; // color, or red -1 for RGB
    vec3 ModelOffset;
};
uniform sampler2D Scene;
uniform sampler2D WorldDepth;
layout(location=0) in vec4 farPoint;
layout(location=1) flat in vec4 depthStep;
layout(location=0) out vec4 fragColor;
#define AMBIENT ModelViewMat[0].w
#define SPIN ModelViewMat[2].w
#define HEIGHT TextureMat[2].x
#define LIGHT TextureMat[2].y
#define GLOW TextureMat[2].z
const float REACH=7.5;
const mat3 PRISM=mat3(1.,.05,.16, .04,1.,.28, .14,.18,1.);

vec3 at(vec4 ray,float z) {
    vec4 p=ray+z*depthStep;
    return p.xyz/max(p.w,1e-7);
}
float window(float q) { q=max(1.-q/(REACH*REACH),0.); return q*q; }
// Distance is measured to the closest point of the beam, so the whole wall next to it is lit.
vec3 nearest(vec3 p) { return TextureMat[1].xyz+vec3(0.,clamp(p.y-TextureMat[1].y,0.,HEIGHT),0.)-p; }
float lamp(vec3 to,vec3 n,float power) {
    float q=dot(to,to);
    return power*max(dot(n,to)*inversesqrt(max(q,1e-6))*.85+.15,0.)*window(q)/(1.+.55*q);
}
// The most that a lamp can give at this distance, whatever way the surface faces.
float most(float q,float power) {
    if(ColorModulator.r<0.) { q=max(sqrt(q)-1.05,0.); q*=q; power*=2.3; }
    return power*window(q)/(1.+.55*q);
}
// Three colored lamps circle around one point. Their patches of light mix to white in the middle.
vec3 lit(vec3 to,vec3 n,float power) {
    if(ColorModulator.r>=0.) return ColorModulator.rgb*ColorModulator.rgb*lamp(to,n,power);
    vec3 sum=vec3(0.);
    for(int i=0;i<3;i++) {
        float a=SPIN+float(i)*2.0943951;
        sum+=PRISM[i]*lamp(to+vec3(cos(a),0.,sin(a))*1.05,n,power*.62);
    }
    return sum;
}
// How close the look passes by a lamp, if nothing stands in front of it.
float halo(vec3 way,float depth,vec3 l,float power) {
    if(power<=0.) return 0.;
    float t=dot(way,l);
    vec3 off=l-way*t;
    return power*exp(-dot(off,off)*3.2)*smoothstep(-.7,.4,depth-t)*smoothstep(.3,2.5,t);
}
void main() {
    vec4 ax=dFdx(farPoint),ay=dFdy(farPoint);
    ivec2 px=ivec2(gl_FragCoord.xy);
    vec3 p=at(farPoint,texelFetch(WorldDepth,px,0).r),toPearl=TextureMat[0].xyz-p,toLand=nearest(p);
    vec3 add=vec3(0.);
    if(GLOW>0.) {
        float depth=length(p);
        vec3 way=p/max(depth,1e-4);
        float h=halo(way,depth,TextureMat[0].xyz,min(TextureMat[0].w,1.2)*TextureMat[2].w)+halo(way,depth,TextureMat[1].xyz,min(TextureMat[1].w,1.2)*.7);
        if(h>.004) {
            vec3 tint=ColorModulator.r>=0.?ColorModulator.rgb:PRISM*(.45+.55*cos(SPIN*1.3-vec3(0.,2.0943951,4.1887902)));
            add=max(tint,0.)*h*GLOW*.17;
        }
    }
    float fromPearl=TextureMat[0].w>0.?most(dot(toPearl,toPearl),TextureMat[0].w):0.,fromLand=TextureMat[1].w>0.?most(dot(toLand,toLand),TextureMat[1].w):0.;
    // Too weak to change even one step of brightness: leave before the costly part.
    if((fromPearl+fromLand)*LIGHT>.004) {
        bool pearl=fromPearl>0.,land=fromLand>0.;
        // The face of the block, from the neighbour that lies on the same surface.
        vec3 r=at(farPoint+ax,texelFetch(WorldDepth,px+ivec2(1,0),0).r)-p,l=p-at(farPoint-ax,texelFetch(WorldDepth,px-ivec2(1,0),0).r);
        vec3 u=at(farPoint+ay,texelFetch(WorldDepth,px+ivec2(0,1),0).r)-p,d=p-at(farPoint-ay,texelFetch(WorldDepth,px-ivec2(0,1),0).r);
        vec3 n=cross(dot(l,l)<dot(r,r)?l:r,dot(d,d)<dot(u,u)?d:u);
        n*=inversesqrt(max(dot(n,n),1e-20));
        if(dot(n,p)>0.) n=-n;
        vec3 light=vec3(0.);
        if(pearl) light+=lit(toPearl,n,TextureMat[0].w);
        if(land) light+=lit(toLand,n,TextureMat[1].w);
        light*=LIGHT;
        if(max(light.r,max(light.g,light.b))>.004) {
            // The surface keeps its own color. Night light is blue, and that is taken out too.
            vec3 scene=texelFetch(Scene,px,0).rgb;
            vec3 surface=scene/mix(vec3(.80,.88,1.16),vec3(1.),smoothstep(.3,.8,AMBIENT));
            surface/=max(AMBIENT,max(surface.r,max(surface.g,surface.b)));
            add+=surface*(1.-exp(-light))*(1.-.7*scene);
        }
    }
    if(max(add.r,max(add.g,add.b))<.002) discard;
    fragColor=vec4(add,0.);
}
