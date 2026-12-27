#version 330
#extension GL_ARB_separate_shader_objects : require
// The words of the page, and the pictures of ShaderLab: the game before and after the shader, and the library.
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
layout(location=0) in vec2 place;
layout(location=1) flat in vec4 ink;
layout(location=2) flat in int kind;
layout(location=3) flat in float hover;
layout(location=4) flat in float light;
layout(location=5) flat in float seconds;
layout(location=6) flat in vec2 pair;
layout(location=7) in vec2 circle;
layout(location=8) flat in float extra;
layout(location=9) in vec2 inside;
layout(location=0) out vec4 fragColor;

// The Shader Editor. The kinds, the places and the sizes are the ones of ShaderPage and ShaderLab.
const int WORDS=0,BOX=1,FRAME=2,DOT=3,SPINNER=4,ROOM=5,BLOCK=6,PROGRESS=7,TILE=8,MONITOR=9,AMBIENT=10,GLASS=13,SWITCH=14,PRISM=17;
#include <nova_visuals:cards.glsl>

vec2 size() { return vec2(floor(extra/2048.),mod(extra,2048.)); }
/** The accent with another hue, as far away as a part of a rainbow around it. */
vec3 turned(vec3 c,float by) {
    float a=by*TURN,k=.57735;
    vec3 v=vec3(k);
    return clamp(c*cos(a)+cross(v,c)*sin(a)+v*dot(v,c)*(1.-cos(a)),0.,1.);
}

// ---- The pictures ----
const vec2 STAGE=vec2(1637.,720.),CARD=vec2(386.,217.);
/** Units of the board, and how high its wide pictures are. */
vec3 board() {
    vec2 b=vec2(textureSize(Sampler1,0));
    float unit=b.x/(2.*STAGE.x);
    return vec3(b/unit,(b.y/unit-2.*CARD.y)*.5);
}
vec3 piece(vec2 from,vec2 s,vec2 at) {
    vec3 b=board();
    vec2 one=b.xy/vec2(textureSize(Sampler1,0));
    at=(from+clamp(at*s,1.1*one,s-1.1*one))/b.xy;
    return textureLod(Sampler1,vec2(at.x,1.-at.y),0.).rgb;
}
/** One of the small pictures. The place in it goes from 0 to 1, from the upper left corner. */
vec3 shot(int i,vec2 at) {
    return piece(vec2(CARD.x*float(i%7),2.*board().z+CARD.y*float(i/7)),CARD,at);
}
/** The wide picture in one of its two places, before or after the shader. It fills the stage and keeps its shape. */
vec3 wide(int slot,int side,vec2 at,float zoom) {
    float high=board().z;
    at=(at-.5)/(zoom*max(1.,STAGE.y/high));
    return piece(vec2(STAGE.x*float(side),high*float(slot)),vec2(STAGE.x,high),vec2(at.x,at.y*STAGE.y/high)+.5);
}
/** The way through the outline of a rounded piece, from the upper left corner to the right, in units. The second one is its length. */
vec2 along(vec2 p,vec2 s,float r) {
    vec2 q=p-s*.5,h=s*.5-r;
    float arc=TURN*.25*r,wide=2.*h.x,high=2.*h.y,whole=2.*(wide+high)+4.*arc;
    vec2 c=clamp(q,-h,h),d=q-c;
    float a;
    if (abs(d.x)<1e-4 && q.y<0. || (abs(d.x)<1e-4 && abs(d.y)<1e-4 && h.y+q.y<min(h.y-q.y,min(h.x+q.x,h.x-q.x)))) a=q.x+h.x;
    else if (abs(d.x)<1e-4 && q.y>=0.) a=wide+2.*arc+high+h.x-q.x;
    else if (abs(d.y)<1e-4 && q.x>0.) a=wide+arc+q.y+h.y;
    else if (abs(d.y)<1e-4) a=2.*wide+3.*arc+high+h.y-q.y;
    else {
        float turn=atan(abs(d.y),abs(d.x))/(TURN*.25);
        if (d.x>0. && d.y<0.) a=wide+arc*(1.-turn);
        else if (d.x>0.) a=wide+arc+high+arc*turn;
        else if (d.y>0.) a=2.*wide+2.*arc+high+arc*(1.-turn);
        else a=2.*wide+3.*arc+2.*high+arc*turn;
    }
    return vec2(a,whole);
}

