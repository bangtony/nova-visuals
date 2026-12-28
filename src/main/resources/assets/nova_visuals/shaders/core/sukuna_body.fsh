#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:sukuna.glsl>
#include <nova_visuals:room.glsl>
uniform sampler2D Skin;
layout(location=0) in vec2 uv;
layout(location=1) in vec3 at;
layout(location=2) in vec3 place;
layout(location=3) in vec3 normal;
layout(location=4) flat in ivec2 part; // the part, the kind: 0 killer, 1 victim, 2 and 3 their armor, 4 the inside of the body
layout(location=0) out vec4 fragColor;

// The marks of the King of Curses. Every row of the face has sixteen places, the left half is the mirrored right one.
const int INK[16]=int[16](0x00,0x80,0xC0,0xA0,0x90,0x80,0x00,0x00,0x00,0x00,0x81,0x02,0x3C,0x01,0x43,0x46);
bool ink(int row,int column) { return (INK[row]>>(column<8?column:15-column)&1)!=0; }

void main() {
    int bone=part.x,kind=part.y;
    bool mirrored=Mode.w>0.5;
    if (mirrored && place.y<Core.w) discard;
    float shown=(kind==0 || kind==2)?Marks.y:Marks.z;
    vec3 n=normalize(normal),to=normalize(Eye.xyz-place);
    if (kind!=0 && dot(n,to)<0.0) n=-n;
    if (shown<0.999) {
        // It comes and goes in pixels, from the ground up.
        float gate=hash(floor(at*2.0+0.01*normal+64.0)+float(bone)*17.0)*0.7+0.3*clamp((place.y-Core.w)*0.5,0.0,1.0);
        if (gate>=shown) discard;
    }
    vec4 color=vec4(1.0);
    vec3 glow=vec3(0.0);
    float wet=0.0;
    if (kind==4) {
        // Cut flesh: a bone in the middle, threads around it, a thin skin.
        float r=max(abs(uv.x),abs(uv.y)),fine=noise(at.xy*3.1+at.z*2.3),rough=noise(at.yz*vec2(0.9,2.6)+at.x*1.7);
        vec3 flesh=mix(vec3(0.38,0.016,0.040),vec3(0.13,0.002,0.030),rough*0.75+0.35*fine);
        float bone1=1.0-smoothstep(0.20,0.27,r+0.10*(fine-0.5));
        flesh=mix(flesh,vec3(0.72,0.58,0.47)*(0.75+0.35*fine),bone1);
        flesh=mix(flesh,vec3(0.52,0.10,0.10),smoothstep(0.86,0.90,r));
        color.rgb=flesh;
        wet=1.0-0.6*bone1;
    } else {
        color=texture(Skin,uv);
        if (color.a<0.1) discard;
    }
    if (kind==0 && Marks.x>0.0) {
        float drawn=Marks.x;
        if (bone==0 && at.z>3.9 && normal.y*normal.y<0.5) {
            // The face, sixteen places wide and high.
            ivec2 f=ivec2(floor(vec2(at.x+4.0,8.0-at.y)*2.0));
            if (f.x>=0 && f.x<16 && f.y>=0 && f.y<16) {
                int half1=f.x<8?f.x:15-f.x;
                float late=hash(vec3(vec2(f),5.0))*0.6;
                float on=smoothstep(late,late+0.3,drawn);
                if (ink(f.y,f.x)) color.rgb=mix(color.rgb,vec3(0.018,0.010,0.014),0.93*on);
                // Two eyes more below the own ones.
                bool own=(f.y==8 || f.y==9) && half1>=2 && half1<=5,more=f.y==11 && half1>=3 && half1<=5;
                if (own && half1>=4 || more && half1==4) {
                    color.rgb=mix(color.rgb,vec3(0.60,0.02,0.02),on);
                    glow+=vec3(1.0,0.085,0.045)*on*(own?0.85:0.65)*(0.88+0.12*sin(Right.w*7.0));
                } else if (more) color.rgb=mix(color.rgb,vec3(0.02,0.0,0.004),on);
            }
        }
        // Two bands around each wrist, one around the upper arm.
        if ((bone==2 || bone==3) && (abs(at.y+9.3)<0.42 || abs(at.y+10.6)<0.42 || abs(at.y+3.0)<0.5)) color.rgb=mix(color.rgb,vec3(0.020,0.010,0.014),0.9*drawn);
    }
    if ((kind==1 || kind==3) && Lines.x>0.0) {
        // The cuts are hair-thin at first. Then they open, dark, with blood on both sides.
        float open=Lines.y,near=1e3,blood=0.0;
        for (int i=0;i<9;i++) {
            float grown=clamp(Lines.x-float(i),0.0,1.0);
            if (grown<=0.0) break;
            vec4 cut=Planes[i];
            float d=dot(cut.xyz,at)-cut.w,along=abs(cut.y)<0.5?1.0-at.y/33.0:0.5+at.x/18.0;
            if (along>grown*1.15) continue;
            d=abs(d)+0.05*(noise(at.xy*2.7+float(i)*7.0)-0.5);
            near=min(near,d);
            // What runs out of it is drawn out downwards.
            blood=max(blood,(0.35+0.75*noise(vec2(at.x*1.9+at.z*2.3,at.y*0.45)+float(i)*3.7))*open-d);
        }
        float edge=fwidth(near)+1e-4;
        color.rgb=mix(color.rgb,mix(vec3(0.42,0.010,0.014),vec3(0.11,0.0,0.010),smoothstep(0.0,0.5,blood)),smoothstep(0.0,0.06,blood)*0.95*Marks.w);
        float line=1.0-smoothstep(0.055+0.07*open,0.055+0.07*open+max(edge,0.05),near);
        color.rgb=mix(color.rgb,vec3(0.012,0.0,0.004),line);
        glow+=vec3(1.0,0.10,0.07)*(Lines.z*(line*0.9+0.55*exp(-near*5.0)));
    }

    // What burns gets black, breaks into flakes from the ground up, and glows where it breaks.
    float burnt=(kind==0 || kind==2 || Fire.x<=0.0)?0.0:smoothstep(0.10,0.42,Fire.x);
    if (burnt>0.0) {
        vec3 flake=floor(at*1.6+0.01*normal+40.0);
        float left=hash(flake+float(bone)*5.0)*0.62+0.30*noise(at.xy*0.7+at.z*0.6+float(bone)*3.0)+0.55*clamp((place.y-Core.w)*1.2,0.0,1.0)-1.25*clamp((Fire.x-0.38)/1.05,0.0,1.0);
        if (left<0.0) discard;
        color.rgb=mix(color.rgb,vec3(0.030,0.004,0.045),burnt*0.94);
        wet*=1.0-burnt;
        // Embers glow in its cracks and in its edges.
        float crack=noise(at.xy*0.9+at.z*0.7+vec2(0.0,-Fire.x*5.0))*0.6+noise(at.yz*1.9+at.x+vec2(-Fire.x*8.0,0.0))*0.4;
        glow=glow*(1.0-burnt)+burnt*(vec3(1.0,0.20,1.05)*smoothstep(0.16,0.0,left)*1.3+vec3(0.55,0.06,0.85)*smoothstep(0.52,0.80,crack));
    }

    // Before the domain opens there is the light of the place, colder and darker while the hands meet.
    float dim=State.x,deep=State.y,edge1=pow(1.0-abs(dot(n,to)),2.0);
    vec3 room=roomLight(n,Light.rgb,Eye.xyz,Place);
    float grey=dot(room,vec3(0.3,0.55,0.15));
    room=mix(room,vec3(0.40,0.37,0.60)*grey*0.62,dim*0.80)+dim*vec3(0.075,0.066,0.115);
    vec3 side=normalize(cross(vec3(0.0,1.0,0.0),to));
    room+=dim*vec3(0.42,0.36,1.05)*(0.95*pow(max(dot(n,normalize(side-0.35*to+vec3(0.0,0.35,0.0))),0.0),1.5)+0.55*pow(max(dot(n,normalize(-side-0.45*to)),0.0),1.5)+0.30*edge1);
    // Inside: the red heart of the sky from behind, its reflection from below, and every cut throws its light.
    vec3 core=normalize(vec3(Core.x,0.22,Core.y));
    vec3 red=vec3(0.185,0.060,0.075)*(0.75+0.25*n.y)+vec3(1.75,0.20,0.13)*pow(max(dot(n,core),0.0),1.2)+vec3(0.62,0.060,0.045)*max(-dot(n,core),0.0)*0.55
        +vec3(0.52,0.36,0.38)*pow(max(dot(n,normalize(to+vec3(0.0,0.55,0.0))),0.0),1.4)+vec3(0.55,0.035,0.030)*max(-n.y,0.0)+vec3(1.0,0.12,0.08)*edge1*0.55;
    red+=vec3(1.0,0.80,0.78)*Core.z*(0.16+0.30*max(dot(n,to),0.0));
    if (Fire.z>0.0) {
        // The fire is brighter than the sky.
        vec3 o=Pyre.xyz+vec3(0.0,0.7,0.0)-place;
        float far=dot(o,o);
        red=red*mix(vec3(1.0),vec3(0.22,0.60,0.95),Fire.z)+vec3(0.95,0.26,1.25)*Fire.z*1.5*max(dot(n,normalize(o))*0.75+0.25,0.0)/(1.0+0.10*far);
    }
    vec3 light=mix(room,red,deep);
    vec3 result=color.rgb*light+glow;
    if (wet>0.0) {
        vec3 r=reflect(-to,n);
        result+=wet*mix(vec3(0.5),vec3(1.0,0.45,0.40),deep)*(0.32*pow(max(dot(r,core),0.0),12.0)+0.16*pow(max(r.y,0.0),6.0));
    }
    // One picture of a heavy cut shows only shapes.
    result=mix(result,vec3(0.010,0.0,0.002)+glow,State.z);
    if (mirrored) {
        float far=place.y-Core.w;
        result=result*mix(vec3(0.42,0.20,0.21),vec3(0.16,0.03,0.035),clamp(far*0.42,0.0,1.0));
        // The water is not quite still.
        fragColor=vec4(result,1.0)*(0.80-0.30*clamp(far*0.4,0.0,1.0))*deep;
        return;
    }
    fragColor=vec4(result,1.0);
}
