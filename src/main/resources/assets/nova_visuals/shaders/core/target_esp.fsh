#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:target_data.glsl>
uniform sampler2D WorldDepth;
layout(location=0) in vec3 screen;
layout(location=1) in vec4 cloth;
layout(location=2) in vec3 place;
layout(location=3) flat in int kind;
layout(location=0) out vec4 fragColor;

// Every line and every spark is light in the air. For each pixel the shader finds how close the line of sight passes by,
// so nothing has corners, seams or a size in pixels.
vec3 from,way;          // the line of sight, from the feet of the target
float surface;          // how far the next surface is
vec2 grain;             // the size of a pixel: at the beginning of the sight, and what every block adds
vec3 sum=vec3(0.0);
float cover=0.0;
vec4 solid=vec4(0.0);    // a flat color above the light

float pixel(float t) { return grain.x+grain.y*max(t,0.0); }
// Light sinks softly into a surface instead of being cut off by it.
float seen(float t) { return smoothstep(-0.09,0.05,surface-t)*smoothstep(0.10,0.45,t); }
void shine(float core,float halo,vec3 color) {
    sum+=mix(color,vec3(1.0),0.74)*core*1.9+color*halo;
    cover+=core*1.3+halo*0.55;
}
// A thin tube of light: a white middle, a saturated edge and a wide soft glow. The glow of a broken line is not broken.
void neon(float d,float t,float thick,float power,float glow,vec3 color) {
    float reach=0.34+0.30*Params.y,fade=max(1.0-d*d/(reach*reach),0.0);
    float open=seen(t);
    power*=open;
    glow*=open;
    if (fade<=0.0 || max(power,glow)<0.002) return;
    float wide=max(thick,0.80*pixel(t)),q=thick*thick*12.0;
    float core=exp(-d*d/(wide*wide))*min(1.0,0.35+0.65*thick/wide);
    float halo=(q/(q+d*d)*0.95+0.10*fade)*fade*fade*Params.z;
    shine(core*power,halo*glow+exp(-d*d/(wide*wide*4.5))*0.55*power,color);
}
void neon(float d,float t,float thick,float power,vec3 color) { neon(d,t,thick,power,power,color); }
float toPoint(vec3 p,out float t) {
    vec3 w=p-from;
    t=dot(w,way);
    return length(w-way*t);
}
void glint(vec3 p,float power,float hue) {
    float t,d=toPoint(p,t),reach=0.16+0.05*power;
    if (d>reach || power<=0.0) return;
    float px=pixel(t),wide=max(0.011*power,0.8*px),fade=1.0-d/reach;
    // Four thin rays, always upright on the screen.
    vec3 off=from+way*t-p;
    vec2 at_=abs(vec2(dot(off,ViewRight.xyz),dot(off,ViewUp.xyz)));
    float rays=exp(-min(at_.x,at_.y)/max(0.0035,0.6*px)-max(at_.x,at_.y)/(0.030*power+0.004));
    power=min(power,1.0)*seen(t);
    shine((exp(-d*d/(wide*wide))+0.55*rays)*power,(0.0011/(0.0011+d*d))*fade*fade*Params.z*0.9*power,tint(hue));
}

