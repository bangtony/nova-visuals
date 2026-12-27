#version 330
#extension GL_ARB_separate_shader_objects : require
layout(location=0) in vec3 uv;
layout(location=1) in vec4 tint;
layout(location=2) in vec2 light;
layout(location=3) flat in float kind;
layout(location=0) out vec4 fragColor;

// Fraction of a screen pixel inside a strip, including subpixel strips.
// Keep the transition one pixel wide even when the trail fills the screen.
float coverage(float distanceToAxis,float radius,float pixel) {
    return clamp(.5+(radius-distanceToAxis)/pixel,0.,1.)
         - clamp(.5-(radius+distanceToAxis)/pixel,0.,1.);
}

const float VOLT=4., SAKURA=5., ECHO=6., PRISM=7., LUNA=8., RIFT=14., RIFT_SHARD=15.;
float edge(float sd) {
    return clamp(.5-sd/max(fwidth(sd),.00001),0.,1.);
}

// Linear pieces keep the lightning angular. Animate their endpoints
// continuously, without picking a new set of random points every frame.
float zig(float x,float t) {
    vec2 k=mod(floor(x)+vec2(0.,1.),4096.);
    vec2 n=sin(t+6.283185*fract(k*fract(k*.1031+.371)*17.17));
    return mix(n.x,n.y,fract(x));
}
vec4 bolt() {
    float x=uv.x,t=light.y;
    float axis=.29*zig(x*2.9,t)+.137*zig(x*8.7,-t*1.13)+.061*zig(x*23.,t*2.1);
    float y=uv.y-axis*(.54+.43*uv.z);
    float phase=fract(x*.87);
    float fork=y-.46*sin(phase*3.14159)*zig(5.*x,t*.7);
    float strength=1.-smoothstep(.45,1.,phase);
    float mainLine=coverage(abs(y),.033,max(fwidth(y),.0001));
    float branch=coverage(abs(fork),.018,max(fwidth(fork),.0001))*strength;
    float pulse=.73+.27*cos(9.*x-t*3.);
    float halo=.68*exp2(-abs(y)*9.)+.36*exp2(-abs(fork)*16.)*strength;
    float core=max(mainLine,branch);
    float a=mix(min(.88,halo*light.x)*pulse,1.,core);
    return vec4(mix(tint.rgb,vec3(1.),.89*core),tint.a*a*(1.-smoothstep(.82,1.,abs(uv.y))));
}

