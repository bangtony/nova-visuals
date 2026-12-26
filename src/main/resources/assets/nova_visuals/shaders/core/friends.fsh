#version 330
#extension GL_ARB_separate_shader_objects : require
// The atlas of the page with its words and pictures, and the player on the own card.
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
// The two players of the lobby.
uniform sampler2D Sampler2;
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

// The cards of Friends. The kinds, the places and the sizes are the ones of FriendsPage.
const int WORDS=0,PICTURE=1,HERO=2,CARD=3,ME=4,LOBBY=5,TILE=6,BOX=7,FRAME=8,FRIEND=9,DISC=10,DOT=11,SPINNER=12,RING=13,BEAM=14;
#include <nova_visuals:cards.glsl>

/** The size of a piece, two whole numbers in one. */
vec2 size() { return vec2(floor(extra/2048.),mod(extra,2048.)); }

// ---- The circle of friends ----
// The orbits are the ones of FriendsPage: the heads on them come from there.
const vec2 SUN=vec2(738.,206.);
const float SQUASH=.40;
const vec2 LEAN=vec2(.97815,-.20791);

/** Space with the light of your star. The card gets lower for a conversation, and the star leaves it. */
vec3 space(vec2 size,float talk) {
    vec3 A=ink.rgb;
    vec2 p=place,look=pair,sun=mix(SUN,vec2(860.,-150.),talk)+look;
    vec3 c=vec3(.040);
    float t=TURN*seconds/64.,side=smoothstep(40.,640.,p.x+.4*(p.y-215.));
    vec2 w=(p-look*.4)/175.;
    float warp=noise(w*1.1+vec2(cos(t),sin(t))*.8+3.)*1.7+noise(w*2.3-vec2(sin(t),cos(t))*.7)*.7;
    float cloud=noise(w+warp+vec2(0.,1.2*sin(t)))*.62+noise(w*2.6+warp*1.4+7.)*.38;
    c=mix(c,A*.62,smoothstep(.36,.95,cloud)*mix(.22,1.,side)*.32);
    float dots=stars(p-look*.35,23.,.34,17.)+1.3*stars(p-look*.8+300.,47.,.42,11.);
    c=mix(c,vec3(1.),min(1.,dots)*.85*mix(.5,1.,side));
    // A falling star every eight seconds.
    float turn=floor(seconds/8.),fly=(mod(seconds,8.)-3.)/1.1;
    if (fly>0. && fly<1.) {
        vec2 go=normalize(vec2(1.,.38)),r=p-vec2(90.+300.*hash(turn+5.),14.+70.*hash(turn+17.))-go*200.*fly;
        float along=dot(r,-go),across=dot(r,vec2(-go.y,go.x)),tail=clamp(1.-along/110.,0.,1.)*step(-1.5,along);
        c=mix(c,vec3(1.),sin(fly*3.14159)*tail*tail*exp(-across*across*.8)*.9);
    }

    vec2 d=p-sun;
    float far=length(d),shown=1.-talk;
    vec2 q=vec2(d.x*LEAN.x+d.y*LEAN.y,d.y*LEAN.x-d.x*LEAN.y);
    for (int i=0;i<3;i++) {
        float r=112.+51.*float(i);
        vec2 e=vec2(q.x,q.y/SQUASH);
        float l=length(e),slope=length(vec2(e.x,e.y/SQUASH))/max(l,1e-3),line=abs(l-r)/max(slope,1e-3);
        float near=smoothstep(-r,r,e.y),angle=atan(e.y,e.x)/TURN;
        // A light runs along each orbit, the inner one is the fastest.
        float run=fract(angle-seconds*float(7-2*i)/64.+.3*float(i));
        c=mix(c,bright(A,.55),cut(line-.75)*shown*(.13+.20*near+.62*pow(run,14.)));
    }
    // The star: a warm core and rays that change slowly.
    vec2 dir=d/max(far,1e-3);
    float rays=noise(vec3(dir*2.6+vec2(cos(t),sin(t))*.9,far*.018))*.6+noise(vec3(dir*6.+vec2(sin(2.*t),cos(2.*t))*.8,far*.03+4.))*.4;
    float glow=exp(-max(far-24.,0.)/34.)*(.45+.85*rays);
    c=mix(c,bright(A,.25),min(1.,glow)*.85);
    c=mix(c,bright(A,.72),smoothstep(46.,24.,far)*.75);

    float grey=dot(c,vec3(.299,.587,.114));
    // White words stand on the left side and at the lower edge.
    float quiet=(1.-smoothstep(300.,520.,p.x))*mix(1.,.7,talk);
    c=mix(c,vec3(.040)+(c-vec3(grey))*.25,quiet*.45);
    return c;
}
vec4 hero() {
    float talk=fract(extra);
    vec2 size=vec2(982.,floor(extra));
    vec3 c=space(size,talk*1.0159)+(hash(gl_FragCoord.xy)-.5)/255.;
    return framed(c,size,.8);
}