// ---- Circles ----
struct Pass { float t; float d; float a; };
struct Circle { Pass near; Pass rear; float both; float radius; };
vec4 closest(vec3 o,vec3 d,float radius,float t) {
    vec3 on=vec3(0.0),off=vec3(0.0);
    for (int i=0;i<5;i++) {
        vec2 q=o.xz+d.xz*t;
        on.xz=q*radius*inversesqrt(max(dot(q,q),1e-10));
        t=dot(on-o,d);
        off=o+d*t-on;
        // Far from the line a small error does not show.
        if (i==1 && dot(off,off)>0.03) break;
    }
    return vec4(t,dot(off,off),on.xz);
}
/** The line of sight passes a circle in front and behind. False when both are far away. */
bool circle(int i,out Circle c) {
    vec3 middle=Rings[3*i].xyz,x=Rings[3*i+1].xyz,z=Rings[3*i+2].xyz,n=cross(z,x);
    c.radius=Rings[3*i].w;
    vec3 o=vec3(dot(from-middle,x),dot(from-middle,n),dot(from-middle,z)),d=vec3(dot(way,x),dot(way,n),dot(way,z));
    float level=max(dot(d.xz,d.xz),1e-4),mid=-dot(o.xz,d.xz)/level;
    vec2 q=o.xz+d.xz*mid;
    float past=length(q);
    if (past>c.radius+0.75*Params.y+0.35) return false;
    float half_=sqrt(max(c.radius*c.radius-past*past,0.0)/level);
    vec4 near=closest(o,d,c.radius,mid-half_),rear=closest(o,d,c.radius,mid+half_);
    float reach=0.34+0.30*Params.y;
    if (min(near.y,rear.y)>reach*reach) return false;
    c.near=Pass(near.x,sqrt(near.y),atan(near.w,near.z));
    c.rear=Pass(rear.x,sqrt(rear.y),atan(rear.w,rear.z));
    // At both ends of the circle these are the same place, and its light counts once.
    c.both=smoothstep(0.0,0.55,abs(c.rear.t-c.near.t)/c.radius);
    return true;
}
void tube(Circle c,float thick,vec2 power,vec2 glow,vec2 hue) {
    vec2 once=c.near.d<=c.rear.d?vec2(1.0,c.both):vec2(c.both,1.0);
    neon(c.near.d,c.near.t,thick,power.x*once.x,glow.x*once.x,tint(hue.x));
    neon(c.rear.d,c.rear.t,thick,power.y*once.y,glow.y*once.y,tint(hue.y));
}
vec2 turns(Circle c) { return vec2(c.near.a,c.rear.a)/TAU; }
// Dashes with soft ends. The part between them is a share of the way around.
vec2 dashes(Circle c,float count,float turn,float share) {
    vec2 w=max(vec2(pixel(c.near.t),pixel(c.rear.t))*count/c.radius,vec2(0.10));
    vec2 wave=cos(vec2(c.near.a,c.rear.a)*count+turn)+share;
    return smoothstep(-w,w,wave);
}

