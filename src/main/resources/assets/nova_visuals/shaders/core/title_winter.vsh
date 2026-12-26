#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform Projection { mat4 ProjMat; };
#include <nova_visuals:winter.glsl>
layout(location=0) in vec3 Position;
layout(location=1) in vec2 Sprite;
layout(location=2) in vec4 Tint;
layout(location=3) in vec4 Light;
layout(location=4) in vec4 Motion; // its numbers, and how it moves
layout(location=0) out vec2 uv;
layout(location=1) out vec4 tint;
layout(location=2) out vec3 light;
layout(location=3) out vec3 world;
layout(location=4) flat out int kind;
layout(location=5) out float far;
layout(location=6) flat out vec3 glow; // a lamp, or what else shines on it

// The kinds and motions of WinterScene.
const int BULB=2,CRYSTAL=3,NEEDLE=4,SKY=5,SNOWY=6,ICE=7,HALO=8,SPARK=9,BALL=10,RAYS=11;
const int SWAY=1,TREE=2,TRAIN=3,SLEIGH=4,STAR=5,SKATER=6,WOOD=7;
mat2 turn(float a) { return mat2(cos(a),sin(a),-sin(a),cos(a)); }

void main() {
    float t=seconds();
    kind=int(Light.w*255.+.5);
    vec3 m=floor(Motion.xyz*255.+.5),p=Position;
    int how=int(Motion.w*255.+.5);
    if (how==SWAY) {
        float a=Motion.y,wind=.75+.45*sin(t*.31+p.x*.1);
        p+=a*wind*vec3(.05*sin(t*1.1+p.y+p.z*.5),.05*sin(t*1.7+p.x*.9),.20*sin(t*1.25+p.x*.45)+.06*sin(t*2.7+p.x*1.3));
    } else if (how==TREE) {
        float high=p.y/TREE_TOP;
        p.xz+=high*high*vec2(.045*sin(t*.83)+.020*sin(t*1.9+p.y*.8),.030*sin(t*.71+1.));
        // The ends of the branches are never quite still.
        p.y+=.010*sin(t*1.6+p.x*2.1+p.z*1.7)*length(p.xz-TREE_AT);
        if (kind==BALL && m.y>200.) p.xz+=.012*vec2(sin(t*2.1+m.x),cos(t*1.7+m.x));
    } else if (how==TRAIN) {
        float a=driven(t,m.x);
        vec2 out_=vec2(cos(a),sin(a)),on=vec2(out_.y,-out_.x);
        p*=1.45;
        p.y+=.345+.007*abs(sin(t*9.+m.x*2.));
        p.xz=TREE_AT+out_*(TRACK+p.z)+on*p.x;
    } else if (how==SLEIGH) {
        if (m.x>1.5) p.x+=(.50-p.y)*sin(t*10.+m.z*.06+m.y*.012)*1.5;
        if (m.x>.5) p.y+=.07*sin(t*5.+m.z*.05);
        p*=.66;
        vec3 on,at=circled(p.x,on),side=normalize(vec3(-on.z,0.,on.x));
        p=at+cross(side,on)*p.y+side*p.z;    } else if (how==STAR) {
        p.xz=turn(t*.8)*p.xz;
        p+=vec3(TREE_AT.x+.045*sin(t*.83)+.020*sin(t*1.9+5.9),TREE_TOP+.55+.02*sin(t*1.4),TREE_AT.y+.030*sin(t*.71+1.));
    } else if (how==SKATER) {
        // Two pairs that follow each other, and one alone.
        bool alone=m.x>3.5,far_=m.x>.5 && m.x<1.5 || m.x>2.5 && m.x<3.5;
        vec2 middle=alone?vec2(9.4,-3.4):far_?vec2(-6.2,-12.2):vec2(-3.6,-4.5),wide=alone?vec2(1.7,.75):far_?vec2(3.1,1.6):vec2(1.95,1.05);
        float speed=alone?.95:far_?-.62:.80,w=t*speed+m.x*.55+.25*sin(t*.7+m.x*2.);
        vec2 on=normalize(vec2(-sin(w)*wide.x,cos(w)*wide.y)*speed);
        if (m.y>.5) p.y+=(abs(p.z)-.17)*(.55*sin(t*5.+m.x)+.25);
        // They push with the feet, lean into the curve, and now and then one turns around itself in a jump.
        float own=fract(t*.085+m.x*.23),spin=smoothstep(.0,.13,own)*step(own,.13)*TAU*2.,jump=sin(clamp(own/.13,0.,1.)*3.14159);
        p.x-=.06*p.y;
        p.z+=p.y*(.09*sin(t*3.6+m.x*2.)*(1.-jump)-.12*sign(speed));
        p.xz=turn(spin)*p.xz*1.28;
        p.y=p.y*1.28+.42*jump+.012;
        p.xz=middle+vec2(cos(w),sin(w))*wide+on*p.x+vec2(-on.y,on.x)*p.z;    } else if (how==WOOD) p.x+=.0075*max(p.y,0.)*sin(t*.9+p.x*.31+p.z*.23);
    tint=Tint;
    light=Light.rgb*2.;
    uv=Sprite;
    glow=vec3(0.);
    if (kind==BULB || kind==SPARK) glow=lamp(m.x,m.z);
    else if (kind==NEEDLE && how==TREE) glow=lamp(m.x,m.z)*Motion.y;
    else if (kind==CRYSTAL) glow=Motion.xyz;
    else if (kind==SNOWY || kind==ICE) glow=glowOfTree();
    if (kind>=HALO && kind!=BALL) {
        // The corners of a light always look at the camera.
        p+=vec3(Sprite,.02);
        uv=sign(Sprite);
    }
    if (kind!=SKY && kind!=BULB && kind<HALO) light+=flashes()*(kind==SNOWY?.30:.16);
    world=p;
    vec3 at=p+ModelOffset;
    far=-at.z;
    gl_Position=ProjMat*vec4(at,1.);
}