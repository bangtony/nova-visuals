#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
#include <nova_visuals:arena.glsl>
#ifdef HELD
layout(std140) uniform Held { mat4 Grip; }; // from the sword to the camera
#endif
layout(location=0) in vec3 Position;
layout(location=1) in vec2 Sprite;
layout(location=2) in vec4 Tint;
layout(location=3) in vec4 Light;  // how free, how much sun, how much it shines itself, and what it is
layout(location=4) in vec4 Motion; // the light of the fires, or its numbers and how it moves
layout(location=0) out vec2 uv;
layout(location=1) out vec4 tint;
layout(location=2) out vec3 light;
layout(location=3) out vec3 world; // turned with the camera
layout(location=4) flat out int kind;
layout(location=5) out float far;
layout(location=6) out vec3 lamp;
layout(location=7) out vec3 own;   // the place in the world, or the way into the sky
// The kinds of KillArena.
const int SKY=1,HALO=2,FIRE=10;
const int CHAINED=2,FLOATS=3,SWAY=6,CURTAIN=7,CROWD=8,RISES=9,SINKS=10;
void main() {
    float t=seconds();
    kind=int(Light.w*255.+.5);
    int how=int(Motion.w*255.+.5);
    vec3 p=Position,m=floor(Motion.xyz*255.+.5);
    uv=Sprite;
    tint=Tint;
    light=Light.xyz;
    lamp=how==0?Motion.xyz:vec3(0.);
    if (kind==SKY) {
#ifdef MIRRORED
        // Water never shows what is above the line where it ends.
        vec4 ahead=ProjMat*vec4(0.,0.,-1.,0.);
        p.y=min(p.y,ahead.y/ahead.w+.01);
#endif
        // Behind everything, whatever way the camera looks.
        own=back((inverse(ProjMat)*vec4(p.xy,ProjMat[3][2],1.)).xyz);
        far=3000.;
#ifdef MIRRORED
        own.y=-own.y;
#endif
        world=vec3(0.);
        gl_Position=vec4(p.xy,.05/far,1.);
        return;
    }
#ifdef HELD
    world=(Grip*vec4(p,1.)).xyz;
    own=world-arena_.ModelOffset;
    gl_Position=ProjMat*vec4(world,1.);
    far=gl_Position.w;
    world-=arena_.ModelOffset;
    return;
#endif
    if (how==CHAINED) {
        // The chains swing, in the middle more than at their ends.
        float k=Motion.y*Motion.y,a=m.x*.7;
        p+=k*vec3(.34*sin(t*.61+a),.10*sin(t*.83+a*2.),.26*sin(t*.47+a*1.7));
        lamp=vec3(.02,.03,.04);
    } else if (how==FLOATS) {
        // Broken stones still hang where they broke off.
        float a=m.x*.37;
        p+=vec3(.05*sin(t*.31+a*3.),.13*sin(t*.42+a),.05*cos(t*.27+a*5.));
    } else if (how==SWAY) {
        // Leaves and paper in the wind.
        float a=m.x*.13,k=Motion.y;
        p+=k*vec3(.10*sin(t*.9+a+p.y)+.03*sin(t*2.7+p.z*3.),.03*sin(t*1.3+a*2.+p.x),.07*sin(t*.8+a*1.7+p.y));
        lamp=vec3(1.,.50,.30)*Motion.z*.25;
    }
#ifdef HALL
    else if (how==RISES) {
        // The easel of the canvas comes up out of the floor.
        float up=arena_.TextureMat[0].y;
        p.y-=(1.-up)*4.6;
        lamp=vec3(.10,.075,.055)*up;
        if (up<=0.) p=vec3(0.,-60.,0.);
    } else if (how==SINKS) {
        p.y-=arena_.TextureMat[0].z*1.3;
        lamp=arena_.ColorModulator.rgb*Motion.z*(1.-arena_.TextureMat[0].z);
    }
#endif
#ifdef STAGE
    else if (how==CURTAIN) {
        // Every column of wool slides to its side. The edges never stand between the eye and the player.
        float side=m.y>.5?1.:-1.;
        vec3 eye=back(-arena_.ModelOffset);
        float open=arena_.TextureMat[0].w,late=smoothstep(0.,1.,clamp(open*1.35-.35*Motion.z,0.,1.));
        p.x+=side*late*(m.x*.05+arena_.TextureMat[0].y+max(0.,side*eye.x/max(eye.z,.5)*p.z)*1.4);
        p.z+=.10*sin(late*3.1416)*sin(m.z*.05+t*5.);
    } else if (how==CROWD) {
        // They cannot sit still while something happens.
        float a=m.x*.7,k=arena_.TextureMat[2].w;
        p.y+=k*.07*abs(sin(t*(2.6+.9*Motion.y)+a));
        p.x+=.012*sin(t*.8+a)*Motion.z;
        lamp=vec3(.035,.026,.018);
    }
#endif
    own=p;
#ifdef MIRRORED
    // What the lake shows is the same once more, upside down. The light stays as it is above.
    vec3 above=turned(p);
    p.y=2.*WATER-p.y;
#endif
    p=turned(p);
    if (kind==HALO) {
        p.xy+=Sprite;
        // In front of what it surrounds.
        p+=normalize(-arena_.ModelOffset-p)*.25;
        uv=Sprite/max(abs(Sprite.x),1e-4);
    } else if (kind==FIRE) {
        // The flames turn to the camera. Their numbers are the corner and the size.
        vec2 k=Motion.xy*2.-1.;
        p.x+=k.x*Motion.z*2.+.05*max(k.y,0.)*sin(t*4.3+p.z*3.)*Motion.z*2.;
        p.y+=(k.y+1.)*Motion.z*2.*(.94+.10*sin(t*7.7+own.x*3.));
    }
    world=p;
    gl_Position=ProjMat*vec4(p+arena_.ModelOffset,1.);
    far=gl_Position.w;
#ifdef MIRRORED
    world=above;
#endif
}