// ---- The styles ----
void ghosts(float flash) {
    for (int g=0;g<3;g++) {
        vec4 ball=Rings[g];
        vec3 to=ball.xyz-from;
        float ahead=dot(to,way);
        if (dot(to,to)-ahead*ahead>ball.w*ball.w) continue;
        // The brightest place of the tail counts, so its pieces never add up where they meet.
        float best=0.0,near=1.0,wide=1.0,away=0.0,life=0.0;
        vec3 w=from-Points[g*15].xyz;
        for (int i=0;i<14;i++) {
            vec4 a=Points[g*15+i],b=Points[g*15+i+1];
            vec3 u=b.xyz-a.xyz,next=from-b.xyz;
            float along=dot(way,u),dw=dot(way,w);
            float s=clamp((dot(u,w)-along*dw)/max(dot(u,u)-along*along,1e-6),0.0,1.0),t=s*along-dw;
            vec3 off=w+way*t-u*s;
            float left=mix(a.w,b.w,s),q=dot(off,off),size=(0.010+0.062*left*(0.80+0.20*left))*Params.y;
            size*=size*2.4;
            float light=size/(size+q)*left*left;
            if (light>best) { best=light; near=q; wide=size; away=t; life=left; }
            w=next;
        }
        float open=seen(away),dim=life*life*open,core=exp(-near*2.4/wide)*dim;
        vec3 color=tint(float(g)*0.14);
        shine(core*core*0.62,core*0.75+best*open*max(1.0-near/0.22,0.0)*0.62*Params.z,color);
        float t,d=toPoint(Points[g*15].xyz,t);
        neon(d,t,0.040*Params.y*(1.0+0.45*flash),0.95,color);
    }
}
void scanner(float time,float flash) {
    Circle c;
    if (circle(0,c)) {
        vec2 a=vec2(c.near.a,c.rear.a),light=0.50+0.75*pow(0.5+0.5*cos(a-time*2.60),vec2(3.0));
        light+=0.55*flash;
        tube(c,(0.0125+0.007*flash)*Params.y,light,light,turns(c));
    }
    if (circle(1,c)) tube(c,0.0050*Params.y,0.42*dashes(c,36.0,time*7.0,0.15),vec2(0.20),turns(c));
    // The veil behind the ring hangs on a cylinder.
    float r=Rings[0].w,high=Rings[0].y,tail=Rings[1].w,level=max(dot(way.xz,way.xz),1e-4),mid=-dot(from.xz,way.xz)/level;
    vec2 q=from.xz+way.xz*mid;
    float inside=r*r-dot(q,q);
    if (inside<=0.0 || abs(tail)<0.01) return;
    float half_=sqrt(inside/level),facing=smoothstep(0.0,0.80,sqrt(inside)/r);
    for (int i=0;i<2;i++) {
        float t=mid+(i==0?-half_:half_);
        vec3 p=from+way*t;
        float v=(high-p.y)/tail;
        if (v<0.0 || v>1.0) continue;
        float a=atan(p.z,p.x);
        float folds=0.5+0.5*sin(a*9.0+time*1.30+1.6*sin(a*4.0-time*0.90));
        float strand=0.5+0.5*sin(a*31.0-time*2.10+2.0*sin(a*7.0+time*1.10));
        float veil=pow(1.0-v,2.0)*(0.34+0.46*folds+0.26*strand*(1.0-v));
        shine(0.0,veil*(1.0+1.2*flash)*facing*seen(t)*(0.20+0.42*Params.z)*smoothstep(0.0,0.12,abs(tail)),tint(a/TAU));
    }
}
// Soft ambient bloom radiating off the body scanline into the air around the player (no ring around them).
void outline(float flash) {
    float y=Rings[0].y,tail=Rings[1].w,r=ViewRight.w*0.92;
    vec3 mid=vec3(0.0,y,0.0);
    float t,d=toPoint(mid,t);
    float open=seen(t);
    float halo=exp(-d*d/(r*r*0.75))*(0.20+0.30*Params.z);
    float haze=0.0;
    if (abs(tail)>0.01) {
        vec3 a=vec3(0.0,y,0.0),b=vec3(0.0,y-tail,0.0);
        vec3 u=b-a,w=from-a;
        float along=dot(way,u),dw=dot(way,w);
        float s=clamp((dot(u,w)-along*dw)/max(dot(u,u)-along*along,1e-6),0.0,1.0);
        float ts=s*along-dw;
        vec3 off=w+way*ts-u*s;
        float q=dot(off,off);
        haze=pow(1.0-s,1.9)*exp(-q/(r*r*0.85))*smoothstep(0.0,0.12,abs(tail))*seen(ts)*(0.14+0.24*Params.z);
    }
    shine(0.0,(halo*open+haze)*(1.0+0.85*flash),tint(0.0));
}
float roundBox(vec2 p,float half_,float curve) {
    vec2 q=abs(p)-half_+curve;
    return length(max(q,0.0))+min(max(q.x,q.y),0.0)-curve;
}
vec2 turned(vec2 p,float a) { return vec2(p.x*cos(a)+p.y*sin(a),p.y*cos(a)-p.x*sin(a)); }
// The distance to the middle line of four round corners with round ends.
float corners(vec2 p,float half_) {
    return length(vec2(roundBox(p,half_,half_*0.36),max(0.0,half_*0.50-min(abs(p.x),abs(p.y)))));
}
void frame(float time) {
    float r=ViewRight.w,base=r*0.475*Params.y*(1.0+0.035*sin(time*2.40)),half_=base*(1.0+Blow.x),flash=Blow.w;
    float thick=0.034*Params.y*(1.0+0.22*flash);
    vec3 front=normalize(cross(ViewRight.xyz,ViewUp.xyz)),middle=vec3(0.0,Center.w*0.60,0.0)+front*r*0.80;
    float t=dot(middle-from,front)/min(dot(way,front),-1e-3),open=seen(t);
    vec3 off=from+way*t-middle;
    vec2 flat_=vec2(dot(off,ViewRight.xyz),dot(off,ViewUp.xyz));
    float around=atan(flat_.y,flat_.x);
    vec3 color=tint(around/TAU);
    // Four thick strokes: a white middle, a saturated edge and a soft light around them. A brighter place runs over them.
    float line=corners(turned(flat_,Extra.y),half_),d=line-thick,far=max(d,0.0)/Params.y,fade=max(1.0-far/0.42,0.0);
    float bright=0.80+0.20*cos(around-time*2.40)+0.30*flash,core=line/(thick*(0.56+0.12*flash));
    solid=vec4(mix(color,vec3(1.0),min(0.80*exp(-core*core)*bright,1.0)),clamp(0.5-d/pixel(t),0.0,1.0)*0.96*open);
    // A narrow bright rim and a faint wide one, like light on a lens. The color gets deeper on its way.
    float rim=exp(-far/0.020)*0.62,wide=exp(-far/(0.070+0.030*flash))*(0.20+0.22*flash);
    vec3 deep=color*mix(vec3(1.0),color,0.65);
    sum+=(color*rim+deep*wide)*fade*fade*Params.z*1.35*open;
    cover+=(rim+wide)*fade*fade*0.28*open;
    // While it turns it leaves a trail: where the strokes were a moment ago.
    float moves=smoothstep(0.4,3.5,abs(Blow.z));
    if (moves>0.0) {
        float trail=0.0;
        for (int k=1;k<7;k++) {
            float back=float(k)*0.011,old=corners(turned(flat_,Extra.y-Blow.z*back),half_-base*Blow.y*back)/(thick*(1.15-0.09*float(k)));
            trail=max(trail,exp(-old*old*1.4)*(1.0-float(k)/7.5));
        }
        sum+=mix(color,deep,1.0-trail)*trail*moves*0.80*open;
        cover+=trail*moves*0.35*open;
    }
    // A blow sends a thin frame outwards.
    for (int i=0;i<2;i++) {
        float age=Waves[i];
        if (age>=1.0) continue;
        float left=1.0-age,wave=corners(turned(flat_,Extra.y-0.55*age),base*(1.12+1.45*(1.0-left*left*left)));
        neon(wave,t,mix(0.0030,0.0150,left*left)*Params.y,left*left*smoothstep(0.0,0.10,age)*0.95,color);
    }
}
void orbits(float flash) {
    for (int i=0;i<3;i++) {
        Circle c;
        if (!circle(i,c)) continue;
        // How far the comet is ahead of this place on its way.
        vec2 ago=fract((Rings[3*i+1].w-vec2(c.near.a,c.rear.a))/TAU);
        vec2 tail=exp(-ago*(4.6-2.2*flash))*smoothstep(1.0,0.985,ago);
        bool first=c.near.d<=c.rear.d;
        float hue=float(i)*0.30;
        neon(c.near.d,c.near.t,mix(0.0036,0.0135,tail.x)*Params.y,(0.17+0.95*tail.x)*(first?1.0:c.both),tint(hue-ago.x*0.25));
        neon(c.rear.d,c.rear.t,mix(0.0036,0.0135,tail.y)*Params.y,(0.17+0.95*tail.y)*(first?c.both:1.0),tint(hue-ago.y*0.25));
        float t,d=toPoint(Points[i].xyz,t);
        neon(d,t,0.026*Params.y*(1.0+0.5*flash),1.0,tint(hue));
        glint(Points[i].xyz,(1.9+0.8*flash)*Params.y,hue);
    }
}
void rings(float time,float flash) {
    Circle c;
    // One whole ring, one of dashes and one of three arcs.
    if (circle(0,c)) {
        vec2 light=0.45+0.65*pow(0.5+0.5*cos(2.0*vec2(c.near.a,c.rear.a)-time*3.40),vec2(3.0))+0.45*flash;
        tube(c,(0.0110+0.005*flash)*Params.y,light,light,turns(c));
    }
    if (circle(1,c)) tube(c,0.0085*Params.y,0.85*dashes(c,20.0,time*5.0,0.25),vec2(0.48),turns(c)+0.2);
    if (circle(2,c)) {
        vec2 arc=dashes(c,3.0,-time*2.70,0.05);
        vec2 wave=0.5+0.5*cos(vec2(c.near.a,c.rear.a)*3.0-time*2.70);
        tube(c,mix(0.0036,0.0125,max(arc.x,arc.y))*Params.y,mix(vec2(0.22),vec2(0.95),arc),0.12+0.75*wave,turns(c)+0.4);
    }
}
// The wave of a blow: a ring that runs away and gets thin.
void waves() {
    for (int i=0;i<2;i++) {
        float age=Waves[i],left=1.0-age;
        Circle c;
        if (left<=0.0 || !circle(3+i,c)) continue;
        vec2 power=vec2(left*left*smoothstep(0.0,0.12,age));
        tube(c,mix(0.0028,0.0150,left*left)*Params.y,power,power*0.9,turns(c));
    }
}
void ribbon() {
    float f=fract(cloth.x),side=cloth.x>1.5?0.30:0.0,t=dot(place-Center.xyz-from,way),time=ViewUp.w;
    float px=max(fwidth(cloth.y),1e-4),up=cloth.y*0.5+0.5;
    float power=smoothstep(0.0,0.14,f)*smoothstep(1.0,0.86,f)*seen(t);
    vec3 color=tint(f*0.45+side);
    // Silk made of light: it hangs on a bright hem and fades out on the other side. A shine runs along it.
    float inside=clamp((1.0-abs(cloth.y))/px+0.5,0.0,1.0),turn=smoothstep(0.02,0.36,abs(cloth.w));
    // Where the ribbon turns back it is soft, not cut off.
    power*=0.12+0.88*turn;
    float wave=sin(f*21.0-time*2.30+side*9.0);
    float threads=pow(0.5+0.5*sin(cloth.y*17.0+1.4*wave),2.0)*smoothstep(0.9,0.3,px*17.0/3.0);
    float body=pow(clamp(1.0-up,0.0,1.0),1.35)*(0.30+0.24*threads+0.55*cloth.z+0.35*Blow.w);
    body*=inside*power;
    sum+=mix(color,vec3(1.0),0.30*cloth.z)*body;
    cover+=body*0.80;
    float hem=abs(cloth.y+0.90),wide=max(0.075,0.8*px),reach=0.80;
    float far=max(1.0-hem/reach,0.0);
    shine(exp(-hem*hem/(wide*wide))*(0.70+0.50*cloth.z+0.45*Blow.w)*power,(0.022/(0.022+hem*hem)*0.85+0.18*far)*far*far*(0.25+Params.z)*power,color);
    float other=(cloth.y-0.93)/max(0.030,0.8*px);
    shine(exp(-other*other)*0.13*power,0.0,color);
}