// ---- The room ----
/** A field of points. Waves run over it, it opens around the cursor, and the closer the studio is the calmer it gets. */
vec4 room() {
    const vec2 PAGE=vec2(1701.,1269.);
    vec2 p=place,mouse=pair;
    // The stage covers it.
    if (p.x>72. && p.x<1533. && p.y>64. && p.y<704.) discard;
    float heat=mod(extra,64.)/63.,flash=floor(extra/64.)/63.;
    vec3 A=ink.rgb,ground=mix(vec3(.0275,.0275,.031),vec3(.965,.970,.985),light);
    float t=TURN*seconds/64.;
    // Two slow lights of the accent and its neighbours.
    vec2 a=(p-vec2(300.+140.*sin(t*2.),1130.+60.*cos(t*3.)))/vec2(760.,470.),b=(p-vec2(1330.+120.*cos(t*2.+1.),980.+90.*sin(t*2.)))/vec2(700.,560.);
    vec3 c=ground;
    float calm=1.-.55*hover;
    c=mix(c,turned(A,-.05),exp(-dot(a,a)*1.6)*mix(.13,.12,light)*calm*(1.+.5*heat));
    c=mix(c,turned(A,-.17),exp(-dot(b,b)*1.6)*mix(.12,.11,light)*calm*(1.+.5*heat));
    const float CELL=33.;
    vec2 cell=floor(p/CELL),mid=(cell+.5)*CELL,away=mid-mouse;
    float far=length(away),push=exp(-far*far/22000.);
    vec2 at=mid+(far>1.?away/far:vec2(0.))*push*9.;
    float wave_=sin(cell.x*.33+cell.y*.21-t*14.)*.5+.5,swell=sin(cell.x*.11-cell.y*.27+t*9.)*.5+.5;
    float grow=wave_*wave_*swell;
    float ring=flash>0.?exp(-pow((length(mid-vec2(145.,1140.))-(1.-flash)*1700.)/90.,2.))*flash:0.;
    float r=1.05+1.25*grow*(1.+.8*heat)*calm+1.7*push+2.*ring;
    vec3 tone=mix(mix(vec3(.20,.20,.215),vec3(.79,.81,.86),light),mix(A,bright(A,.25),1.-light),clamp(push*1.1+grow*.36*(1.+heat)*calm+ring,0.,1.));
    c=mix(c,tone,cut(length(p-at)-r)*(.75+.25*push));
    c+=(hash(gl_FragCoord.xy)-.5)/255.;
    // Only the lower corners of the page are round.
    return vec4(c,cut(rounded(p+vec2(0.,60.),PAGE+vec2(0.,60.),26.))*ink.a);
}