// ---- Your own card ----
const vec2 ME_SIZE=vec2(480.,430.);
const float BELT=322.;
vec4 me() {
    vec3 A=ink.rgb;
    vec2 p=place;
    // White light rises from the lower edge, on the calm ground of every preview.
    vec3 c=mix(vec3(.0705),vec3(.89,.905,.945),light);
    float up=clamp((p.y-60.)/(BELT-60.),0.,1.);
    c=mix(c,mix(vec3(.225),vec3(.72,.75,.83),light),up*up*.85);
    vec2 r=p-pair;
    c=mix(c,A,exp(-dot(r,r)/52000.)*hover*.05);
    // Soft curtains of the accent color stand behind the player.
    float x=(p.x-240.)/150.;
    if (abs(x)<1.) {
        float veil=pow(1.-x*x,1.5)*smoothstep(90.,250.,p.y)*(.35+.65*noise(vec2(p.x*.045+2.*wave(2.,0.),1.+wave(1.,.3))));
        c=mix(c,bright(A,mix(.25,.1,light)),veil*mix(.20,.24,light));
    }
    float dust=0.;
    for (int i=0;i<2;i++) {
        float cell=i==0?34.:47.;
        float column=floor(p.x/cell),n=column+float(i)*40.,k=hash(n+2.);
        float y=fract(seconds*(2.+floor(k*4.))/64.*2.+hash(n+13.));
        vec2 q=p-vec2((column+.25+.5*hash(n+29.))*cell+5.*wave(5.+floor(k*6.),k),BELT+6.-y*230.);
        float grain=1.1+1.4*hash(n+51.);
        dust+=sin(y*3.14159)*exp(-dot(q,q)/(grain*grain))*(.4+.6*k);
    }
    vec3 grain=mix(bright(A,.55),A*.85,light);
    c=mix(c,grain,min(1.,dust*.8)*.6);
    // The player, large and cut at the belt. The picture of HomeStage has the feet at 592, extra keeps the size with every pair of wings.
    vec2 m=vec2(240.+(p.x-240.)*1.44*extra,592.-(435.-p.y)*1.44*extra);
    vec4 b=m.x>0. && m.x<480. && m.y>0.?textureLod(Sampler1,vec2(m.x/480.,1.-m.y/732.),0.)*smoothstep(94.,108.,p.y):vec4(0.);
    c=c*(1.-b.a)+b.rgb;
    // The ledge with the buttons.
    float ledge=clamp((p.y-BELT)/px+.5,0.,1.);
    c*=1.-(1.-ledge)*.28*smoothstep(BELT-46.,BELT,p.y)*mix(1.,.35,light);
    vec3 floor_=mix(vec3(.092),vec3(.965,.972,.99),light);
    floor_=mix(floor_,A,exp(-dot(r,r)/42000.)*hover*mix(.075,.055,light));
    floor_=mix(floor_,mix(vec3(.19),vec3(.82,.845,.90),light),cut(abs(p.y-BELT-1.)-1.));
    c=mix(c,floor_,ledge);
    return card(c,ME_SIZE,1.);
}