vec4 motif() {
    vec2 p=uv.xy;
    float r=length(p),sd,shine;
    vec3 ink=tint.rgb;
    if (kind==SAKURA) {
        // Slightly folded petal with a notched tip and a fine vein.
        float x=p.x+.11*(1.-p.y*p.y)*sin(light.y);
        vec2 q=vec2(x*(1.64-.52*p.y),p.y+.24*exp2(-abs(x)*15.));
        sd=length(q)-.77;
        float vein=exp2(-abs(x)*33.)*(1.-smoothstep(.1,.64,p.y));
        shine=clamp(.24+.45*p.y+.26*x+.38*vein+.24*exp2(-abs(sd)*14.),.0,.94);
        ink*=.79+.21*smoothstep(-.4,.2,x);
    } else if (kind==ECHO) {
        float angle=atan(p.y,p.x+.000001)-light.y;
        float ring=abs(r-.67)-.028;
        float orbit=max(abs(r-.83)-.017,-.25*cos(3.*angle));
        sd=min(ring,orbit);
        shine=.48+.4*cos(angle*2.);
    } else if (kind==PRISM) {
        // Project a six-sided rotating bipyramid into its local diamond.
        float waist=.075+.105*sin(light.y);
        float h=(p.y-waist)/(p.y>waist?.88-waist:.88+waist);
        float x=p.x/(.445*max(.01,1.-abs(h)));
        sd=abs(p.x)+.445*(abs(h)-1.);
        float angle=asin(clamp(x,-1.,1.));
        float cell=(angle-light.y)*.95493;
        float seamIndex=floor(cell+.5);
        float facet=seamIndex*1.047198+light.y+mix(2.5,.8,edge(-h));
        float blend=clamp(.5+(cell-seamIndex)/max(.001,fwidth(cell)),0.,1.);
        float diffuse=.5+.5*mix(cos(facet-.523599),cos(facet+.523599),blend);
        float rim=1.-smoothstep(.0,.042,abs(sd));
        float seam=1.-smoothstep(.0,.05,abs(h));
        ink*=.38+.62*diffuse;
        shine=.66*pow(diffuse,5.)+.30*rim+.24*seam;
    } else {
        // Mirrored upper and lower butterfly wings with scalloped margins,
        // dark veins, luminous spots and a central body.
        p.x=abs(p.x);
        vec2 a=p-vec2(.425,.302), b=p-vec2(.336,-.238);
        float upper=length(vec2(a.x+a.y,a.y-a.x)*vec2(1.32,2.43))-1.;
        float lower=length(vec2(b.x-b.y,b.x+b.y)*vec2(1.91,2.52))-1.;
        float theta=atan(p.y,p.x+.001);
        float wing=.31*min(upper,lower)+.016*sin(21.*theta);
        float trunk=length(vec2(5.7*p.x,p.y))-.32;
        sd=min(wing,trunk);
        // Fade detail below a pixel instead of leaving isolated dark dots
        // as the projected wing narrows during a flap.
        float px=max(length(dFdx(uv.xy)),length(dFdy(uv.xy)));
        float vein=abs(sin(6.*theta+.9*r))*r/6.;
        float lines=coverage(vein,.012,max(.001,px))*smoothstep(.18,.48,r);
        float dotDist=length(vec2(wing+.093,.18*sin(10.*theta)));
        float dots=edge(dotDist-.039)*smoothstep(.32,.57,r);
        float border=smoothstep(-.096,-.03,wing);
        ink*=1.-.45*max(border,lines);
        shine=clamp(.7*dots+.57*exp2(-r*r*5.)+.18*uv.z+.23*max(0.,p.y),0.,1.);
    }
    float mask=edge(sd);
    float halo=.32*light.x*exp2(-max(0.,sd)*13.)*(1.-smoothstep(.87,1.,max(abs(p.x),abs(p.y))));
    vec3 color=mix(ink,vec3(1.),min(.94,shine)*mask);
    return vec4(color,tint.a*mix(halo,1.,mask));
}