// ---- The block that takes a file ----
float side(vec2 p,vec2 a,vec2 b) {
    vec2 q=p-a,d=b-a;
    return length(q-d*clamp(dot(q,d)/dot(d,d),0.,1.));
}
vec4 blocks() {
    vec2 s=size(),p=place;
    float d=rounded(p,s,34.);
    vec3 A=ink.rgb,c=mix(vec3(.052,.052,.058),vec3(1.),light);
    float inner=cut(d),h=hover;
    vec2 q=p-pair;
    // A white ray comes from the left, and the colors leave the glass on the right.
    float flow=noise(vec2(q.x*.012-seconds*1.5,q.y*.05)),ray=abs(q.y-.10*min(q.x+20.,0.));
    float in_=(1.-smoothstep(-34.,-8.,q.x))*smoothstep(-pair.x-10.,-pair.x+190.,q.x)*(exp(-ray*ray/3.)+.30*exp(-ray*ray/90.)*(.6+.8*flow));
    vec3 white=mix(vec3(1.),A*.75,light);
    c=mix(c,white,in_*mix(.34,.95,h));
    if (q.x>8.) {
        float angle=atan(q.y-2.,q.x)/.30,off=1.-smoothstep(.72,1.,abs(angle)),far=q.x/max(s.x-pair.x,1.);
        vec3 fan=turned(A,angle*.13-.09);
        fan=mix(fan,bright(fan,.25),.5-.5*light);
        float stripes=.55+.45*noise(vec2(angle*9.,q.x*.006-seconds*1.25))+.35*noise(vec2(angle*26.+5.,q.x*.012-seconds*2.2));
        c=mix(c,fan,off*stripes*mix(1.,.0,smoothstep(.35,1.05,far))*smoothstep(8.,44.,q.x)*mix(.17,.58,h));
    }
    // Everything glows a little when a file is over it.
    c=mix(c,A,h*h*.07*(1.-smoothstep(0.,150.,-d)));
    // The dashes walk around.
    vec2 a=along(p,s,34.);
    float n=floor(a.y/30.),dash=fract((a.x/a.y)*n-seconds*mix(.6,2.2,step(.7,h)));
    float body=cut(abs(d+3.)-mix(1.15,1.7,h))*smoothstep(0.,2.5*px/30.,dash)*(1.-smoothstep(.56-2.5*px/30.,.56,dash));
    vec3 line=mix(mix(vec3(.36,.36,.39),vec3(.60,.63,.71),light),A,.25+.75*h);
    float run=pow(fract(a.x/a.y-seconds*8./64.),12.);
    c=mix(c,mix(line,bright(A,mix(.45,.0,light)),run),body);
    float glow=exp(-abs(d+3.)/mix(7.,15.,h))*(.10+.30*h+.55*run);
    c=mix(c,A,glow*mix(.65,.35,light)*inner);
    return vec4(c,inner*ink.a);
}
/** How far the file has come, as a line that goes round the block. */
vec4 progress() {
    vec2 s=size(),a=along(place,s,34.);
    float d=rounded(place,s,34.),done=pair.x/4000.,at=a.x/a.y;
    float on=1.-smoothstep(done-.004,done,at),head=exp(-abs(at-done)*a.y/70.)*step(at,done)*step(done,.999);
    float line=cut(abs(d+3.)-2.2),glow=exp(-abs(d+3.)/9.)*(.35+.65*head)*step(d,0.);
    vec3 c=mix(ink.rgb,bright(ink.rgb,.65),head);
    return vec4(c,clamp(max(line,glow*.75)*on,0.,1.)*ink.a);
}
/** The glass: a triangle with round corners that breathes. */
vec4 prism() {
    vec2 p=place;
    float t=TURN*seconds/64.,sway=.07*sin(t*9.)+hover*.10*sin(t*21.);
    p=mat2(cos(sway),-sin(sway),sin(sway),cos(sway))*p;
    // The distance to a triangle with three equal sides.
    const float k=1.7320508,r=39.;
    vec2 w=vec2(abs(p.x)-r,4.-p.y+r/k);
    if (w.x+k*w.y>0.) w=vec2(w.x-k*w.y,-k*w.x-w.y)*.5;
    w.x-=clamp(w.x,-2.*r,0.);
    float d=-length(w)*sign(w.y)-9.;
    vec3 A=ink.rgb;
    float up=clamp((p.y+44.)/80.,0.,1.);
    vec3 glass=mix(turned(A,-.20),turned(A,.02),clamp(.5+p.x/90.,0.,1.));
    float shine=smoothstep(.35,0.,abs(fract((p.x*.7+p.y*.4)/150.-seconds*9./64.)-.5)*2.);
    vec3 c=mix(glass*mix(.32,.9,light),glass,.25+.55*up);
    c=mix(c,vec3(1.),shine*.22+.10);
    float body=cut(d)*mix(.62,.80,hover),rim=cut(abs(d+1.6)-1.6);
    c=mix(c,bright(A,mix(.55,.15,light)),rim);
    // The glow is gone before the piece ends, or one would see its corners.
    float alpha=max(body,rim),glow=exp(-max(d,0.)/mix(8.,15.,hover))*mix(.20,.50,hover)*step(0.,d)*(1.-smoothstep(62.,108.,length(place)));
    // A cross instead of the light when a file does not fit.
    if (extra>.01) {
        vec2 z=p-vec2(0.,8.);
        float x=min(side(z,vec2(-9.),vec2(9.)),side(z,vec2(-9.,9.),vec2(9.,-9.)))-2.2;
        c=mix(c,vec3(1.),cut(x)*extra);
        alpha=max(alpha,cut(x)*extra);
    }
    c=mix(A,c,alpha/max(alpha+glow*(1.-alpha),1e-4));
    return vec4(c,(alpha+glow*(1.-alpha))*ink.a);
}

