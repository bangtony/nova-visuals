#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D Sampler0;
// In units of the menu, from the corner of the picture.
layout(location=0) in vec2 place;
layout(location=1) flat in vec4 accent;
layout(location=2) flat in float seconds;
layout(location=3) flat in float light;
// Where the name ends and the version begins.
layout(location=4) flat in float version;
// 0 is the violet of the logo, 1 the accent.
layout(location=5) flat in float dyed;
layout(location=0) out vec4 fragColor;

// See TitleMark: the picture, the middle of the logo and the beginning of the name.
const vec2 SIZE=vec2(512.,106.),LOGO=vec2(66.,50.);
const float NAME=129.;

// Everything repeats after 64 seconds, so each motion has a whole number of rounds in that time.
const float TURN=6.28318530718;
float wave(float rounds,float shift) { return .5+.5*sin(TURN*(seconds*rounds/64.+shift)); }

// The picture under a whole pixel, also where it is much smaller than painted.
vec3 shapes(vec2 at,vec2 extent) {
    vec2 texels=extent*vec2(textureSize(Sampler0,0))/SIZE;
    int n=int(clamp(ceil(max(texels.x,texels.y)*.5-.05),1.,3.));
    vec3 sum=vec3(0.);
    for(int y=0;y<n;y++) for(int x=0;x<n;x++)
        sum+=textureLod(Sampler0,(at+((vec2(x,y)+.5)/float(n)-.5)*extent)/SIZE,0.).rgb;
    return sum/float(n*n);
}
// The violet, or in its place the accent: above 0 mixed with white, below 0 darker.
vec3 dye(vec3 violet,float shade) {
    if(dyed<=0.) return violet;
    // On white everything has to be readable, so a bright accent gets darker there.
    float bright=dot(accent.rgb,vec3(.3,.59,.11));
    vec3 own=mix(accent.rgb,mix(accent.rgb,vec3(.063,.078,.157),clamp((bright-.5)*1.34,0.,.42)),light);
    return mix(violet,shade>0.?mix(own,vec3(1.),shade):own*(1.+shade),dyed);
}
// Turns the hue and keeps the brightness.
vec3 hue(vec3 c,float a) {
    const vec3 k=vec3(.57735);
    return clamp(c*cos(a)+cross(k,c)*sin(a)+k*dot(k,c)*(1.-cos(a)),0.,1.);
}
vec4 over(vec3 color,float shape,vec3 glow,float halo) {
    float cover=shape+halo*(1.-shape);
    return vec4(mix(glow,color,shape/max(cover,1e-4)),min(cover,1.)*accent.a);
}

// The name and the version.
vec4 words(vec2 extent) {
    vec3 tex=shapes(place,extent);
    if(tex.r+tex.g+tex.b<.004) discard;
    // The colors next to the violet flow along the digits. An accent stays the accent and only gets lighter and darker.
    vec3 ink=dye(mix(vec3(.77,.56,1.),vec3(.52,.26,.89),light),mix(.36,0.,light));
    float flow=wave(22.,-place.x*.01);
    vec3 color=hue(ink,mix(-.17,.13,flow)*(1.-dyed))*(1.-.22*dyed*flow);
    color=mix(color,vec3(1.),mix(.26,.0,light)*wave(33.,-place.x*.0155));
    // A glint glides across from time to time.
    float glint=fract(seconds*18./64.)*460.-40.,d=(place.x-318.-.15*(place.y-53.)-glint)/12.8;
    glint=exp(-d*d);
    color=mix(color,vec3(1.),glint*mix(.9,.34,light));
    // The light breathes: the wide one a moment after the close one.
    float breath=wave(24.,0.);
    float near=tex.g*mix(.05,.13,breath)*(1.+.7*glint);
    float wide=tex.b*mix(.05,.11,wave(24.,-.09));
    vec3 glow=mix(hue(ink,mix(-.2,.15,flow)*(1.-dyed)),vec3(1.),.08*(1.-light));
    float shape=tex.r*mix(.88,1.,breath);
    if(place.x<version) {
        // The color and white run through the name, one round in 4 seconds, like in Nova Utilities.
        float at=fract((place.x-NAME)/(2.*(version-NAME))+seconds/4.),run=1.-abs(2.*at-1.);
        color=mix(dye(mix(vec3(.66,.36,.98),vec3(.58,.31,.93),light),0.),dye(mix(vec3(.985,.955,1.),vec3(.22,.05,.50),light),mix(.93,-.62,light)),run);
        shape=tex.r;
    }
    return over(color,shape,glow,(near+wide)*mix(1.,.62,light));
}

// Where a comet is around the logo. Every round has another tilt and width. The way of the second one always stands across
// the way of the first and goes the other way round, so they cross and never fly side by side. The third number is above 0
// in front of the logo and below 0 behind it.
vec3 comet(float s,int which) {
    float t=TURN*s/64.,lean=2.*t+.5*sin(3.*t)-.39,wide=.47+.13*sin(7.*t+1.),a=15.*t;
    if(which==1) {
        lean+=1.571+.3*sin(4.*t+2.);
        wide=.4+.16*sin(5.*t+4.);
        a=2.6-13.*t;
    }
    float c=cos(lean),d=sin(lean);
    vec2 at=mix(45.,35.,d*d)*vec2(cos(a),wide*sin(a));
    return vec3(at.x*c+at.y*d,at.x*d-at.y*c,-sin(a));
}
// The comet gets thinner and fainter towards the end of its tail. Behind the logo it is smaller and hidden by it.
float flight(vec2 p,int which,float size,float least,float shape) {
    float dark=1.;
    for(int i=0;i<18;i++) {
        float k=float(i)/18.;
        vec3 at=comet(seconds-k*.8,which);
        vec2 d=p-at.xy;
        float r=max(size*mix(2.9,.9,k)*(.87+.13*at.z),least),shine=(1.-k)*(1.-k)*(i==0?1.:.55);
        dark*=1.-shine*exp(-dot(d,d)/(r*r))*mix(1.-shape,1.,smoothstep(-.25,.25,at.z));
    }
    return 1.-dark;
}

