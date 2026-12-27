#version 330
#extension GL_ARB_separate_shader_objects : require
#extension GL_ARB_gpu_shader5 : require
// Somebody on the arena, see KillStage. They come and go in the pixels of their skin, and the edge of what is left glows.
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;     // see studio_avatar.vsh, [3] how much a hit hurts, how much the cursor marks them
    vec4 ColorModulator; // the color of the edge, how much of them is gone
    vec3 ModelOffset;
} body_;
#define ARENA Arena
#include <nova_visuals:arena.glsl>
#include <nova_visuals:sunlight.glsl>
uniform sampler2D Skin;
layout(location=0) in vec2 uv;
layout(location=1) flat in vec3 normal;
layout(location=2) in vec2 place;
layout(location=3) in vec3 seen;
layout(location=0) out vec4 fragColor;
void main() {
    vec4 pixel=texture(Skin,uv);
    if (pixel.a<.1) discard;
    float gone=body_.ColorModulator.a,rest=1.;
    if (gone>0.) {
        rest=hash(floor(uv*64.)+3.)*.62+.38*clamp(1.-place.x/2.,0.,1.)-gone*1.06+.03;
        if (rest<0.) discard;
    }
    vec3 n=normalize(normal),world=seen-arena_.ModelOffset;
    float sun=sunlight(arena_.ModelViewMat[1],arena_.ModelViewMat[2],arena_.ModelViewMat[3],world,n,gl_FragCoord.xy);
    float open=place.y*mix(.74,1.,smoothstep(-.1,1.,place.x));
    vec3 l=lit(n,world,open,sun)+bowls(n,world)+(RIM.r<.4?vec3(.05):vec3(.30,.27,.30))*max(n.z,0.)*open;
    vec3 c=pixel.rgb*pixel.rgb*.35+pixel.rgb*.65;
    float hurt=body_.TextureMat[3].x;
    c=mix(c,vec3(.95,.12,.08),hurt*.55);
    c=c*l*1.12+vec3(.55,.05,.03)*hurt*.35;
    // The light behind them draws their edge.
    vec3 v=normalize(seen);
    float edge=pow(1.-max(dot(n,-v),0.),3.);
    c+=RIM*edge*.20*open;
    c+=body_.ColorModulator.rgb*body_.TextureMat[3].y*(.10+.55*edge);
    if (gone>0.) c+=body_.ColorModulator.rgb*(smoothstep(.10,0.,rest)*2.4+.25*gone);
    fragColor=vec4(calmed(c),1.);
}