// ---- A shader of the library ----
vec4 card_() {
    int i=int(mod(extra,64.)+.5);
    float chosen=mod(floor(extra/64.),64.)/63.,shown=floor(extra/4096.)/63.,d=rounded(place,CARD,24.);
    vec2 at=place/CARD;
    vec3 A=ink.rgb;
    // Without a picture every place has a light of its own.
    vec3 empty=mix(vec3(.066,.066,.076),vec3(.90,.912,.94),light);
    float own=fract(float(i)*.382);
    vec2 e=(place-CARD*vec2(.15+.7*own,.12))/vec2(250.,170.),f=(place-CARD*vec2(.95-.7*own,.75))/vec2(230.,150.);
    empty=mix(empty,turned(A,-.02-.10*own),exp(-dot(e,e)*1.3)*mix(.42,.34,light));
    empty=mix(empty,turned(A,-.19),exp(-dot(f,f)*1.3)*mix(.34,.28,light));
    float sweep=fract(seconds*14./64.-dot(place,vec2(.0010,.0004)));
    empty=mix(empty,A,.13*smoothstep(.75,1.,sweep));
    vec3 c=empty;
    // It comes a little closer below the cursor.
    if (shown>0.) c=mix(c,shot(i,(at-.5)/(1.+.05*hover)+.5),shown);
    // The words need a calm place.
    float low=smoothstep(.34,1.,at.y);
    c=mix(c,vec3(.03,.028,.04),low*low*.88);
    // A thin light runs over the glass while the mouse is there.
    float shine=place.x+place.y*.55-fract(seconds*28./64.)*900.+140.;
    c+=.10*hover*exp(-shine*shine/900.);
    float rim=clamp((d+2.2+.8*chosen)/px+.5,0.,1.),lit=max(hover*.75,chosen);
    c=mix(c,mix(mix(vec3(.17),vec3(.78,.81,.87),light),mix(A,bright(A,.35),.5*(1.-light)),lit),rim*mix(.75,1.,lit));
    return vec4(c,cut(d)*ink.a);
}

