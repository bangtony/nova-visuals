#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:chidori.glsl>
#include <nova_visuals:room.glsl>
uniform sampler2D Skin;
layout(location=0) in vec2 uv;
layout(location=1) in vec3 at;
layout(location=2) in vec3 place;
layout(location=3) in vec3 normal;
layout(location=4) flat in int part; // twelve parts of each: the one who does it, the victim
layout(location=0) out vec4 fragColor;

/** One eye drawn in pixels, seven of them to a pixel of the skin: white, a red iris with a dark edge, a black pupil and three commas that race around it.
    In sixteenths from the middle of the eye. The last number is how much of the skin it covers. */
vec4 pixelEye(vec2 e,vec3 lid,out vec3 shine) {
    shine=vec3(0.0);
    ivec2 p=ivec2(floor(e*7.0+0.5));
    if (abs(p.x)>7 || abs(p.y)>4) return vec4(0.0);
    // It opens row by row.
    int rows=int(floor(5.0*clamp(Sight.y,0.0,1.0)+0.01));
    if (rows==0 && p.y==0) return vec4(lid*0.16,1.0);
    if (abs(p.y)>=rows) return vec4(lid,abs(p.y)<4?1.0:0.0);
    float r=length(vec2(p)),light=min(Sight.w,3.2);
    if (r>5.6) {
        shine=vec3(0.55,0.05,0.04)*0.05*light;
        return vec4(vec3(0.88,0.90,0.94)*(p.y==4?0.78:1.0),1.0);
    }
    vec3 red=r>4.55?vec3(0.20,0.004,0.012):r>3.7?vec3(0.70,0.030,0.030):vec3(0.90,0.055,0.045);
    float ink=r<1.3?1.0:0.0;
    if (r<4.55) for (int i=0;i<3;i++) {
        // The commas come one after the other: a round head, and a tail that bends outwards.
        if (Sight.x<0.06+0.10*float(i)) continue;
        float turn=floor(Sight.z*1.9098593+0.5)*0.5235988+float(i)*2.0943951+1.5707963;
        float back=mod(turn-atan(float(p.y),float(p.x))+3.1415927,6.2831853)-3.1415927,k=back;
        if (distance(vec2(p),3.1*vec2(cos(turn),sin(turn)))<1.05 || back>0.0 && back<1.0 && abs(r-3.1-0.9*k)<0.62*(1.0-0.45*k)) ink=1.0;
    }
    shine=vec3(1.00,0.075,0.045)*(r>4.55?0.08:r>3.7?0.7:1.0)*(1.0-ink)*(0.16+0.26*light);
    return vec4(mix(red,vec3(0.030,0.0,0.004),ink),1.0);
}
/** The same for a pixel of the screen: far away, many of the eye lie in one. */
vec4 sharingan(vec2 e,vec3 lid,out vec3 shine) {
    vec2 x=dFdx(e)*0.25,y=dFdy(e)*0.25;
    vec4 all=vec4(0.0);
    shine=vec3(0.0);
    for (int i=0;i<4;i++) {
        vec3 one;
        vec4 c=pixelEye(e+x*((i&1)==0?-1.0:1.0)+y*(i<2?-1.0:1.0),lid,one);
        all+=vec4(c.rgb*c.a,c.a)*0.25;
        shine+=one*0.25;
    }
    all.rgb/=max(all.a,1e-4);
    // At the end the eyes of the skin come back.
    float left=Sight.x>0.0?smoothstep(0.0,0.30,Sight.w):1.0;
    shine*=left;
    return vec4(all.rgb,all.a*left);
}
/** Thin lightning that creeps over a body. */
float creep(vec2 p,float scale,float beat) {
    vec2 q=p*scale+vec2(hash(beat)*40.0,hash(beat+3.0)*40.0);
    float a=abs(noise(q)+0.5*noise(q*2.3+9.0)-0.75),b=abs(noise(q*0.8+31.0)+0.5*noise(q*1.9+17.0)-0.75);
    return max(0.012/(a+0.006)-0.10,0.0)*0.55+max(0.009/(b+0.006)-0.10,0.0)*0.45;
}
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
    if (who==0 && part==0 && at.z>3.97) {
        // The eyes. What lies over them, hair or a helmet, leaves them free.
        float s=at.x<0.0?-1.0:1.0;
        vec2 e=vec2(at.x-2.0*s,at.y-3.5);
        vec3 lid=texelFetch(Skin,ivec2(vec2(12.0+clamp(at.x,-2.9,2.9),13.5)*vec2(textureSize(Skin,0))/64.0),0).rgb,shine;
        vec4 eye=sharingan(e,lid,shine);
        if (at.z>4.2) {
            if (abs(e.x)<1.08 && abs(e.y)<0.65) discard;
        } else if (eye.a>0.0) {
            color.rgb=mix(color.rgb,eye.rgb,eye.a);
            glow+=shine;
        }
        // The red light on the face goes from pixel to pixel of the skin.
        vec2 step1=floor(e*2.0+0.5)*0.5;
        float near=dot(step1,step1);
        glow+=vec3(0.90,0.055,0.035)*Sight.w*(0.10*exp(-near*0.55)+0.022*exp(-near*0.10))*(1.0-0.6*eye.a);
    }
    if (color.a<0.1) discard;
    float gone=who==1?Ground.w:0.0;
    if (gone>0.0) {
        // The current burns it away, bit by bit.
        float left=hash(floor(at*2.0+0.01*normal+40.0)+float(part)*5.0)*0.75+0.25*noise(at.xy*0.6+at.z*0.5+float(part)*3.0)-gone*1.12;
        if (left<0.0) discard;
        color.rgb*=1.0-0.75*smoothstep(0.0,0.35,gone);
        glow+=vec3(0.40,0.82,1.60)*smoothstep(0.10,0.0,left)*1.5;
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
    vec3 bolt=boltLight(place,n)*(who==0 && Feet.y>0.5?0.50:1.0);
    light+=bolt;
    float edge=pow(1.0-abs(dot(n,to)),3.0);
    light+=bolt*edge*1.2;
    // In the dark everybody keeps a thin cold line around them.
    glow+=vec3(0.05,0.10,0.22)*edge*Film.x*1.4;
    vec2 flat1=abs(normal.y)>0.7?at.xz:at.xy+vec2(at.z*0.9,0.0);
    if (who==1 && Power.y>0.0) {
        float beat=floor(Right.w*21.0),charge=Power.y,hit=dot(place-Contact.xyz,place-Contact.xyz);
        float lines=creep(flat1+float(part)*7.0,0.34,beat)+0.7*creep(flat1-float(part)*5.0,0.75,beat+0.5+floor(Right.w*13.0));
        lines*=charge*(0.55+0.45*hash(beat+float(part)*1.7));
        glow+=vec3(0.36,0.74,1.60)*min(lines,2.2)+vec3(0.55,0.62,0.45)*min(max(lines-0.8,0.0),1.2);
        // Again and again the whole body lights up from inside.
        float flare=step(0.66,hash(beat*1.31+2.0))*charge*smoothstep(1.1,0.2,Shown.y+0.4);
        color.rgb*=1.0-0.55*charge*(1.0-flare)*smoothstep(0.6,0.0,Shown.y);
        glow+=(vec3(0.16,0.42,1.00)*0.55+vec3(0.55,0.90,1.40)*edge*1.3)*flare;
        glow+=vec3(0.70,0.95,1.30)*exp(-hit*30.0)*1.6*charge*smoothstep(0.35,0.0,Shown.y);
    }
    if (who==0 && Ball.w>0.0 && (bone==2 || bone==4 || bone==1)) {
        // It creeps up the arm.
        float far=distance(place,Ball.xyz);
        float lines=creep(flat1*1.2+float(part)*3.0,0.50,floor(Right.w*19.0))*exp(-far*3.4);
        glow+=vec3(0.36,0.76,1.60)*min(lines,2.0)*min(Power.x,1.3);
    }
    vec3 result=color.rgb*light+glow;
    fragColor=vec4(result/(1.0+0.20*max(result-0.80,0.0)),1.0);
}
