// The living logo of the title of the menu and of the loading screen. It is 88 wide, and its middle is at 0.
// Who includes this has seconds, accent, light and dyed.

// Everything repeats after 64 seconds, so each motion has a whole number of rounds in that time.
const float TURN=6.28318530718;
float wave(float rounds,float shift) { return .5+.5*sin(TURN*(seconds*rounds/64.+shift)); }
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

vec2 sway(vec2 q) {
    // The logo floats, leans and breathes a little around its middle, always as one piece.
    vec2 p=q-vec2(0.,2.4*wave(14.,0.)-1.2);
    float a=.065*sin(TURN*seconds*13./64.);
    return mat2(cos(a),-sin(a),sin(a),cos(a))*p/(1.+.02*sin(TURN*seconds*11./64.));
}
// The logo at p. In tex are its shape and the light around it. Without life there are no comets and no stars.
vec4 living(vec2 q,vec2 p,vec2 tex,vec2 extent,float alive) {
    float shape=tex.x;

    // On a small logo a comet and a star are still about one pixel large. There are fewer stars, and the violet stays
    // lighter, so that the outline of the logo is easy to see.
    float least=.5*extent.x,small=smoothstep(1.3,2.8,extent.x);
    float fire=alive<=0.?0.:alive*(1.-(1.-flight(p,0,1.,least,shape))*(1.-flight(p,1,.84,least,shape)));
    float star=alive*stars(q,least,mix(.26,.09,small))*(1.-shape)*(1.-fire)*mix(1.,.7,small);
    vec3 one=comet(seconds,0),two=comet(seconds,1);
    vec2 away=vec2(dot(p-one.xy,p-one.xy),dot(p-two.xy,p-two.xy)),front=smoothstep(-.25,.25,vec2(one.z,two.z));

    // A small light breathes around the logo and is stronger near the comets.
    vec2 near=alive*exp(-away/260.);
    float halo=tex.y*mix(.13,.26,wave(16.,.1))*mix(1.,.85,light)*(1.+1.2*near.x+.8*near.y);
    halo+=alive*dot(vec2(.13,.09)*exp(-away/70.),mix(vec2(1.-shape),vec2(1.),front));
    if(shape+halo+fire+star<.004) return vec4(0.);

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
    vec2 lamp=alive*vec2(.5,.35)*exp(-away/330.)*mix(vec2(.35),vec2(1.),front);
    color=mix(color,mix(vec3(1.),dye(vec3(.80,.55,1.),.35),light),min(1.,lamp.x+lamp.y));

    vec4 all=over(color,shape,dye(mix(vec3(.70,.44,1.),vec3(.58,.32,.96),light),mix(.12,0.,light)),min(halo,1.));
    vec3 flame=mix(mix(dye(vec3(.80,.62,1.),.45),vec3(1.),fire),dye(mix(vec3(.72,.36,1.),vec3(.84,.36,1.),fire),.16),light);
    flame=mix(flame,mix(vec3(1.),dye(vec3(.60,.38,.95),0.),light),star/max(fire+star,1e-4));
    float shine=max(fire,star)*accent.a,cover=shine+all.a*(1.-shine);
    return vec4(mix(all.rgb,flame,shine/max(cover,1e-4)),cover);
}
