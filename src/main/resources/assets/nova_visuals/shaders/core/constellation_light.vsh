#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:constellation_motion.glsl>
const int LAMPS=7;
layout(location=0) out vec4 farPoint;
layout(location=1) flat out vec4 depthStep;
layout(location=2) flat out vec4 heart;
layout(location=3) flat out vec4 lamp[LAMPS];

float shine(int i) {
    vec3 r=seed(float(i)+3.);
    float t=NOW-star[i].w-FLIGHT;
    float bloom=smoothstep(-.30,.10,t)*exp(-2.6*max(t,0.));
    float twinkle=.88+.12*sin(NOW*(1.7+2.6*r.y)+r.x*TAU)*sin(NOW*(.9+r.z)+r.y*TAU);
    return present(i)*smoothstep(0.,.28,t+FLIGHT)*twinkle*spark[i].w*(1.-.55*homeward(i,NOW))
          *(mix(.5,1.,smoothstep(-.55,.05,t))+.9*bloom)*(1.+.6*wave(star[i].xyz)+1.2*charge());
}

// Relative to the enemy, in units of its size. See the fragment shader.
vec3 body(vec3 p) { return (around(p)-ModelViewMat[3].xyz)/ModelViewMat[2].w; }

void main() {
    vec2 corner=vec2((gl_VertexIndex<<1)&2,gl_VertexIndex&2)*2.-1.;
    gl_Position=vec4(corner,0.,1.);
    // Reversed Z. ModelViewMat[1].w is the depth range of the device.
    mat4 inv=inverse(ProjMat*mat4(mat3(ModelViewMat)));
    farPoint=inv*vec4(corner,1.-ModelViewMat[1].w,1.);
    depthStep=inv[2]*ModelViewMat[1].w;

    // Seven lamps carry up to twenty stars. A group shines from between its stars,
    // closer to the brightest one, so a new star joins without a jump.
    int stars=int(TextureMat[3].x+.5);
    for(int k=0;k<LAMPS;k++) {
        vec4 sum=vec4(0.);
        for(int i=k;i<stars;i+=LAMPS) {
            float w=shine(i);
            sum+=vec4(w*place(i,0.),w);
        }
        lamp[k]=vec4(body(sum.xyz/max(sum.w,1e-4)),sum.w);
    }
    heart=vec4(body(vec3(0.,.35,-.3)),FINALE<0.?0.:9.*smoothstep(0.,BOOM,FINALE)*exp(-3.6*max(boom(),0.)));
}