float dice(vec3 v) { return fract(sin(dot(v,vec3(127.1,311.7,74.7)))*43758.5453); }
// Tiny stars around the logo. Each one lights up softly, goes out, and the next one shows up in another place.
float stars(vec2 p,float least,float many) {
    float sky=1.-smoothstep(.72,1.,length(p/vec2(62.,46.)));
    if(sky<=0.) return 0.;
    vec2 cell=floor(p/11.);
    float rounds=floor(13.+9.*dice(vec3(cell,1.))),time=seconds*rounds/64.+dice(vec3(cell,2.)),life=fract(time);
    float turn=mod(floor(time),rounds);
    if(dice(vec3(cell,turn+3.))>many) return 0.;
    vec2 d=p-(cell+.2+.6*vec2(dice(vec3(cell,turn+50.)),dice(vec3(cell,turn+90.))))*11.;
    float size=max(mix(.62,1.05,dice(vec3(cell,turn+130.))),least),glow=sin(.5*TURN*life);
    return sky*glow*glow*exp(-dot(d,d)/(size*size));
}

vec4 logo(vec2 extent) {
    vec2 q=place-LOGO;
    // The logo floats, leans and breathes a little around its middle, always as one piece.
    vec2 p=q-vec2(0.,2.4*wave(14.,0.)-1.2);
    float a=.065*sin(TURN*seconds*13./64.);
    p=mat2(cos(a),-sin(a),sin(a),cos(a))*p/(1.+.02*sin(TURN*seconds*11./64.));
    vec2 tex=shapes(LOGO+p,extent).rb;
    float shape=tex.x;

    // On a small logo a comet and a star are still about one pixel large. There are fewer stars, and the violet stays
    // lighter, so that the outline of the logo is easy to see.
    float least=.5*extent.x,small=smoothstep(1.3,2.8,extent.x);
    float fire=1.-(1.-flight(p,0,1.,least,shape))*(1.-flight(p,1,.84,least,shape));
    float star=stars(q,least,mix(.26,.09,small))*(1.-shape)*(1.-fire)*mix(1.,.7,small);
    vec3 one=comet(seconds,0),two=comet(seconds,1);
    vec2 away=vec2(dot(p-one.xy,p-one.xy),dot(p-two.xy,p-two.xy)),front=smoothstep(-.25,.25,vec2(one.z,two.z));

    // A small light breathes around the logo and is stronger near the comets.
    vec2 near=exp(-away/260.);
    float halo=tex.y*mix(.13,.26,wave(16.,.1))*mix(1.,.85,light)*(1.+1.2*near.x+.8*near.y);
    halo+=dot(vec2(.13,.09)*exp(-away/70.),mix(vec2(1.-shape),vec2(1.),front));
    if(shape+halo+fire+star<.004) discard;

    // Violet flows through the light one like ink through milk.
    float t=TURN*seconds/64.;
    vec2 m=p/20.6;
    for(int i=0;i<3;i++) m+=.62*sin(vec2(1.75,1.55)*m.yx+vec2(7.,-6.)*t+float(i)*vec2(1.7,2.6));
    float violet=.5+.5*sin(3.1*m.x+2.3*m.y),down=clamp((p.y+25.)/50.,0.,1.);
    vec3 color=mix(dye(mix(vec3(.985,.955,1.),vec3(.60,.33,.93),light),mix(.93,.05,light)),
        dye(mix(vec3(.87,.76,1.),vec3(.47,.22,.84),light),mix(.68,-.18,light)),down);
    color=mix(color,dye(mix(vec3(.74,.52,.99),vec3(.42,.17,.80),light),mix(.3,-.3,light)),mix(.62,.5,small)*smoothstep(.25,1.,violet));
    color=mix(color,dye(mix(vec3(.49,.13,.88),vec3(.24,.06,.55),light),mix(-.24,-.58,light)),mix(.9,.3,small)*smoothstep(.74,.98,violet));
    // The comets light the logo when they pass by.
    vec2 lamp=vec2(.5,.35)*exp(-away/330.)*mix(vec2(.35),vec2(1.),front);
    color=mix(color,mix(vec3(1.),dye(vec3(.80,.55,1.),.35),light),min(1.,lamp.x+lamp.y));

    vec4 all=over(color,shape,dye(mix(vec3(.70,.44,1.),vec3(.58,.32,.96),light),mix(.12,0.,light)),min(halo,1.));
    vec3 flame=mix(mix(dye(vec3(.80,.62,1.),.45),vec3(1.),fire),dye(mix(vec3(.72,.36,1.),vec3(.84,.36,1.),fire),.16),light);
    flame=mix(flame,mix(vec3(1.),dye(vec3(.60,.38,.95),0.),light),star/max(fire+star,1e-4));
    float shine=max(fire,star)*accent.a,cover=shine+all.a*(1.-shine);
    return vec4(mix(all.rgb,flame,shine/max(cover,1e-4)),cover);
}

void main() {
    vec2 extent=fwidth(place);
    fragColor=place.x<NAME?logo(extent):words(extent);
}