// ---- The lobby, which is the background of the whole page ----
const vec2 PAGE=vec2(1605.,1269.);
const float FEET=838.;
float luma(vec3 c) { return dot(c,vec3(.299,.587,.114)); }
vec3 scene(vec2 at) { return textureLod(Sampler2,at,0.).rgb; }
/** The picture of LobbyStage. Extra: how far it has come, and the light of the two as they come. Pair: where the two stand, from the middle. */
vec4 lobby() {
    vec3 A=ink.rgb;
    vec2 p=place;
    float shown=mod(extra,64.)/63.,x0=p.x-PAGE.x*.5;
    vec2 come=vec2(mod(floor(extra/64.),64.),floor(extra/4096.))/63.;
    // The picture is larger than the page. Every pixel is the middle of all that lies in it, which is smooth and still sharp.
    vec2 at=vec2(p.x/PAGE.x,1.-p.y/PAGE.y),one=px/PAGE,a=one*vec2(.33,.12),b=one*vec2(-.12,.33);
    vec3 c=.25*(scene(at+a)+scene(at-a)+scene(at+b)+scene(at-b));
    vec3 up=scene(at+vec2(0.,one.y)),low=scene(at-vec2(0.,one.y)),right=scene(at+vec2(one.x,0.)),left=scene(at-vec2(one.x,0.));
    // A little clearer, but never brighter or darker than what is around it.
    c=clamp(c+(c-.25*(up+low+right+left))*.45,min(c,min(min(up,low),min(right,left))),max(c,max(max(up,low),max(right,left))));
    // With many players the names stand in one long row.
    vec2 row=vec2(x0/640.,(p.y-905.)/44.);
    row.x*=row.x*row.x;
    float dark=hover*exp(-dot(row,row));
    for (int i=0;i<2;i++) {
        // The name below each of them needs a calm place.
        vec2 name=vec2(x0-pair[i],p.y-916.)/vec2(200.,48.);
        dark=max(dark,exp(-dot(name,name)));
        // Each comes in a column of light.
        float flash=come[i];
        if (flash<=0.) continue;
        float x=x0-pair[i],q=x/(17.+86.*flash),w=x/104.;
        c=mix(c,bright(A,.75),exp(-q*q)*smoothstep(FEET+28.,FEET-22.,p.y)*flash*.72);
        c=mix(c,bright(A,.85),exp(-w*w*1.4)*smoothstep(FEET+22.,FEET-64.,p.y)*smoothstep(130.,450.,p.y)*flash*flash*.85);
    }
    // Calm behind the words, and darker towards the edges.
    vec2 edge=(p-PAGE*.5)/PAGE,corner=p/vec2(660.,200.);
    c*=1.-.58*smoothstep(.32,.76,length(edge*vec2(1.,.9)));
    c*=1.-.56*smoothstep(828.,965.,p.y);
    c*=1.-.40*dark;
    c*=1.-.42*exp(-dot(corner,corner)*1.3);
    c=mix(mix(vec3(.0235),vec3(1.),light),c,shown*shown*(3.-2.*shown));
    c+=(hash(gl_FragCoord.xy)-.5)/255.;
    // Only the lower corners of the page are round.
    return vec4(c,cut(rounded(p+vec2(0.,60.),PAGE+vec2(0.,60.),26.))*ink.a);
}

/** The column of light in which one of many comes. The place is measured from the feet, hover is the strength. */
vec4 beam() {
    float flash=hover,q=place.x/(17.+86.*flash),w=place.x/104.;
    float thin=exp(-q*q)*smoothstep(28.,-22.,place.y)*flash*.72;
    float wide=exp(-w*w*1.4)*smoothstep(22.,-64.,place.y)*smoothstep(-708.,-388.,place.y)*flash*flash*.85;
    float all=1.-(1.-thin)*(1.-wide);
    return vec4((bright(ink.rgb,.75)*thin*(1.-wide)+bright(ink.rgb,.85)*wide)/max(all,1e-4),all*ink.a);
}