vec3 far(vec2 cell) {
    vec3 h=fract(cell.xyx*vec3(.1031,.1030,.0973));
    h+=dot(h,h.yzx+33.33);
    return fract((h.xxy+h.yzz)*h.zyx);
}
/** What is seen through the cut: a dark sky with stars that stay in their places while the player runs on. */
vec3 beyond(float t) {
    vec2 p=gl_FragCoord.xy/17.;
    vec3 h=far(floor(p));
    float d=length(fract(p)-.3-.4*h.xy)*17.;
    float star=step(.62,h.z)*(1.-smoothstep(.5,1.9,d))*(.6+.4*sin(t*1.6+h.x*40.));
    return vec3(.012,.006,.030)+tint.rgb*.10+mix(tint.rgb,vec3(1.),.7)*star;
}
vec4 rift() {
    float x=uv.x*2.1,t=light.y,y=uv.y,open=uv.z;
    // Two calm lips. Each has its own wave, and the cut gets wider and thinner on its way.
    float wide=.30+.085*sin(x*1.35-t*.7)+.05*sin(x*3.1+t*.9);
    wide*=open;
    float sway=.075*sin(x*1.9+t*.6)+.035*sin(x*5.3-t);
    y-=sway;
    float above=y-wide-.030*open*sin(x*6.7+t*1.7),below=-y-wide-.030*open*sin(x*7.9-t*1.4);
    float sd=max(above,below),px=max(1.e-5,1.12*length(vec2(dFdx(uv.y),dFdy(uv.y))));
    float hole=clamp(.5-sd/px,0.,1.);
    float line=coverage(abs(sd),.026,px);
    // A thin thread floats outside of every lip and breaks off now and then.
    float thread=coverage(abs(sd-.115-.045*sin(x*4.3-t*1.2+(y>0.?0.:2.4))),.011,px)*smoothstep(-.25,.35,sin(x*2.7+t*.8+(y>0.?0.:3.)))*open;
    float pulse=pow(.5+.5*sin(x*3.-t*2.8),6.);
    float halo=(.50*exp2(-max(0.,sd)*15.)+.16*exp2(-max(0.,sd)*5.))*light.x*(1.-smoothstep(.72,1.,abs(uv.y)));
    vec3 inside=beyond(t)+tint.rgb*light.x*(.62*exp2(sd*16.)+.22*pulse*exp2(sd*7.));
    vec3 color=mix(tint.rgb,inside,hole);
    color=mix(color,mix(tint.rgb,vec3(1.),.55+.35*pulse),max(line,thread*.75));
    float a=max(max(hole*.93,line),max(thread*.70,halo));
    return vec4(color,tint.a*a);
}
/** A small crystal that came loose: dark inside, with a bright edge and a line down the middle. */
vec4 riftShard() {
    vec2 p=abs(uv.xy);
    float sd=(p.x+p.y-.80)*.7071,px=max(fwidth(sd),.002);
    float body=clamp(.5-sd/px,0.,1.),line=coverage(abs(sd),.050,px),ridge=coverage(p.y,.030,max(fwidth(uv.y),.002))*body;
    float halo=.40*exp2(-max(0.,sd)*11.)*light.x*(1.-smoothstep(.8,1.,max(p.x,p.y)));
    float flash=pow(.5+.5*sin(light.y*2.),4.);
    vec3 color=mix(tint.rgb,vec3(.016,.009,.036)+tint.rgb*(.18+.45*flash),body);
    color=mix(color,mix(tint.rgb,vec3(1.),.6+.3*flash),max(line,ridge*.6));
    return vec4(color,tint.a*max(max(body*.88,line),halo));
}
void main() {
    if (kind==VOLT) { fragColor=bolt(); return; }
    if (kind==RIFT) { fragColor=rift(); return; }
    if (kind==RIFT_SHARD) { fragColor=riftShard(); return; }
    if (kind>=SAKURA) { fragColor=motif(); return; }
    float glow=light.x;
    float core,body,halo,highlight;
    if (kind==2.) {
        vec2 p=abs(uv.xy);
        float d=length(p);
        float pixel=max(1.e-5,1.12*max(length(dFdx(uv.xy)),length(dFdy(uv.xy))));
        float disk=coverage(d,.155,pixel);
        // Four pointed rays. Convert the implicit curve to a local signed
        // distance so even the very fine tips have a clean silhouette.
        float star=(p.x+p.y+13.*p.x*p.y-.58)/length(1.+13.*p);
        float rays=clamp(.5-star/pixel,0.,1.)*min(1.,.36/pixel);
        core=mix(disk,rays,smoothstep(.28,.72,light.y));
        body=0.;
        highlight=.4+.6*exp2(-d*d*48.);
        halo=(.34*exp2(-d*d*9.)+.24*exp2(-d*d*36.))*(1.-smoothstep(.72,1.,d));
    } else {
        float d=abs(uv.y);
        float pixel=max(1.e-5,1.12*length(vec2(dFdx(uv.y),dFdy(uv.y))));
        if (kind<.5) {
            float rail=abs(d-.39);
            float flow=.5+.5*sin(uv.x*8.-light.y+uv.y*3.);
            core=coverage(rail,.026,pixel);
            body=coverage(d,.39,pixel)*(.41+.15*flow);
            highlight=.54+.3*coverage(rail,.008,pixel);
            halo=.28*exp2(-rail*rail*46.)+.12*exp2(-rail*rail*15.);
        } else {
            core=coverage(d,.117,pixel);
            body=.34*exp2(-d*d*16.);
            highlight=.46+.42*coverage(d,.044,pixel);
            halo=.48*exp2(-d*d*6.);
        }
        halo*=1.-smoothstep(.77,1.,abs(uv.z));
    }
    // Composite the core over the glow, keeping its edge distinct at high glow.
    float base=mix(body,1.,min(.8,glow*halo));
    float alpha=mix(base,1.,core);
    float white=min(.92,glow*highlight)*core/max(alpha,1.e-5);
    fragColor=vec4(mix(tint.rgb,vec3(1.),white),tint.a*alpha);
}