void main() {
    ivec2 px=ivec2(gl_FragCoord.xy);
    vec4 ray=sight(screen.xy/screen.z);
    vec3 eye=at(ray,1.0),next=at(ray,0.5);
    way=normalize(next-eye);
    from=eye-Center.xyz;
    surface=dot(at(ray,texelFetch(WorldDepth,px,0).r)-eye,way);
    grain=vec2(length(dFdx(eye)),length(dFdx(way)));
    float time=ViewUp.w,flash=Blow.w;
    int mode=int(Params.x+0.5);
    if (kind==1) ribbon();
    else if (kind>1) glint(Points[kind-2].xyz,Points[kind-2].w*Params.y,float(kind)*0.07);
    else {
        if (mode==0) ghosts(flash);
        else if (mode==1) scanner(time,flash);
        else if (mode==2) frame(time);
        else if (mode==3) orbits(flash);
        else if (mode==4) rings(time,flash);
        else if (mode==6) outline(flash);
        if (mode!=2 && mode!=6) waves();
    }
    if (mode!=2) sum*=1.0+0.40*flash;
    float power=Color.a*Extra.x;
    vec3 glow=1.0-exp(-sum*1.25);
    // The strokes shine themselves, so they are never darker than the light around them.
    vec3 light=(glow+solid.rgb*solid.a*(1.0-glow))*power;
    if (max(light.r,max(light.g,light.b))<0.003) discard;
    fragColor=vec4(light,mix((1.0-exp(-cover*1.15))*0.80,1.0,solid.a)*power);
}