// ---- A friend with news ----
const vec2 FRIEND_SIZE=vec2(298.,330.);
/** Extra has two parts from 0 to 63: how much the friend is here, and how much waits to be read. */
vec4 friend_() {
    vec3 A=ink.rgb;
    vec2 p=place;
    float here=mod(extra,64.)/63.,news=floor(extra/64.)/63.;
    float d=rounded(p,FRIEND_SIZE,21.);
    vec3 c=mix(mix(vec3(.106),vec3(.135),hover),mix(vec3(.941,.949,.973),vec3(.905,.918,.955),hover),light);
    // Light rises from the lower edge.
    float up=clamp((p.y-60.)/270.,0.,1.);
    c=mix(c,mix(vec3(.205),vec3(.80,.825,.89),light),up*up*.55);
    float t=TURN*seconds/64.;
    // A band of light, for whoever is in the game now. It waves behind the head.
    float x=p.x/298.,mid=96.+20.*sin(x*5.+2.*t*3.)+12.*sin(x*9.-t*5.+1.),band=(p.y-mid)/(p.y<mid?26.:78.);
    float streak=.55+.45*noise(vec2(p.x*.07+2.5*wave(3.,0.),2.+wave(2.,.2)));
    c=mix(c,bright(A,mix(.12,.2,light)),here*exp(-band*band)*streak*mix(.30,.26,light));
    // Waves leave the head as long as the friend is here.
    vec2 q=p-vec2(149.,92.);
    float far=length(q);
    for (int i=0;i<2;i++) {
        float grow=fract(seconds*10./64.+.5*float(i));
        c=mix(c,bright(A,mix(.35,0.,light)),here*cut(abs(far-58.-46.*grow)-.8)*(1.-grow)*(1.-grow)*.55);
    }
    vec2 r=p-pair;
    c=mix(c,A,exp(-dot(r,r)/20000.)*hover*mix(.08,.06,light));
    // With news a calm light goes round the outline.
    float ring=clamp((d+2.6)/px+.5,0.,1.),angle=atan(p.y-165.,p.x-149.)/TURN,run=fract(angle-seconds*6./64.);
    c=mix(c,mix(A,bright(A,mix(.55,.35,light)),pow(run,9.)),ring*news*mix(.80,1.,pow(run,5.)));
    c=mix(c,mix(vec3(.175),vec3(.86,.88,.925),light),clamp((d+1.6)/px+.5,0.,1.)*(1.-news));
    return vec4(c,cut(d)*ink.a);
}

vec4 dot_() {
    float d=length(place);
    // Whoever is online has a soft wave around the dot.
    float grow=fract(seconds*14./64.+extra*.013),wave_=hover*cut(abs(d-7.-8.*grow)-.8)*(1.-grow)*(1.-grow)*.7;
    return vec4(ink.rgb,max(cut(d-7.),wave_)*ink.a);
}
vec4 spinner() {
    float d=length(place),angle=fract(atan(place.y,place.x)/TURN-seconds*56./64.);
    return vec4(ink.rgb,cut(abs(d-extra)-2.)*smoothstep(0.,.9,angle)*ink.a);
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
    else if (kind==PICTURE) {
        c=textureLod(Sampler0,place,0.);
        c.rgb/=max(c.a,1e-4);
        // Far away or not here: darker and with less color.
        c.rgb=mix(c.rgb,vec3(dot(c.rgb,vec3(.299,.587,.114))),extra*.75)*mix(1.,.72,extra);
        c.a*=ink.a;
    }
    else if (kind==BOX) {
        vec2 s=size();
        c=vec4(ink.rgb,ink.a*cut(rounded(place,s,min(hover*63.,min(s.x,s.y)*.5))));
    }
    else if (kind==FRAME) {
        vec2 s=size();
        c=vec4(ink.rgb,ink.a*cut(abs(rounded(place,s,min(hover*63.,min(s.x,s.y)*.5))+1.25)-1.25));
    }
    else if (kind==HERO) c=hero();
    else if (kind==CARD) c=card(plain(),size(),1.);
    else if (kind==ME) c=me();
    else if (kind==LOBBY) c=lobby();
    else if (kind==BEAM) c=beam();
    else if (kind==TILE) c=tile(vec2(174.,156.));
    else if (kind==FRIEND) c=friend_();
    else if (kind==DISC) c=disc();
    else if (kind==DOT) c=dot_();
    else if (kind==SPINNER) c=spinner();
    else c=vec4(ink.rgb,cut(abs(length(place)-extra)-1.25)*ink.a);
    c.a*=reveal;
    if (c.a<.002) discard;
    fragColor=c;
}
