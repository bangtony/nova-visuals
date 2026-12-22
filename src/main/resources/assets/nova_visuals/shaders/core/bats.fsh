#version 330
#extension GL_ARB_separate_shader_objects : require
layout(location=0) in vec2 texel;
layout(location=1) flat in float part; // 0 body, 1 wing, 2 ear, 3 tail, 4 eye, 5 glow
layout(location=2) flat in vec4 fur;
layout(location=3) flat in vec3 skin;
layout(location=0) out vec4 fragColor;
// Two bits for every pixel: empty, fur, skin in the shade, skin.
const int WING[9]=int[9](0x550,0x1be5,0x556fc,0x5b960,0x67e90,0x79f00,0xbd800,0xb0000,0x80000);
const int EAR[5]=int[5](0x4,0x9,0x2d,0x2d,0x2d);
const int TAIL[2]=int[2](0x26,0x4);
void main() {
    int id=int(part+.5);
    vec3 col=fur.rgb;
    if(id==5) {
        float rest=1.-min(dot(texel,texel),1.);
        fragColor=vec4(skin*rest*rest*rest,0.);
        return;
    }
    if(id==4) col=vec3(1.);
    else if(id>0) {
        ivec2 p=ivec2(floor(texel));
        int row=id==1?WING[clamp(p.y,0,8)]:id==2?EAR[clamp(p.y,0,4)]:TAIL[clamp(p.y,0,1)];
        int ink=(row>>(2*clamp(p.x,0,id==1?9:2)))&3;
        if(ink==0) discard;
        if(ink>1) col=skin*(ink==2?.69:1.);
    }
    fragColor=vec4(col,fur.a);
}