// ---- The stage ----
vec3 nothing(vec2 p) {
    vec3 c=mix(vec3(.052,.052,.060),vec3(.86,.875,.91),light);
    vec2 a=(p-STAGE*vec2(.30,.35))/vec2(620.,380.),b=(p-STAGE*vec2(.78,.70))/vec2(560.,360.);
    c=mix(c,turned(ink.rgb,-.05),exp(-dot(a,a)*1.4)*.20);
    c=mix(c,turned(ink.rgb,-.17),exp(-dot(b,b)*1.4)*.18);
    float grid=max(cut(abs(mod(p.x,46.)-23.)-.5),cut(abs(mod(p.y,46.)-23.)-.5));
    return mix(c,ink.rgb,grid*.05);
}
vec4 monitor() {
    vec2 p=place,at=p/STAGE;
    float d=rounded(p,STAGE,30.);
    if (d>px) discard;
    int code=int(extra+.5),slot=code&1;
    bool blankNew=(code&2)!=0,blankOld=(code&4)!=0;
    float busy=float(code>>3&63)/63.,near=float(code>>9&63)/63.,way=pair.y/2000.,split=pair.x;
    vec3 A=ink.rgb;
    // The new picture comes behind a light that runs over the stage. The glass bends a little there.
    float lean=(p.y-STAGE.y*.5)*.20,run=mix(-210.,STAGE.x+210.,way),l=p.x+lean-run;
    bool fresh_=way>=1. || l<0.;
    float bend=way>0. && way<1.?exp(-abs(l)/46.):0.;
    vec2 q=at+vec2(-.030*bend*sign(l),0.);
    float zoom=mix(1.,1.035,near);
    int which=fresh_?slot:1-slot;
    vec3 c;
    if (fresh_?blankNew:blankOld) c=nothing(p);
    else {
        c=vec3(0.);
        float after_=clamp((p.x-split)/px+.5,0.,1.);
        if (after_>0.) c+=after_*wide(which,1,q,zoom);
        if (after_<1.) c+=(1.-after_)*wide(which,0,q,zoom);
    }
    if (bend>0.) {
        float ahead=step(0.,l);
        c+=mix(A,bright(A,.4),.5)*(exp(-abs(l)/mix(90.,26.,ahead))*.38+.55*exp(-l*l/10.));
    }
    // Before and after, with the line between them.
    if (hover>0.) {
        float line=p.x-split,there=hover*smoothstep(-2.,14.,split)*smoothstep(-2.,14.,STAGE.x-split);
        c+=A*exp(-abs(line)/24.)*.30*there*step(0.,line);
        c=mix(c,vec3(1.),cut(abs(line)-1.25)*there);
        vec2 v=p-vec2(clamp(split,0.,STAGE.x),STAGE.y*.5);
        float disc_=length(v)-24.;
        c=mix(c,vec3(0.),exp(-max(disc_,0.)/8.)*.32*hover);
        c=mix(c,vec3(.985),cut(disc_)*hover);
        vec2 w=vec2(abs(v.x)-9.,abs(v.y));
        float arrow=max(abs(w.x+w.y-3.5)*.7071-1.3,w.y-6.5)+(w.x<-2.7?9.:0.);
        c=mix(c,mix(A*.85,vec3(.12),.35),cut(arrow)*hover);
    }
    // While the shader is made, a light goes through the glass.
    if (busy>0.) {
        float y=(at.y-fract(seconds*20./64.)*1.35+.17)*STAGE.y;
        c=mix(c,A,busy*.22*exp(-abs(y)/70.)*step(y,0.));
        c+=A*busy*.35*exp(-y*y/6.);
    }
    // The words on it are white in both themes, so they get a calm place.
    float top=1.-smoothstep(0.,.22,at.y),low=smoothstep(mix(.76,.44,near),1.,at.y),left=1.-smoothstep(.25,.85,at.x);
    c*=1.-.50*top*top;
    c=mix(c,vec3(.03,.028,.04),low*mix(.40,mix(.52,.80,left),near));
    float rim=clamp((d+1.7)/px+.5,0.,1.);
    c=mix(c,mix(vec3(.22),vec3(.72,.75,.82),light),rim*.8);
    return vec4(c,cut(d)*ink.a);
}
vec3 around(int slot,bool blank_,vec2 at) {
    if (blank_) return ink.rgb*.20;
    vec3 c=vec3(0.);
    float all=0.;
    for (int y=-1;y<=1;y++) for (int x=-2;x<=2;x++) {
        float w=exp(-float(x*x)*.35-float(y*y)*.5);
        c+=w*wide(slot,1,clamp(at+vec2(x,y)*vec2(.075,.11),.02,.98),1.);
        all+=w;
    }
    c/=all;
    // Grey light would only look like fog.
    float l=dot(c,vec3(.299,.587,.114));
    return clamp(l+(c-l)*1.55,0.,1.);
}
/** The light that the picture throws on the room. It ends before the edges of the page. */
vec4 ambient() {
    vec2 n=clamp(place,vec2(0.),STAGE),q=place-n;
    float far=length(q/vec2(31.,q.y<0.?23.:210.));
    if (far>=1. || far<=0. && rounded(place,STAGE,30.)<-2.) discard;
    int code=int(extra+.5),slot=code&1;
    float way=smoothstep(0.,1.,clamp((pair.y/2000.*(STAGE.x+420.)-210.-n.x)/300.+.5,0.,1.));
    vec3 c=vec3(0.);
    if (way>0.) c+=way*around(slot,(code&2)!=0,n/STAGE);
    if (way<1.) c+=(1.-way)*around(1-slot,(code&4)!=0,n/STAGE);
    float fall=1.-smoothstep(0.,1.,far);
    return vec4(c,fall*.62*ink.a);
}
/** The switch of the menu. */
vec4 toggle() {
    float on=mod(extra,64.)/63.,at=mod(floor(extra/64.),256.)/255.*1.2-.1,pulse=floor(extra/16384.)/63.;
    vec2 q=place-vec2(37.5,0.);
    vec3 A=ink.rgb,back=mix(mix(vec3(.196),vec3(.702,.733,.796),light),A,on);
    float d=rounded(q+vec2(37.5,21.),vec2(75.,42.),21.),body=cut(d);
    float wave_=pulse>.02?.32*pulse*cut(d-3.-pulse*4.):0.;
    vec3 c=back;
    c=mix(c,mix(mix(vec3(.635),vec3(1.),light),vec3(.078),on),cut(length(q-vec2(-16.5+at*33.,0.))-15.6-.6*hover));
    float alpha=max(body,wave_);
    return vec4(mix(A,c,body/max(alpha,1e-4)),alpha*ink.a);
}

