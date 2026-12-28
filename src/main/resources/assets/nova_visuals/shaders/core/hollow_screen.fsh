#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:hollow.glsl>
#include <nova_visuals:hollow_drop.glsl>
uniform sampler2D Picture;
uniform sampler2D WorldDepth;
layout(location=0) out vec4 fragColor;
// Over the finished picture: the space that is bent around the balls, the drop that both of them make when they touch, the white light, and the drawing
// in ink of the shot.
/** Pulls the picture around a ball into a spiral. */
void bend(inout vec2 q,vec4 ball,float twist,float pull,float reach) {
    if (ball.w<=0.0) return;
    float big;
    vec2 mid=on(ball.xyz,big),d=q-mid;
    float r=ball.w*big;
    if (r<=0.0 || r>6.0) return;
    float rho=length(d)/r,x=max(rho-1.0,0.0);
    if (rho>reach) return;
    float k=exp(-x*2.1)*smoothstep(reach,1.0+0.3*(reach-1.0),rho)*smoothstep(0.55,1.0,rho),a=twist*k,co=cos(a),si=sin(a);
    d=vec2(d.x*co-d.y*si,d.x*si+d.y*co)*(1.0-pull*k);
    q=mid+d;
}
/** The own arms, seen by the own eyes: they stay straight, whatever happens to the space behind them. */
bool arm(vec2 q) {
    if (Feet.y<0.5) return false;
    float far1=away(textureLod(WorldDepth,clamp((q/vec2(Up.w,1.0))*0.5+0.5,0.001,0.999),0.0).r);
    return far1>0.0 && far1<1.45;
}
/** Violet smoke in wide waves that go out from the star. In the film there is nothing else behind the one who holds it. */
vec3 smoke(vec2 q) {
    float big,time=Right.w;
    vec2 e=q-on(Core.xyz,big);
    float x=length(e),turn=atan(e.y,e.x),fog=noise(vec3(e*1.7,time*0.35))*0.6+noise(vec3(e*3.9+7.0,time*0.5))*0.4;
    // Wide bands with soft edges, each a little darker behind its front.
    float y=x+(fog-0.5)*0.16-Power.z*0.42,wave=noise(y*3.1,3.0)*0.62+noise(y*7.3,8.0)*0.38;
    vec3 b=mix(vec3(0.055,0.022,0.26),vec3(0.24,0.095,0.60),smoothstep(0.22,0.55,wave));
    b=mix(b,vec3(0.47,0.25,0.86),smoothstep(0.52,0.80,wave)*0.85);
    b*=0.80+0.90*fog;
    // Out there it is torn into short rays, and some of them are red.
    if (x>0.65) {
        float seam=smoothstep(3.1415,3.0,abs(turn)),ray=noise(vec2(turn*26.0,floor(time*12.0)*1.7+x*0.9))*seam;
        if (ray>0.52) b=mix(b,mix(vec3(0.66,0.18,0.56),vec3(0.36,0.30,1.05),noise(turn*7.0,2.0)),smoothstep(0.52,0.85,ray)*smoothstep(0.65,1.5,x)*0.55);
    }
    // Around the star it is thin, and blue.
    b+=vec3(0.10,0.24,0.62)*exp(-x*3.2)*min(star(),1.4);
    return b*(1.0-0.55*smoothstep(1.1,2.2,length(q)));
}
void main() {
    vec2 size=vec2(textureSize(Picture,0)),st=gl_FragCoord.xy/size,q=(st*2.0-1.0)*vec2(Up.w,1.0),p=q;
    float time=Right.w,big;
    bool film=Film.z>0.5;
    bend(p,Blue,0.55,0.42,3.4);
    bend(p,Red,-0.40,-0.30,3.4);
    // The victim should be seen before it is gone.
    float calmer=smoothstep(-0.05,0.02,Shown.y)*(1.0-smoothstep(0.30,0.60,Shown.y));
    if (Light.w>0.0) bend(p,Core,1.15-0.75*calmer,0.34-0.10*calmer,2.6-0.9*calmer);
    bool mine=arm(q);
    if (mine || p!=q && arm(p)) p=q;
    vec2 mid=on(Merge.xyz,big),d=q-mid;
    float r=length(d);
    // A film shows it alone, see hollow_drop.fsh.
    bool wet=!film && Drop.x>=2.0 && big>0.0;
    vec4 thing=vec4(0.0);
    if (wet) {
        // The same drop as in the film, but it hangs in the air of this world, and only its last light is left at the end.
        float scale=big*0.50;
        vec2 push;
        thing=drop(d/scale,2.0/(size.y*scale),push);
        if (r<1.9*scale) p-=push*scale;
        thing*=smoothstep(1.7,1.1,r/scale)*(1.0-smoothstep(6.05,6.30,Drop.x));
    }
    vec2 at=clamp((p/vec2(Up.w,1.0))*0.5+0.5,0.001,0.999);
    vec3 c=texture(Picture,at).rgb;
    float shot=Light.w,reach=Shown.y;
    c=c*(1.0-thing.a)+thing.rgb;
    float hidden=smoked(textureLod(WorldDepth,at,0.0).r);
    if (hidden>0.0) c=mix(c,smoke(q),hidden);
    if (shot>0.0 && film) {
        vec2 m=on(shot<0.45?From.xyz:Core.w>0.0?Core.xyz:Burst.xyz,big);
        vec2 e=q-m;
        float x=length(e),turn1=atan(e.y,e.x),beat=floor(time*24.0);
        if (Film.w>0.5 && shot<0.13) {
            // Drawn in ink, as in the film: first light on black, then black on grey.
            float l=dot(c,vec3(0.36,0.44,0.20));
            float rays=step(0.62,noise(vec2(turn1*13.0,beat*3.0)))*smoothstep(0.45,1.7,x);
            if (shot<0.05) {
                vec3 e1=abs(texture(Picture,at+vec2(2.0,0.0)/size).rgb-texture(Picture,at-vec2(2.0,0.0)/size).rgb)+abs(texture(Picture,at+vec2(0.0,2.0)/size).rgb-texture(Picture,at-vec2(0.0,2.0)/size).rgb);
                c=vec3(0.012,0.010,0.018)+smoothstep(0.05,0.35,dot(e1,vec3(0.5)))*vec3(0.95,0.88,1.05)+rays*0.35;
            } else {
                // The world is a negative, only the ball stays light.
                float wide;
                vec2 mid2=on(Core.xyz,wide);
                float ball=mine?0.0:1.0-smoothstep(0.95,1.05,length(q-mid2)/max(Core.w*wide,0.01)),line=smoothstep(0.13,0.20,l)*(1.0-ball);
                c=mix(vec3(0.80,0.78,0.85),vec3(0.035,0.015,0.070),max(line,rays*0.80*(1.0-ball)));
                c=mix(c,vec3(1.0,0.97,1.0)-vec3(0.06,0.13,0.02)*(1.0-smoothstep(0.35,0.75,l)),ball);
            }
        } else {
            c=mix(c,vec3(1.04,0.90,1.10),clamp(Film.y,0.0,1.0)*mix(0.22+0.78*exp(-x*x*1.1),1.0,pow(clamp(Film.y,0.0,1.0),3.0)));
            // Strokes of speed out of the ball while it goes through the victim.
            float fast=smoothstep(-0.10,0.12,reach)*(1.0-smoothstep(0.45,0.85,reach));
            if (fast>0.0) {
                float a=noise(vec2(turn1*26.0+beat*7.7,beat*1.3)),b=noise(vec2(turn1*61.0-beat*3.1,beat*2.1)),seam=smoothstep(3.1415,3.05,abs(turn1));
                float line=pow(max(a*0.75+b*0.45-0.54,0.0)*2.4,1.5)*smoothstep(0.85+0.5*b,2.0,x)*seam*fast*0.62;
                c+=mix(vec3(0.95,0.30,1.35),vec3(0.55,0.85,1.40),step(0.6,b))*line;
            }
        }
    } else if (Film.y>0.0) c=mix(c,Power.z>=0.0 || Merge.w<0.3 && Drop.x>2.4?vec3(1.10,0.74,1.12):vec3(0.92,1.02,1.10),clamp(Film.y,0.0,1.0)*mix(0.25+0.75*exp(-dot(d,d)*1.4),1.0,pow(clamp(Film.y,0.0,1.0),3.0)));
    fragColor=vec4(c,1.0)*Shown.w;
}
