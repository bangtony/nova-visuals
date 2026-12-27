#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:execution.glsl>
uniform sampler2D Flight;
layout(location=0) flat out ivec2 texel; // of the skin. Below 0 it is flesh
layout(location=1) out vec4 smoothed; // the round normal, how far the cube has become a torn piece
layout(location=2) flat out float seed;
layout(location=3) out vec3 local;
layout(location=4) out vec3 place;
// A torn piece: rounder than a cube, longer to one side, with bumps and with bits broken off.
vec3 torn(vec3 p,float seed) {
    vec3 k=fract(seed*vec3(17.0,41.0,73.0)),r=normalize(p);
    float bump=0.16*sin(dot(r,vec3(3.1,1.7,2.3))+k.x*6.3)+0.11*sin(dot(r,vec3(-4.3,5.1,2.9))+k.y*6.3)+0.07*sin(dot(r,vec3(6.7,-5.9,8.3))+k.z*6.3);
    p=mix(p,r*1.12,0.72)*(0.92+bump);
    for (int i=0;i<3;i++) {
        vec3 cut=normalize(fract(seed*vec3(29.0,53.0,97.0)*(1.0+0.37*float(i)))-0.5+1e-3);
        p-=cut*max(0.0,dot(p,cut)-(0.42+0.30*fract(seed*float(11+13*i))));
    }
    // Bone comes in thin splinters.
    return p*(seed>0.90?vec3(0.24,0.20+0.12*k.y,0.55+0.45*k.z):vec3(0.62,0.50,0.62)+vec3(0.62,0.52,0.62)*k*k);
}
// The cubes that the head was made of. ExecutionFlight worked out where each of them jumps and comes to rest.
void main() {
    int id=gl_VertexIndex/216,quad=gl_VertexIndex/4%54,q=quad/9,c=gl_VertexIndex%4;
    float t=Muzzle.w;
    vec4 shape=texelFetch(Flight,ivec2(0,id),0),spin=texelFetch(Flight,ivec2(1,id),0),start=texelFetch(Flight,ivec2(2,id),0),speed=texelFetch(Flight,ivec2(3,id),0);
    seed=hash(float(id)+0.5);
    texel=ivec2(-1);
    float left=clamp((Aim.w-seed*0.35)/0.65*4.0,0.0,1.0);
    if (t<0.0 || left<=0.0) {
        gl_Position=vec4(0.0,0.0,-1.0,1.0);
        smoothed=vec4(0.0);
        local=place=vec3(0.0);
        return;
    }
    for (int k=1;k<6;k++) {
        vec4 next=texelFetch(Flight,ivec2(2+2*k,id),0);
        if (next.w>t) break;
        start=next;
        speed=texelFetch(Flight,ivec2(3+2*k,id),0);
    }
    float dt=t-start.w;
    vec3 middle=start.xyz+speed.xyz*dt-vec3(0.0,0.5*Light.w*dt*dt*speed.w,0.0);
    // Every side has nine squares.
    vec2 st=(vec2(quad%3,quad/3%3)+vec2(c==1||c==2?1.0:0.0,c>=2?1.0:0.0))/1.5-1.0;
    vec3 n=vec3(0.0),p;
    if (q==0) { n.z=1.0; p=vec3(st,1.0); }
    else if (q==1) { n.x=-1.0; p=vec3(-1.0,st); }
    else if (q==2) { n.x=1.0; p=vec3(1.0,st); }
    else if (q==3) { n.z=-1.0; p=vec3(st,-1.0); }
    else { n.y=q==4?1.0:-1.0; p=vec3(st.x,n.y,st.y); }
    ivec3 cell=ivec3(shape.xyz+0.5);
    if (shape.w<1.5) {
        // Only what was outside has the skin.
        if (q==0 && cell.z==7) texel=ivec2(8+cell.x,15-cell.y);
        else if (q==1 && cell.x==0) texel=ivec2(cell.z,15-cell.y);
        else if (q==2 && cell.x==7) texel=ivec2(23-cell.z,15-cell.y);
        else if (q==3 && cell.z==0) texel=ivec2(31-cell.x,15-cell.y);
        else if (q==4 && cell.y==7) texel=ivec2(8+cell.x,cell.z);
        else if (q==5 && cell.y==0) texel=ivec2(16+cell.x,cell.z);
        else if (Look.y<0.5) texel=cell.z==7?ivec2(8+cell.x,15-cell.y):cell.x==0?ivec2(cell.z,15-cell.y):cell.x==7?ivec2(23-cell.z,15-cell.y)
                :cell.z==0?ivec2(31-cell.x,15-cell.y):cell.y==7?ivec2(8+cell.x,cell.z):ivec2(16+cell.x,cell.z);
    }
    local=p*shape.w*0.5+vec3(cell);
    // Nothing is a cube any more once it has come loose.
    float loose=smoothstep(0.0,0.045,t);
    n=normalize(mix(n,normalize(p),loose));
    p=mix(p,torn(p,seed),loose);
    // It comes to rest on one of its sides.
    float angle=spin.x*min(t,spin.y),s=sin(angle),o=cos(angle);
    if (spin.z<0.5) { p.yz=vec2(o*p.y-s*p.z,s*p.y+o*p.z); n.yz=vec2(o*n.y-s*n.z,s*n.y+o*n.z); }
    else { p.xy=vec2(o*p.x-s*p.y,s*p.x+o*p.y); n.xy=vec2(o*n.x-s*n.y,s*n.x+o*n.y); }
    // The head was tilted. Its cubes lose that turn on the way.
    float tilt=Tilt.x*(1.0-smoothstep(0.0,0.25,t)),rs=sin(tilt),ro=cos(tilt);
    p.xy=vec2(ro*p.x-rs*p.y,rs*p.x+ro*p.y);
    n.xy=vec2(ro*n.x-rs*n.y,rs*n.x+ro*n.y);
    float hs=sin(Look.z),ho=cos(Look.z);
    p.xz=vec2(ho*p.x+hs*p.z,ho*p.z-hs*p.x);
    n.xz=vec2(ho*n.x+hs*n.z,ho*n.z-hs*n.x);
    // The physics takes it for a cube, so what is flatter sinks to the ground at last.
    place=middle+p*shape.w*0.5*0.9375/16.0*left-vec3(0.0,shape.w*0.011*smoothstep(spin.y-0.15,spin.y,t),0.0);
    smoothed=vec4(n,loose);
    gl_Position=ToClip*vec4(place,1.0);
}
