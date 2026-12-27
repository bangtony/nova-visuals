#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:shatter.glsl>
layout(location=0) in vec2 at;
layout(location=1) flat in int kind;
layout(location=2) flat in vec4 tint;
layout(location=0) out vec4 fragColor;

float pixel;
float stroke(float d,float halfWidth) { return clamp((halfWidth-abs(d))/pixel+.5,0.,1.)*min(1.,2.4*halfWidth/pixel); }
float inside(float d) { return clamp(.5-d/pixel,0.,1.); }
float box(vec2 p,vec2 b) { vec2 q=abs(p)-b; return length(max(q,0.))+min(max(q.x,q.y),0.); }

/** The seal of the Verdict: rings, an eight-pointed star and small signs made of pixels. x: lines, y: glow. */
vec2 seal(vec2 p,float age) {
    float r=length(p),a=atan(p.y,p.x)/TAU+.5;
    if(r>1.72) return vec2(0.);
    pixel=max(length(vec2(dFdx(r),dFdy(r))),.0015);
    float open=smoothstep(.0,.25,age);
    // Every ring is drawn around by a point of light, one of them the other way.
    float first=step(a,open*1.02),second=step(1.-a,open*1.02);
    float line=stroke(r-1.44,.011)*first+stroke(r-1.365,.005)*second+stroke(r-1.075,.006)*first+stroke(r-.46,.007)*second;
    float glow=exp(-abs(r-1.40)*13.)*.55*open+exp(-abs(r-.46)*16.)*.25*open;
    // Short marks on the rim.
    float marks=fract(a*72.+State.w*.25)-.5;
    line+=step(abs(marks),.10)*step(1.385,r)*step(r,1.425)*first*.8;
    // The signs between the rings turn slowly.
    float turn=a*22.-State.w*.35,cell=floor(turn);
    vec2 grid=vec2((fract(turn)-.5)*9.,(r-1.22)*34.+3.5);
    vec2 dot2=floor(grid+vec2(2.5,0.));
    if(dot2.x>=0. && dot2.x<5. && dot2.y>=0. && dot2.y<7.) {
        float half1=min(dot2.x,4.-dot2.x);
        float bit=random3(mod(cell,22.)*7.+half1*3.+dot2.y*11.).x;
        line+=step(.52,bit)*.62*smoothstep(.10,.30,age-a*.10);
    }
    // Eight straight lines make the star.
    float grown=smoothstep(.10,.34,age),spin=State.w*.16+.8*(1.-grown),star=9.;
    for(int i=0;i<8;i++) {
        float b=spin+TAU*float(i)/8.;
        vec2 n=vec2(cos(b),sin(b));
        float along=dot(p,vec2(-n.y,n.x));
        if(abs(along)<.95*grown) star=min(star,abs(dot(p,n)-.393));
    }
    if(r<1.045) {
        line+=stroke(star,.006)*.85;
        glow+=exp(-star*24.)*.30*grown;
    }
    glow+=.10*open*(1.-smoothstep(.0,1.5,r));
    // The blow runs outwards over the seal.
    float hit=(age-.512)*Burst.w;
    if(hit>0.) {
        float wave=exp(-abs(r-2.9*(1.-exp(-hit*3.4)))*11.)*exp(-hit*3.);
        glow+=1.5*wave+.9*exp(-hit*4.)*(1.-smoothstep(0.,1.4,r));
        line*=1.+1.6*exp(-hit*3.);
    }
    return vec2(line,glow)*(1.-smoothstep(.84,.98,age))*(1.-smoothstep(1.50,1.72,r));
}
/** A sword of light, its point at the zero. x: the hot inside, y: glow, z: how solid. */
vec3 sword(vec2 p,float age) {
    pixel=max(fwidth(p.x),.0012);
    const float LONG=1.42;
    float x=abs(p.x);
    float wide=.066*min(1.,p.y/.20)*mix(.86,1.,clamp(p.y/LONG,0.,1.));
    float blade=max(x-wide,max(-p.y,p.y-LONG));
    float guard=box(p-vec2(0.,LONG+.028+.30*x*x),vec2(.235,.026))-.006;
    float grip=box(p-vec2(0.,LONG+.185),vec2(.021,.13));
    float knob=length(p-vec2(0.,LONG+.35))-.044;
    float d=min(min(blade,guard),min(grip,knob));
    // It takes shape from the hilt down to the point.
    float made=smoothstep(.10,.36,age),front=mix(1.97,-.08,made);
    float shown=smoothstep(front-.02,front+.02,p.y);
    float gone=1.-smoothstep(.86,.975,age);
    float body=inside(d)*shown;
    // A dark groove and two bright edges make it steel and not a flat strip.
    float groove=blade<0. && p.y<LONG*.86?1.-.45*(1.-smoothstep(.010,.018,x)):1.;
    float rim=blade<0.?smoothstep(.026,.0,-blade):.35;
    float hot=body*(.52+.48*rim)*groove;
    float glow=(.62*exp(-max(d,0.)*17.)+.20*exp(-max(d,0.)*5.))*shown;
    glow+=exp(-abs(p.y-front)*34.)*exp(-x*9.)*step(.001,made)*(1.-step(.999,made))*1.3;
    // The way it came down stays in the air for a moment, and so does the light from above.
    float fell=(age-.455)*Burst.w;
    if(fell>0.) glow+=exp(-x*13.)*exp(-fell*5.)*step(.3,p.y)*1.1;
    glow+=.13*made*exp(-x*7.)*smoothstep(LONG,2.4,p.y);
    float side=1.-smoothstep(.40,.62,x);
    float ends=smoothstep(-.40,-.10,p.y)*(1.-smoothstep(2.5,3.4,p.y));
    return vec3(hot,glow*side*ends,body)*gone;
}