void main() {
    float reveal=1.;
    if (circle.x!=0. || circle.y!=0.) {
        float d=length(circle);
        reveal=clamp(.5-(d-1.)/max(fwidth(d),1e-6),0.,1.);
        if (reveal<=0.) discard;
    }
    // The two ends of a list are soft.
    vec2 soft=clamp(inside/26.,0.,1.);
    soft*=soft*(3.-2.*soft);
    reveal*=soft.x*soft.y;
    px=max(max(fwidth(place.x),fwidth(place.y)),1e-4);
    vec4 c;
    if (kind==WORDS) c=vec4(ink.rgb,textureLod(Sampler0,place,0.).a*ink.a);
    else if (kind==BOX || kind==FRAME) {
        vec2 s=size();
        float r=min(hover*63.,min(s.x,s.y)*.5),d=rounded(place,s,r);
        c=vec4(ink.rgb,ink.a*cut(kind==BOX?d:abs(d+1.25)-1.25));
    }
    else if (kind==ROOM) c=room();
    else if (kind==BLOCK) c=blocks();
    else if (kind==PROGRESS) c=progress();
    else if (kind==PRISM) c=prism();
    else if (kind==TILE) c=card_();
    else if (kind==MONITOR) c=monitor();
    else if (kind==AMBIENT) c=ambient();
    else if (kind==GLASS) c=card(plain(),size(),1.);
    else if (kind==SWITCH) c=toggle();
    else if (kind==DOT) {
        float d=length(place),grow=fract(seconds*14./64.+extra*.013),wave_=hover*cut(abs(d-6.-9.*grow)-.8)*(1.-grow)*(1.-grow)*.8;
        c=vec4(ink.rgb,max(cut(d-6.),wave_)*ink.a);
    }
    else {
        float d=length(place),angle=fract(atan(place.y,place.x)/TURN-seconds*56./64.);
        c=vec4(ink.rgb,cut(abs(d-extra)-2.)*smoothstep(0.,.9,angle)*ink.a);
    }
    c.a*=reveal;
    if (c.a<.002) discard;
    fragColor=c;
}
