#version 330
#extension GL_ARB_separate_shader_objects : require
#extension GL_ARB_gpu_shader5 : require
// The player in the sun of the beach, in the evening and at night, see lobby_avatar.fsh.
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator; // the light of the hour
    vec3 ModelOffset;
} body;
#define BEACH Beach
#include <nova_visuals:beach.glsl>
#include <nova_visuals:sunlight.glsl>
uniform sampler2D Skin;
layout(location=0) in vec2 uv;
layout(location=1) flat in vec3 normal;
layout(location=2) in vec2 place;
layout(location=3) in vec3 seen;
layout(location=0) out vec4 fragColor;
void main() {
    vec4 pixel=texture(Skin,uv);
    if (pixel.a<.05) discard;
    vec3 n=normalize(normal),world=seen-ModelOffset;
    float sun=sunlight(ModelViewMat[1],ModelViewMat[2],ModelViewMat[3],world,n,gl_FragCoord.xy);
    float open=place.y*mix(.70,1.,smoothstep(-.1,1.0,place.x));
    vec3 light=lit(n,open,sun,0.);
    // The sun comes from behind in the evening, so the sky and the sand have to light the face.
    light+=vec3(.20,.17,.12)*daytime()*max(n.z,0.)+(vec3(.42,.32,.30)*max(n.z,0.)+vec3(1.,.55,.22)*.30*max(dot(n,vec3(.55,.2,-.3)),0.))*evening()+vec3(.38,.42,.52)*midnight()*max(n.z,0.);
    // A torch burns on the left.
    light+=vec3(1.,.55,.22)*max(dot(n,normalize(vec3(-.75,.25,-.35))),0.)*(evening()*.35+midnight()*.75)*(.93+.07*sin(seconds()*9.));
    light+=vec3(.30,.23,.14)*daytime()*max(-n.y,0.);
    light+=body.TextureMat[3].rgb*body.TextureMat[3].a*exp(-place.x*1.3)*(.62-.38*n.y);
    vec3 c=pixel.rgb*light;
    c=calmed(c);
    float away=body.ColorModulator.a,alpha=pixel.a;
    if (away>0.) {
        // Whoever is offline is only a projection made of light, as in lobby_avatar.fsh.
        vec3 A=body.ColorModulator.rgb;
        float t=body.TextureMat[2].w,line=.5+.5*sin(place.x*95.-t*5.),sweep=exp(-pow(fract(place.x*.42-t*.16)-.5,2.)*90.);
        vec3 ghost=mix(A,vec3(.65,.85,1.),.42)*(dot(c,vec3(.4,.6,.35))*.95+.12+.20*sweep)*(.72+.28*line);
        c=mix(c,ghost,away);
        alpha*=mix(1.,.62+.12*line+.18*sweep,away);
    }
    fragColor=vec4(c,alpha);
}