void main() {
    float age=Offset.w/Burst.w,glow=Edge.w;
    vec3 light=vec3(0.);
    float solid=0.;
    if(kind==0) {
        vec2 s=seal(at,age);
        light=Core.rgb*s.x*(.35+.65*glow)+Edge.rgb*s.y*glow;
        solid=min(.55,s.x*.55);
    } else if(kind==1) {
        vec3 s=sword(at,age);
        light=mix(Edge.rgb,mix(Core.rgb,vec3(1.),.45),clamp(s.x*1.25,0.,1.))*s.x*1.15+Edge.rgb*s.y*glow;
        solid=.86*s.z;
    } else if(kind==2) {
        float r=length(at*vec2(1.4,1.)),edge=smoothstep(1.,.55,length(at));
        float streak=exp(-abs(at.y)*46.)*exp(-abs(at.x)*3.6);
        light=(Core.rgb*(exp(-r*r*60.)+.55*streak)+Edge.rgb*(.55*exp(-r*7.)+.10*exp(-r*2.6)))*tint.a*glow*edge;
    } else if(kind==3) {
        float r=length(at),out1=1.-(1.-tint.a)*(1.-tint.a),d=r-.93*out1;
        float ring=exp(-abs(d)*46.)+.40*exp(-max(-d,0.)*9.)*step(d,0.);
        light=mix(Edge.rgb,Core.rgb,exp(-abs(d)*30.))*ring*(1.-tint.a)*(1.-tint.a)*glow*step(r,1.);
    } else if(kind==4) {
        // Square sparks, like the pixels of the skin they come from.
        float d=max(abs(at.x),abs(at.y));
        light=tint.rgb*tint.a*(d<.62?1.25:.22*(1.-d)/.38)*(.4+.6*glow);
        solid=d<.62?.5*tint.a:0.;
    } else {
        float d=length(vec2(max(0.,abs(at.x)-.2)/.8,at.y));
        light=tint.rgb*tint.a*(1.-smoothstep(.1,1.,d))*(.4+.6*glow)*(.35+.65*(.5+.5*at.x));
    }
    // By day light alone only turns the world white. It takes the place of what is behind it and keeps its color.
    float most=max(light.r,max(light.g,light.b));
    solid=max(solid,min(.90,most*.85));
    if(most<.003) discard;
    fragColor=vec4(light,solid);
}
