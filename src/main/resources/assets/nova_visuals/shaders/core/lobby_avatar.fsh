#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;     // as in studio_avatar.vsh, and [2].w seconds
    vec4 ColorModulator; // the accent, and how much of the player is only a projection
    vec3 ModelOffset;
};
uniform sampler2D Skin;
layout(location=0) in vec2 uv;
layout(location=1) flat in vec3 normal;
layout(location=2) in vec2 place;
layout(location=0) out vec4 fragColor;
void main() {
    vec4 pixel=texture(Skin,uv);
    if(pixel.a<.05) discard;
    vec3 n=normalize(normal),A=ColorModulator.rgb;
    // The evening sky, a soft light from the front, warm lamps at both sides behind, and the color of the menu as an edge.
    float up=.5+.5*n.y,front=max(dot(n,normalize(vec3(-.25,.45,.85))),0.);
    float leftLamp=max(dot(n,vec3(-.86,.16,-.10)),0.),rightLamp=max(dot(n,vec3(.86,.22,.05)),0.),behind=max(dot(n,vec3(0.,.35,-.94)),0.);
    vec3 lit=vec3(.47,.50,.64)*(.55+.45*up)+vec3(.60,.59,.60)*front;
    lit+=vec3(1.,.76,.54)*(leftLamp*.24+rightLamp*.28)+A*(behind*.5+(leftLamp+rightLamp)*.10);
    lit*=mix(.76,1.,smoothstep(-.1,1.15,place.x))*place.y;
    // The snow throws light back.
    lit+=vec3(.16,.18,.26)*max(-n.y,0.)+A*exp(-max(place.x,0.)*2.6)*.10;
    lit+=TextureMat[3].rgb*TextureMat[3].a*exp(-place.x*1.3)*(.62-.38*n.y);
    vec3 color=pixel.rgb*lit;
    color=min(color,1.-exp(-color*2.9)*.62);
    float away=ColorModulator.a,alpha=pixel.a;
    if(away>0.) {
        // Whoever is offline is only a projection made of light.
        float t=TextureMat[2].w,line=.5+.5*sin(place.x*95.-t*5.),sweep=exp(-pow(fract(place.x*.42-t*.16)-.5,2.)*90.);
        vec3 ghost=mix(A,vec3(.65,.85,1.),.42)*(dot(color,vec3(.4,.6,.35))*.95+.12+.20*sweep)*(.72+.28*line);
        color=mix(color,ghost,away);
        alpha*=mix(1.,.62+.12*line+.18*sweep,away);
    }
    fragColor=vec4(color,alpha);
}
