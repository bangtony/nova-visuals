#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:hollow.glsl>
#include <nova_visuals:room.glsl>
uniform sampler2D Skin;
layout(location=0) in vec2 uv;
layout(location=1) in vec3 at;
layout(location=2) in vec3 place;
layout(location=3) in vec3 normal;
layout(location=4) flat in int part; // twelve parts of each: the one who does it, the victim
layout(location=0) out vec4 fragColor;

/** One burning eye in pixels, seven of them to a pixel of the skin: ice blue with a pale rim and a white heart. In sixteenths from its middle. */
vec4 pixelEye(vec2 e) {
    ivec2 p=ivec2(floor(e*7.0+0.5));
    if (abs(p.x)>7 || abs(p.y)>4) return vec4(0.0);
    float r=length(vec2(p));
    vec3 c=r>5.3?vec3(0.80,0.93,1.05):r>4.4?vec3(0.05,0.30,0.85):r>3.1?vec3(0.14,0.60,1.30):r>1.5?vec3(0.50,1.05,1.50):vec3(1.5,1.6,1.7);
    return vec4(c*(p.y==4?0.80:1.0),1.0);
}
vec4 eye(vec2 e) {
    vec2 x=dFdx(e)*0.25,y=dFdy(e)*0.25;
    vec4 all=vec4(0.0);
    for (int i=0;i<4;i++) {
        vec4 c=pixelEye(e+x*((i&1)==0?-1.0:1.0)+y*(i<2?-1.0:1.0));
        all+=vec4(c.rgb*c.a,c.a)*0.25;
    }
    return vec4(all.rgb/max(all.a,1e-4),all.a);
}
/** What is gone: a round bite out of the side of the victim with the whole arm, in sixteenths of a body that stands upright. */
const vec2 BITTEN=vec2(7.0,18.0);
const float ROUND=7.4;
vec3 axis(int i) { return vec3(Rows[3*part][i],Rows[3*part+1][i],Rows[3*part+2][i]); }
void main() {
    int who=part/12,bone=part%12;
    float shown=who==0?Shown.x:Shown.z;
    vec3 n=normalize(normal),to=normalize(Eye.xyz-place);
    if (dot(n,to)<0.0) n=-n;
    if (shown<0.999) {
        float gate=hash(floor(at*2.0+0.01*normal+64.0)+float(part)*17.0);
        if (gate>=shown) discard;
    }
    vec4 color=texture(Skin,uv);
    vec3 glow=vec3(0.0);
    if (who==0 && part==0 && at.z>3.97 && Feet.w>0.0) {
        // What lies over the eyes, hair or a helmet, leaves them free.
        float s=at.x<0.0?-1.0:1.0;
        vec2 e=vec2(at.x-2.0*s,at.y-3.5);
        if (at.z>4.2) {
            if (abs(e.x)<1.08 && abs(e.y)<0.65 && Feet.w>0.25) discard;
        } else {
            vec4 c=eye(e);
            color.rgb=mix(color.rgb,c.rgb,c.a*min(Feet.w,1.0));
            glow+=c.rgb*c.a*Feet.w*0.62;
        }
        vec2 step1=floor(e*2.0+0.5)*0.5;
        glow+=vec3(0.10,0.42,1.00)*Feet.w*(0.16*exp(-dot(step1,step1)*0.55)+0.03*exp(-dot(step1,step1)*0.10));
    }
    if (color.a<0.1) discard;
    if (who==1 && Shown.y>0.0) {
        float age=Shown.y;
        if (Ground.w>0.0) {
            // At the end the rest of it goes, pixel by pixel.
            float rest=hash(floor(at*2.0+0.01*normal+40.0)+float(part)*5.0)*0.8+0.2*noise(at.xy*0.6+at.z*0.5+float(part)*3.0)-Ground.w*1.12+0.001;
            if (rest<0.0) discard;
            glow+=vec3(0.70,0.12,1.10)*smoothstep(0.10,0.0,rest);
        }
        if (bone>0 && bone<8) {
            float s=(bone&1)==0?-1.0:1.0;
            vec3 joint=bone==1?vec3(0.0,24.0,0.0):bone<4?vec3(6.0*s,22.0,0.0):vec3(1.9*s,12.0,0.0),rest=at+joint;
            vec3 cell=floor(rest*2.0-0.02*normal*0.0+80.0);
            float h1=hash(cell+3.0),R=ROUND*smoothstep(0.0,0.30,age),d=length((cell.xy-80.0+0.5)*0.5-BITTEN)-R+(h1-0.5)*0.9;
            bool arm=bone==3;
            if (arm && age>0.30) discard;
            vec3 half1=vec3(bone==1?4.0:2.0,6.0,2.0),mid=vec3(0.0,-6.0,0.0);
            if (d<0.0) {
                if (arm || any(greaterThan(abs(at-mid),half1+0.12))) discard;
                // Through the open skin one sees what is inside: the wall of the bite, as far as it is in the body.
                vec3 x=axis(0),y=axis(1),z=axis(2),look=place-Eye.xyz,way=vec3(dot(x,look),dot(y,look),dot(z,look))/max(dot(x,x),1e-9);
                vec2 e=at.xy+joint.xy-BITTEN;
                float a=max(dot(way.xy,way.xy),1e-9),b=dot(e,way.xy),k=dot(e,e)-R*R,far=k<0.0?(sqrt(b*b-a*k)-b)/a:0.0;
                vec3 hit=at+way*far;
                if (any(greaterThan(abs(hit-mid),half1+0.03))) discard;
                vec3 bit=floor(hit*2.0+90.0);
                float h2=hash(bit),h3=hash(floor(bit*0.5)+7.0),skin=min(half1.z-abs(hit.z),half1.x-abs(hit.x));
                if (Bite.z>0.5) {
                    color.rgb=mix(vec3(0.17,0.005,0.012),vec3(0.42,0.022,0.028),h2*0.6+h3*0.4);
                    // The cut ends of the ribs, and the pale line below the skin.
                    if (bone==1 && mod(bit.y,5.0)<1.0 && abs(hit.z)>0.7 && abs(hit.z)<1.6) color.rgb=mix(vec3(0.62,0.42,0.34),vec3(0.80,0.66,0.55),h2);
                    color.rgb=mix(color.rgb,vec3(0.60,0.10,0.09),smoothstep(0.45,0.25,skin)*0.8);
                    glow+=vec3(0.30,0.02,0.03)*step(0.90,h2);
                } else color.rgb=mix(vec3(0.05,0.015,0.10),vec3(0.13,0.04,0.22),h2);
                n=normalize(x*(BITTEN.x-joint.x-hit.x)+y*(BITTEN.y-joint.y-hit.y)+z*0.001);
                glow+=vec3(0.85,0.22,1.45)*(0.35+0.9*h2)*exp(-age*2.4);
            } else {
                glow+=mix(vec3(0.70,0.10,1.30),vec3(1.60,1.25,1.70),smoothstep(0.7,0.0,d))*smoothstep(1.6,0.0,d)*1.7*exp(-max(age-0.25,0.0)*2.6);
                if (Bite.z>0.5 && !arm) {
                    // Soaked around the bite, then it runs down in columns of pixels.
                    float column=cell.x+(rest.z>0.0?0.0:300.0)+(abs(normal.x)>0.5?17.0*cell.z:0.0),run=hash(column*1.37+5.0),wet=step(d,0.35+1.9*noise(cell.xy*0.45+rest.z)*smoothstep(0.2,0.9,age));
                    float side=rest.x-BITTEN.x,low=BITTEN.y-sqrt(max(ROUND*ROUND-side*side,0.0)),len=(1.6+11.0*run*run)*smoothstep(0.35,2.7,age);
                    if (abs(side)<ROUND+0.2 && rest.y<low+0.5 && rest.y>low-len) wet=1.0;
                    if (d<4.5 && hash(cell+11.0)>0.93+0.012*d) wet=1.0;
                    vec3 blood=mix(vec3(0.27,0.004,0.012),vec3(0.46,0.012,0.022),hash(vec3(column,floor(rest.y*0.6),4.0)));
                    if (run>0.45 && fract(column*0.5)<0.25) blood=mix(blood,vec3(0.78,0.10,0.12),0.35);
                    color.rgb=mix(color.rgb,blood,wet*0.95*smoothstep(0.12,0.40,age));
                }
            }
        }
    }
    vec4 where1=Place;
    float dim=1.0;
    // The light of a place of the Studio is as dark as the night around it.
    if (Place.x>0.5) {
        dim=length(Place.yzw);
        where1.yzw/=max(dim,1e-3);
    }
    vec3 light=roomLight(n,Light.rgb,Eye.xyz,where1)*dim;
    // The own arm is so near to the eyes that the full light would leave nothing of its colors.
    vec3 ball=ballLight(place,n)*(who==0 && Feet.y>0.5?0.42:1.0);
    // The film has a lamp of its own for the wound.
    if (who==1) light+=vec3(0.50,0.40,0.42)*smoothstep(0.95,1.45,Shown.y)*(0.25+0.75*max(dot(n,to),0.0))*max(1.0-0.8*Light.g,0.0);
    float edge=pow(1.0-abs(dot(n,to)),3.0);
    light+=ball*(0.92+edge*1.1);
    // In the dark everybody keeps a thin violet line around them.
    glow+=vec3(0.16,0.07,0.34)*edge*Film.x*1.4;
    if (who==1 && Shown.y>-0.4) {
        // Right before the end only its shape stands before the light.
        float near=smoothstep(-0.30,0.05,Shown.y)*(1.0-smoothstep(0.75,1.15,Shown.y));
        color.rgb*=1.0-0.45*near;
        glow+=vec3(0.80,0.30,1.40)*edge*near*1.6;
    }
    vec3 result=color.rgb*light+glow;
    fragColor=vec4(result/(1.0+0.20*max(result-0.80,0.0)),1.0);
}
