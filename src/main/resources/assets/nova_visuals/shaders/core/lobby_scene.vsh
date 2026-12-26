#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;   // the third to the sixth player: x, z, how much is there, the light with which they come
    mat4 TextureMat;     // [0] seconds, whether the friend is online, the light with which the first two come; [1] x of the first two, whether there
                         // is a second one, how far the presents are aside; [2] the seventh; [3] z of the first two, how many there are, how far the camera is back
    vec4 ColorModulator; // the accent, and how close the way to the friend is
    vec3 ModelOffset;
};
layout(location=0) in vec3 Position;
layout(location=1) in vec2 Sprite;
layout(location=2) in vec4 Tint;
layout(location=3) in vec4 Light;
layout(location=0) out vec2 uv;
layout(location=1) out vec4 tint;
layout(location=2) out vec3 light;
layout(location=3) out vec3 world;
layout(location=4) flat out int kind;
layout(location=5) out float far;

// The kinds of LobbyScene.
const int CLOTH=3,SIGN=4,FLYER=5,GIFT=11;
void main() {
    float t=TextureMat[0].x;
    kind=int(Light.w*255.+.5);
    vec3 p=Position;
    if (kind==CLOTH || kind==SIGN) {
        // The lower end of the cloth moves most.
        float loose=clamp((8.2-p.y)/7.,0.,1.);
        loose*=loose;
        p.z+=loose*(.26*sin(t*1.05+p.x*.75-p.y*.55)+.09*sin(t*2.3+p.x*2.1+p.y*.9));
        p.x+=loose*.10*sin(t*.72+p.y*.35);
    } else if (kind==FLYER) {
        // To and fro above the players, and it sways as it flies. The numbers are the ones of its place.
        vec3 middle=vec3(0.,3.75,-7.),q=p-middle;
        float lean=.12*cos(t*.31);
        q.xy=mat2(cos(lean),sin(lean),-sin(lean),cos(lean))*q.xy;
        float turn=.55*cos(t*.31);
        q.xz=mat2(cos(turn),-sin(turn),sin(turn),cos(turn))*q.xz;
        // The present hangs behind.
        q.x-=max(0.,-q.y)*.16*cos(t*.31-.6);
        p=middle+q+vec3(2.5*sin(t*.31),.13*sin(t*1.25)+.10*sin(t*.62),-.5*cos(t*.31));
    } else if (kind==GIFT) p.x+=sign(p.x)*2.4*TextureMat[1].w;
    world=p;
    uv=Sprite;
    tint=Tint;
    light=Light.rgb*2.;
    vec3 at=p+ModelOffset;
    far=-at.z;
    gl_Position=ProjMat*vec4(at,1.);
}
