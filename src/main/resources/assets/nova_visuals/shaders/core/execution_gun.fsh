#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:execution.glsl>
uniform sampler2D Color;  // the color and how much of it is metal
uniform sampler2D Detail; // the normal to the right and up, the roughness
layout(location=0) in vec2 uv;
layout(location=1) in vec3 at;
layout(location=2) in vec3 place;
layout(location=3) in vec3 normal;
layout(location=4) flat in ivec2 part;
layout(location=0) out vec4 fragColor;

// The room around: a bright sky with a soft window, a dark horizon, the ground. A rough surface sees all of it at once.
vec3 room(vec3 r,float rough) {
    float soft=mix(0.05,0.75,rough);
    float sky=smoothstep(-soft,soft+0.35,r.y),window=exp(-pow((r.y-0.58)/(0.16+0.5*rough),2.0))*(0.55+0.45*sin(3.0*atan(r.z,r.x)+0.6)*(1.0-rough));
    vec3 c=mix(vec3(0.34,0.33,0.31),vec3(0.70,0.75,0.84),sky)+vec3(1.0,0.97,0.90)*window*(0.85-0.45*rough);
    return c-0.10*exp(-pow(r.y/(0.07+0.4*rough),2.0));
}
float shine(vec3 n,vec3 h,float rough) {
    float a=max(rough*rough,0.03),k=max(dot(n,h),0.0),d=k*k*(a*a-1.0)+1.0;
    return a*a/(d*d);
}
void main() {
    int bone=part.x;
    float shown=bone==16?1.0:Shown.w;
    if (shown<0.999) {
        // It comes and goes in pixels.
        vec3 cell=floor(at*2.0+64.0);
        if (hash(cell+float(bone)*17.0)>=shown) discard;
    }
    vec4 color=texture(Color,uv);
    vec4 detail=texture(Detail,uv);
    vec3 dx=dFdx(place),dy=dFdy(place),flat0=cross(dx,dy),view=normalize(Eye.xyz-place),n=normalize(normal);
    float turned=dot(flat0,n)<0.0?-1.0:1.0;
    vec2 ux=dFdx(uv)*vec2(4.0,3.0),uy=dFdy(uv)*vec2(4.0,3.0);
    vec3 px=cross(dy,n)*turned,py=cross(n,dx)*turned,t=px*ux.x+py*uy.x,b=px*ux.y+py*uy.y;
    vec2 bump=(detail.rg*255.0-128.0)/127.0;
    float size=inversesqrt(max(max(dot(t,t),dot(b,b)),1e-20));
    n=normalize(n*sqrt(max(0.05,1.0-dot(bump,bump)))+(t*bump.x-b*bump.y)*size);
    // The inner sides of thin parts.
    if (dot(n,view)<-0.35) n=-n;

    vec3 base=min(pow(color.rgb,vec3(0.92))*1.28,vec3(1.0));
    float metal=color.a,rough=clamp(detail.b,0.16,1.0);
    if (bone==16) { base=vec3(0.95,0.66,0.22)*(0.75+0.5*color.g); metal=1.0; rough=0.22; }
    else if (part.y==0 && Look.x>0.5) {
        float worn=0.72+0.75*(color.g-0.42);
        if (Look.x<1.5) {
            // Flames from the grip to the muzzle.
            float y=at.y*1.15+0.4*abs(at.z),wave=noise(vec2(at.x*1.1-2.0,y*1.6))*2.3+noise(vec2(at.x*2.6,y*3.4+9.0))*0.9;
            float front=(at.x*0.36-0.62)+wave*0.75-0.55*abs(fract(y*0.85+0.2)-0.5)*4.0;
            vec3 fire=mix(vec3(1.0,0.80,0.16),vec3(0.96,0.34,0.03),smoothstep(-0.4,0.75,front));
            fire=mix(fire,vec3(0.62,0.05,0.01),smoothstep(0.65,1.10,front));
            float inside=1.0-smoothstep(1.12,1.20,front);
            base=mix(vec3(0.040,0.036,0.042),fire,inside)*mix(0.8,1.2,worn);
            metal=mix(0.9,0.35,inside);
            rough=mix(0.24,0.30,inside);
        } else {
            vec2 q=at.xy*1.25;
            float vine=abs(sin(q.x*2.4+1.6*sin(q.y*3.1))+0.8*sin(q.y*4.2+1.3*cos(q.x*1.9)));
            base=vec3(1.0,0.68,0.22)*mix(0.50,1.0,smoothstep(0.10,0.30,vine))*mix(0.75,1.15,worn);
            metal=1.0;
            rough=clamp(rough*0.7,0.16,0.5);
        }
    }
    float since=Muzzle.w;
    vec3 own=lightAt(n,place),f0=mix(vec3(0.045),base,metal),edge=f0+(max(vec3(1.0-rough),f0)-f0)*pow(1.0-max(dot(n,view),0.0),5.0);
    vec3 result=base*(1.0-metal)*own+edge*room(reflect(-view,n),rough)*1.30*(0.12+0.88*Light.rgb);
    vec3 sun=normalize(vec3(0.35,0.8,0.45));
    result+=edge*Light.rgb*min(shine(n,normalize(sun+view),rough),14.0)*0.13*max(dot(n,sun),0.0);
    if (Right.w>0.0) {
        // The flash runs along every edge.
        vec3 to=Muzzle.xyz-place;
        float far=dot(to,to);
        to*=inversesqrt(far+1e-4);
        result+=vec3(1.0,0.64,0.30)*Right.w*(edge*min(shine(n,normalize(to+view),max(rough,0.3)),6.0)*0.55+base*0.35*max(dot(n,to),0.0))/(0.25+2.0*far);
    }
    if (since>0.0 && since<9.0) {
        // Hot powder in the slots of the barrel cools down.
        if (bone==13) result+=vec3(1.0,0.32,0.07)*exp(-since*3.2)*smoothstep(6.1,7.1,at.x)*smoothstep(0.5,1.2,at.y)*0.75*(0.4+0.6*noise(at.xy*3.0));
        if (Look.y>0.5) {
            float cloud=noise(at.xy*2.3+at.z*3.0)*0.62+noise(at.xy*6.1+at.z*7.0+9.0)*0.38,d=cloud-0.735+0.10*smoothstep(3.0,7.2,at.x);
            float cover=smoothstep(0.0,max(fwidth(d),1e-4)*1.4,d)*smoothstep(0.0,0.05,since);
            result=mix(result,vec3(0.30,0.010,0.010)*own+0.10*room(reflect(-view,n),0.25)*Light.rgb,cover*0.92);
        }
    }
    fragColor=vec4(result,1.0);
}
