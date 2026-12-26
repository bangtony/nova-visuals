// The parts that the cards of Home and of Friends share. Everything repeats after 64 seconds, so each motion has a whole number
// of rounds in that time. The shader before this line has place, ink, hover, light, seconds, pair and extra.
const float TURN=6.28318530718;
float px;


float wave(float rounds,float shift) { return sin(TURN*(seconds*rounds/64.+shift)); }
float hash(float n) { return fract(sin(n*127.1+3.7)*43758.5453); }
float hash(vec2 p) {
    vec3 q=fract(p.xyx*.1031);
    q+=dot(q,q.yzx+33.33);
    return fract((q.x+q.y)*q.z);
}
float cut(float d) { return clamp(.5-d/px,0.,1.); }
float rounded(vec2 p,vec2 size,float r) {
    vec2 q=abs(p-size*.5)-size*.5+r;
    return length(max(q,0.))+min(max(q.x,q.y),0.)-r;
}
float block(vec2 p,vec2 center,vec2 size) {
    vec2 c=clamp((size*.5-abs(p-center))/px+.5,0.,1.);
    return c.x*c.y;
}
float noise(vec2 p) {
    vec2 i=floor(p),f=p-i;
    f=f*f*(3.-2.*f);
    return mix(mix(hash(i),hash(i+vec2(1.,0.)),f.x),mix(hash(i+vec2(0.,1.)),hash(i+1.),f.x),f.y);
}
float hash(vec3 p) {
    p=fract(p*.1031);
    p+=dot(p,p.zyx+31.32);
    return fract((p.x+p.y)*p.z);
}
float noise(vec3 p) {
    vec3 i=floor(p),f=p-i;
    f=f*f*(3.-2.*f);
    vec2 o=vec2(0.,1.);
    return mix(mix(mix(hash(i),hash(i+o.yxx),f.x),mix(hash(i+o.xyx),hash(i+o.yyx),f.x),f.y),
               mix(mix(hash(i+o.xxy),hash(i+o.yxy),f.x),mix(hash(i+o.xyy),hash(i+1.),f.x),f.y),f.z);
}
vec3 bright(vec3 c,float a) { return mix(c,vec3(1.),a); }

// ---- The frame of a card ----
/** The rounded edge with its thin outline. */
vec4 framed(vec3 c,vec2 size,float outline) {
    float d=rounded(place,size,28.);
    c=mix(c,mix(vec3(.135),vec3(.80,.825,.88),light),clamp((d+1.7)/px+.5,0.,1.)*outline);
    return vec4(c,cut(d)*ink.a);
}
/** The outline lights up next to the cursor. */
vec4 card(vec3 c,vec2 size,float outline) {
    float d=rounded(place,size,28.),edge=cut(d);
    float rim=clamp((d+1.7)/px+.5,0.,1.);
    c=mix(c,mix(vec3(.135),vec3(.80,.825,.88),light),rim*outline);
    vec2 r=place-pair;
    float near=exp(-dot(r,r)/26000.)*hover;
    c=mix(c,bright(ink.rgb,mix(.3,0.,light)),rim*near*.95);
    return vec4(c,edge*ink.a);
}
vec3 plain() {
    vec3 c=mix(vec3(.0705),vec3(1.),light);
    vec2 r=place-pair;
    return mix(c,ink.rgb,exp(-dot(r,r)/42000.)*hover*mix(.075,.055,light));
}

vec3 hex(int v) { return vec3(v>>16&255,v>>8&255,v&255)/255.; }

float stars(vec2 p,float cell,float many,float rounds) {
    vec2 i=floor(p/cell);
    float h=hash(i+7.3);
    if (h>many) return 0.;
    vec2 at=(i+.2+.6*vec2(hash(i+21.),hash(i+43.)))*cell,d=p-at;
    float size=mix(.7,1.35,hash(i+61.)*hash(i+61.));
    float shine=.55+.45*wave(rounds+floor(hash(i+88.)*9.),h*31.);
    return shine*exp(-dot(d,d)/(size*size));
}

// ---- What can be pressed ----
/** A tile with the switch of the menu on it. */
vec4 tile(vec2 size) {
    float on=mod(extra,64.)/63.,at=mod(floor(extra/64.),256.)/255.*1.2-.1,pulse=floor(extra/16384.)/63.;
    vec2 p=place;
    float d=rounded(p,size,21.),edge=cut(d);
    vec3 c=mix(mix(vec3(.106),vec3(.145),hover),mix(vec3(.941,.949,.973),vec3(.89,.905,.95),hover),light);
    // The accent spreads from the switch over the whole tile.
    vec2 knob=vec2(size.x-51.,39.);
    float reach=length(p-knob)-on*on*(3.-2.*on)*262.;
    float full=clamp(.5-reach/7.,0.,1.);
    vec3 A=ink.rgb;
    c=mix(c,mix(c,A,mix(.135,.15,light)+.05*hover),full);
    float ring=clamp((d+2.6)/px+.5,0.,1.);
    // A calm light goes round the outline of what is on.
    float angle=atan(p.y-size.y*.5,p.x-size.x*.5)/TURN,run=fract(angle-seconds*6./64.);
    c=mix(c,mix(A,bright(A,mix(.55,.35,light)),pow(run,9.)),ring*full*mix(.80,1.,pow(run,5.)));
    c=mix(c,A,pulse*pulse*.16*(1.-smoothstep(0.,200.,abs(length(p-knob)-(1.-pulse)*260.))));

    // The switch of the menu, a little smaller.
    vec2 q=(p-knob)/.72;
    float old=px;
    px/=.72;
    vec3 back=mix(mix(vec3(.196),vec3(.702,.733,.796),light),A,on);
    if (pulse>.02) {
        float pad=3.+pulse*4.;
        c=mix(c,A,.20*pulse*cut(rounded(q+vec2(37.5,21.)+pad,vec2(75.,42.)+2.*pad,21.+pad)));
    }
    c=mix(c,back,cut(rounded(q+vec2(37.5,21.),vec2(75.,42.),21.)));
    float x=-16.5+at*33.;
    c=mix(c,mix(mix(vec3(.635),vec3(1.),light),vec3(.078),on),cut(length(q-vec2(x,0.))-15.6-.6*hover));
    px=old;
    return vec4(c,edge*ink.a);
}
vec4 disc() {
    float on=mod(extra,64.)/63.,pulse=floor(extra/64.)/63.,far=length(place),d=far-31.;
    vec3 A=ink.rgb,c=mix(mix(vec3(.165),vec3(.235),hover),mix(vec3(1.),vec3(.94,.95,.985),hover),light);
    float full=clamp(.5-(far-on*34.)/3.,0.,1.);
    c=mix(c,mix(c,A,.22+.06*hover),full);
    float ring=clamp((d+2.6)/px+.5,0.,1.);
    c=mix(c,mix(mix(vec3(.25),vec3(.82,.845,.90),light),A,full),ring*mix(.8,1.,full));
    float edge=cut(d);
    // A wave leaves the button when it is switched on.
    float circle_=pulse*pulse*.8*cut(abs(far-31.-(1.-pulse)*15.)-1.4);
    // Only the wave is in the accent. The edge of a resting button must not take anything of it.
    float seen=max(edge,circle_);
    return vec4(mix(A,c,edge/max(seen,1e-4)),seen*ink.a);
}
