#version 330
#extension GL_ARB_separate_shader_objects : require
// The page with its words and digits, and the player on the card of the Studio.
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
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
layout(location=0) out vec4 fragColor;

// The cards of Home. Everything repeats after 64 seconds, so each motion has a whole number of rounds in that time.
// The kinds, the places and the sizes are the ones of HomePage.
const int WORDS=0,HERO=1,PLAYER=2,SKY=3,SPEED=4,QUICK=5,PARTS=6,GRAPH=7,TILE=8,PIP=9,DISC=10,ROW=11;
const int PANORAMA=13,FRIENDS_ART=14,FRIENDS_HOVER=15;
const float TURN=6.28318530718;
// The size of the picture of a page comes from Menu.
const vec2 SHEET=vec2(float(SHEET_W),float(SHEET_H)),TILE_SIZE=vec2(221.,156.);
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
/** Its outline lights up next to the cursor. */
vec4 card(vec3 c,vec2 size,float outline) {
    float d=rounded(place,size,28.),edge=cut(d);
    float rim=clamp((d+1.7)/px+.5,0.,1.);
    c=mix(c,mix(vec3(.135),vec3(.80,.825,.88),light),rim*outline);
    // Panorama carries parallax rather than the pointer position in pair.
    if (kind==PANORAMA) return vec4(c,edge*ink.a);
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

// ---- Gargantua ----
const vec2 HERO_SIZE=vec2(982.,430.);
// The middle of the black hole, and one Schwarzschild radius in units of the menu. Its shadow is 2.6 of them wide to each side.
const vec2 HOLE=vec2(900.,150.);
const float RS=53.,SHADOW=2.598,NEAR=2.,FAR=10.2;
// How far the eye is. It hangs just above the disc, so the near side of it is wide and low.
const float EYE=20.;

float stars(vec2 p,float cell,float many,float rounds) {
    vec2 i=floor(p/cell);
    float h=hash(i+7.3);
    if (h>many) return 0.;
    vec2 at=(i+.2+.6*vec2(hash(i+21.),hash(i+43.)))*cell,d=p-at;
    float size=mix(.7,1.35,hash(i+61.)*hash(i+61.));
    float shine=.55+.45*wave(rounds+floor(hash(i+88.)*9.),h*31.);
    return shine*exp(-dot(d,d)/(size*size));
}
/** Where the planet is, in Schwarzschild radii. It goes around a place in the open sky, so it can always be seen. */
vec3 planet() {
    float a=TURN*seconds/32.;
    vec2 at=vec2(cos(a),.42*sin(a)),e=vec2(cos(.22),-sin(.22));
    return vec3(vec2(-7.08,-.13)+(e*at.x+vec2(-e.y,e.x)*at.y)*(1.+.12*sin(2.*a)),sin(a));
}
vec3 turned(vec3 c,float a) {
    const vec3 k=vec3(.57735);
    return max(c*cos(a)+cross(k,c)*sin(a)+k*dot(k,c)*(1.-cos(a)),0.);
}
/** The accent color at full light. A little of the other colors stays in it, so that the hottest gas can become white. */
vec3 own() {
    vec3 c=ink.rgb/max(max(ink.r,ink.g),max(ink.b,.05));
    float rich=1.-min(c.r,min(c.g,c.b));
    return mix(vec3(1.),(c-1.+rich)/max(rich,.02),.86*smoothstep(0.,.45,rich));
}
vec4 globe(vec2 d,vec3 at) {
    float size=.18*(1.+.05*at.z);
    vec2 m=(d-at.xy)/size;
    float l=length(m);
    if (l>2.2) return vec4(0.);
    float soft=px/RS/size,cover=clamp((1.-l)/soft+.5,0.,1.);
    vec3 n=vec3(m,sqrt(max(0.,1.-dot(m,m)))),L=normalize(vec3(-at.xy,.9));
    vec3 tint=mix(turned(own(),.35),vec3(1.),.45);
    float a=TURN*seconds*3./64.,land=noise(vec3(n.x*cos(a)+n.z*sin(a),n.y*3.4,n.z*cos(a)-n.x*sin(a))*2.6);
    // A dark ball with a thin bright edge on the side of the hole.
    float lit=dot(n,L),day=smoothstep(-.35,.95,lit);
    vec3 c=vec3(.012,.009,.014)+mix(tint*.30,bright(tint,.45),smoothstep(.3,.75,land))*(day+.07);
    float rim=pow(1.-n.z,1.8);
    c+=bright(tint,.6)*rim*(.05+2.2*smoothstep(-.1,.7,lit));
    float air=(1.-cover)*exp(-max(l-1.,0.)*4.5)*.5*smoothstep(-.1,.9,dot(m/max(l,1e-3),normalize(L.xy)));
    return vec4(mix(bright(tint,.45),min(c,1.),cover),max(cover,air));
}
/** The accent color as light. It plays into the colors beside it, like the logo does. */
vec3 glow(float r,float a,vec2 d) {
    float t=TURN*seconds/64.,play=.55*sin(a+.55*r-3.*t)+.45*sin(.42*d.x-.3*d.y+5.*t);
    return turned(own(),.40*play);
}
/**
 * The gas of the disc at a place, seen from above: its light and how much it hides. smoke.png holds two pictures of it, unrolled.
 * The inner gas goes around faster. So that it never winds up endlessly, the two pictures take turns, each time from another side.
 */
vec4 gas(vec2 at,vec2 dx,vec2 dy,vec2 d) {
    float r=length(at);
    if (r<NEAR || r>FAR) return vec4(0.);
    float a=atan(at.y,at.x),speed=2.6*inversesqrt(r*r*r);
    vec2 across=vec2(-at.y,at.x)/(r*r*TURN),down=at/(r*(FAR-NEAR));
    vec2 gx=vec2(dot(dx,across),dot(dx,down)),gy=vec2(dot(dy,across),dot(dy,down));
    float x=seconds/8.,k=fract(x),l=fract(x+.5),v=(r-NEAR)/(FAR-NEAR);
    float one=hash(vec2(mod(floor(x),8.),3.)),two=hash(vec2(mod(floor(x+.5),8.),7.));
    vec2 p=textureGrad(Sampler2,vec2((a-speed*8.*(k-.5))/TURN+one,v),gx,gy).rg,q=textureGrad(Sampler2,vec2((a-speed*8.*(l-.5))/TURN+two,v),gx,gy).ba;
    vec2 f=mix(p,q,abs(2.*k-1.));
    // White hot inside, then the accent color, and torn dark smoke at the edge.
    float rough=f.x-.5,far=smoothstep(3.4,6.6,r),edge=smoothstep(9.4,7.6,r+1.3*rough+.6*(1.-f.y)),inner=smoothstep(2.05,2.75,r+.35*rough);
    float heat=9.*smoothstep(5.3,3.3,r+.5*rough)+3.1*smoothstep(7.6,4.4,r)+.62;
    float light=heat*mix(mix(.72,1.28,f.x),(.10+2.9*f.x*f.x)*mix(.20,1.15,f.y),far);
    // A brighter cloud goes around with the gas.
    light*=1.+.55*exp(-3.*(1.-cos(a-TURN*seconds*3./64.)))*far;
    float much=inner*edge;
    return vec4(light*much*glow(r,a,d),much*mix(1.,mix(.42,.94,f.x*.4+f.y*.6),far));
}
/** The black hole. Its picture is a photo of space, so it is dark in both themes, and the words on it are white. */
vec3 hero() {
    vec3 A=ink.rgb;
    float intro=extra,t=TURN*seconds/64.;
    vec2 p=place,look=pair;
    vec3 sky=vec3(.040);
    vec2 d=(p-HOLE-look)/RS;
    float b=length(d);
    // The hole moves what is behind it away from itself.
    vec2 back=p+d*RS*(1.-9./max(b*b,3.)-1.);

    // Thin clouds of light.
    vec2 w=(back-look*.25)/170.;
    float warp=noise(w*1.1+vec2(cos(t),sin(t))*.8+3.)*1.7+noise(w*2.3-vec2(sin(t),cos(t))*.7)*.7;
    float cloud=noise(w+warp+vec2(0.,1.2*sin(t)))*.62+noise(w*2.6+warp*1.4+7.)*.38;
    float side=smoothstep(60.,640.,p.x+.55*(p.y-215.));
    cloud=smoothstep(.36,.95,cloud)*mix(.25,1.,side);
    sky=mix(sky,A*.62,cloud*.34*intro);
    // Two fields of stars at different distances.
    float dots=stars(back-look*.35,23.,.34,17.)+1.3*stars(back-look*.8+300.,47.,.42,11.);
    sky=mix(sky,vec3(1.),min(1.,dots)*.85*mix(.55,1.,side)*smoothstep(2.9,4.2,b));
    // A falling star every eight seconds.
    float turn=floor(seconds/8.),fly=(mod(seconds,8.)-2.)/1.1;
    if (fly>0. && fly<1.) {
        vec2 go=normalize(vec2(1.,.42)),r=p-vec2(120.+330.*hash(turn+5.),20.+80.*hash(turn+17.))-go*200.*fly;
        float along=dot(r,-go),across=dot(r,vec2(-go.y,go.x)),tail=clamp(1.-along/110.,0.,1.)*step(-1.5,along);
        sky=mix(sky,vec3(1.),sin(fly*3.14159)*tail*tail*exp(-across*across*.8)*.9);
    }
    // Large soft grains.
    for (int i=0;i<7;i++) {
        float n=float(i),h=hash(n+3.),k=hash(n+31.);
        vec2 at=vec2(mod(h*1080.+seconds*(1.+floor(k*3.))*1080./64.,1080.)-50.,40.+350.*hash(n+71.)+16.*wave(3.+n,h))+look*(1.6+k);
        float size=3.+7.*k,l=length(p-at);
        sky=mix(sky,bright(A,.45),smoothstep(size,size*.35,l)*(.06+.10*h)*(.6+.4*wave(5.+n,k)));
    }

    // The cursor moves the eye a little: the disc opens and turns.
    float roll=-.33-look.x*.0012,tilt=.10-look.y*.0020,s=sin(tilt),c=cos(tilt);
    vec2 e=vec2(cos(roll),sin(roll)),q=vec2(dot(d,e),dot(d,vec2(-e.y,e.x))),way=q/max(b,1e-3);
    // Every pixel follows its ray, which bends around the hole and can meet the disc twice.
    vec2 at[2]=vec2[](vec2(99.,0.),vec2(99.,0.));
    float meet=atan(s,c*way.y),angle=0.,u=1./EYE,v=1./max(b,.05);
    for (int hit=0;hit<2 && b<15. && u<1.;hit++) {
        float to=meet+3.14159265*float(hit),h=(to-angle)/12.;
        for (int i=0;i<12;i++) {
            // u is one over the distance: u''=1.5u²-u.
            float a1=u*(1.5*u-1.),u2=u+.5*h*v,v2=v+.5*h*a1,a2=u2*(1.5*u2-1.),u3=u+.5*h*v2,v3=v+.5*h*a2,a3=u3*(1.5*u3-1.),u4=u+h*v3,v4=v+h*a3,a4=u4*(1.5*u4-1.);
            u+=h/6.*(v+2.*v2+2.*v3+v4);
            v+=h/6.*(a1+2.*a2+2.*a3+a4);
            if (u>=1. || u<-.01) break;
        }
        angle=to;
        if (u<=0.) break;
        if (u<1.) at[hit]=vec2(sin(to)*way.x,cos(to)*c+sin(to)*s*way.y)/u;
    }
    vec4 g=gas(at[0],dFdx(at[0]),dFdy(at[0]),d),lower=gas(at[1],dFdx(at[1]),dFdy(at[1]),d);
    // Right at the shadow the second picture is thinner than a pixel.
    lower*=smoothstep(SHADOW+.10,SHADOW+.24,b);
    // The gas grows out of the hole when the page opens.
    float grown=smoothstep(b/12.,b/12.+.35,intro*1.35),open=(1.-g.a*grown)*(1.-lower.a*grown);
    vec3 fire=(g.rgb+(1.-g.a)*lower.rgb)*grown;

    sky*=smoothstep(SHADOW-px/RS,SHADOW+px/RS,b);

    // The white gas shines on everything around it.
    vec3 around=glow(4.,atan(q.y,q.x),d);
    float strip=length(vec2(max(abs(q.x)-3.6,0.)*.8,q.y-.35));
    fire+=around*(b>SHADOW?.75*exp(-max(b-3.5,0.)/.55)+.16*exp(-max(b-3.5,0.)/2.2):.75*exp((b-SHADOW)/.16)+.10*exp((b-SHADOW)/.7))*intro;
    fire+=around*(.30*exp(-strip/.45)+.10*exp(-strip/1.6))*intro;
    vec3 col=1.-(1.-sky*open)*exp(-fire);
    // The thin ring of light that has gone around the hole.
    float thin=.6*px/RS,ring=clamp((max(.012,thin)-abs(b-SHADOW-.07))/max(.013,thin)+.3,0.,1.);
    col=mix(col,vec3(1.),ring*(1.-g.a*grown)*grown*.92);
    vec4 ball=globe(d,planet());
    col=mix(col,ball.rgb,ball.a*intro);
    return col;
}

// ---- The player ----
const vec2 PLAYER_SIZE=vec2(480.,732.);
const float FLOOR=592.;
vec4 body(vec2 p) {
    // The picture of HomeStage goes from edge to edge of the card. What flies up there fades below the title.
    if (p.y>=PLAYER_SIZE.y) return vec4(0.);
    return textureLod(Sampler1,vec2(p.x/PLAYER_SIZE.x,1.-p.y/PLAYER_SIZE.y),0.)*smoothstep(8.,108.,p.y);
}
vec3 player() {
    vec3 A=ink.rgb;
    vec2 p=place;
    // White light rises from the lower edge, on the calm ground of every preview.
    vec3 c=mix(vec3(.0705),vec3(.89,.905,.945),light);
    float up=clamp((p.y-130.)/600.,0.,1.);
    c=mix(c,mix(vec3(.225),vec3(.72,.75,.83),light),up*up*.85);
    vec2 r=place-pair;
    c=mix(c,A,exp(-dot(r,r)/52000.)*hover*.05);

    vec2 f=vec2(p.x-240.,(p.y-FLOOR)/.24);
    float far=length(f),soft=max(fwidth(far),1e-4),angle=atan(f.y,f.x)/TURN;
    // The stage: a soft light, a whole ring, and one of dashes that turns.
    float pad=smoothstep(178.,20.,far);
    c=mix(c,bright(A,.35),pad*mix(.26,.42,light)*(.85+.15*wave(16.,0.)));
    float line=clamp((1.7-abs(far-150.))/soft+.5,0.,1.);
    c=mix(c,bright(A,mix(.2,0.,light)),line*.85);
    float part=abs(fract(angle*24.+seconds*24./64.)-.5)*2.;
    float dash=clamp((7.-abs(far-172.))/soft+.5,0.,1.)*smoothstep(.62,.54,part);
    c=mix(c,A,dash*.42);
    float sweep=fract(angle-seconds*8./64.);
    c=mix(c,bright(A,.5),clamp((3.6-abs(far-150.))/soft+.5,0.,1.)*pow(sweep,7.));
    // A veil of light stands on the ring.
    float x=abs(f.x)/150.,h=FLOOR-p.y;
    if (x<1. && h>-40.) {
        float base=.24*150.*sqrt(1.-x*x),veil=exp(-max(h+base,0.)/95.)*smoothstep(0.,7.,h+base)*pow(x,5.);
        float curtain=.65+.35*noise(vec2(f.x*.055+wave(2.,0.)*2.,1.));
        c=mix(c,bright(A,.35),veil*curtain*.34);
    }
    vec4 m=body(vec2(p.x,2.*FLOOR+3.-p.y));
    c=mix(c,m.rgb/max(m.a,1e-3),m.a*.20*smoothstep(110.,0.,p.y-FLOOR)*step(FLOOR,p.y));
    // The shadow at the feet.
    c*=1.-mix(.50,.26,light)*exp(-dot(f,f)/3600.);

    float dust=0.;
    for (int i=0;i<2;i++) {
        float cell=i==0?30.:44.;
        float column=floor(p.x/cell),n=column+float(i)*40.,k=hash(n+2.);
        float y=fract(seconds*(2.+floor(k*4.))/64.*2.+hash(n+13.));
        vec2 at=vec2((column+.25+.5*hash(n+29.))*cell+5.*wave(5.+floor(k*6.),k),FLOOR+10.-y*430.);
        vec2 q=p-at;
        float size=1.1+1.5*hash(n+51.),inside=smoothstep(175.,120.,abs(at.x-240.));
        dust+=inside*sin(y*3.14159)*exp(-dot(q,q)/(size*size))*(.4+.6*k);
    }
    vec3 grain=mix(bright(A,.55),A*.85,light);
    c=mix(c,grain,min(1.,dust*.8)*.6);
    vec4 b=body(p);
    c=c*(1.-b.a)+b.rgb;
    c=mix(c,grain,min(1.,dust)*.35);
    // The buttons below stand on a calm ground.
    return mix(c,mix(vec3(.105),vec3(.93,.94,.97),light),.80*smoothstep(596.,700.,p.y));
}

// ---- The sky of the world ----
const vec2 SKY_SIZE=vec2(480.,280.);
vec3 hex(int v) { return vec3(v>>16&255,v>>8&255,v&255)/255.; }
float cloud(vec2 p,vec2 at,float s) {
    p-=at;
    float d=min(min(max(abs(p.x-46.*s)-46.*s,abs(p.y-34.*s)-14.*s),max(abs(p.x-46.*s)-26.*s,abs(p.y-16.*s)-16.*s)),max(abs(p.x-84.*s)-24.*s,abs(p.y-24.*s)-14.*s));
    return cut(d);
}
float height(float column,float seed,float rough) {
    return floor((noise(vec2(column*rough,seed))*.72+noise(vec2(column*rough*2.7,seed+9.))*.28)*8.);
}
vec3 ridge(vec3 back,vec2 p,float cell,float base,float seed,float rough,float trees,vec3 color,vec3 crown) {
    float x=p.x/cell,column=floor(x),top=base-cell*height(column,seed,rough);
    float inside=clamp((p.y-top)/px+.5,0.,1.);
    vec3 c=back;
    if (trees>0.) for (int i=-1;i<2;i++) {
        // A trunk of one block and leaves of three by two, and one block on top.
        float n=column+float(i);
        if (hash(n+seed*3.)>trees || hash(n-1.+seed*3.)<=trees) continue;
        float ground=base-cell*height(n,seed,rough),lean=1.4*wave(9.,n*.13);
        vec2 at=vec2((n+.5)*cell,ground);
        c=mix(c,crown*.55,block(p,at+vec2(0.,-cell*.9),vec2(cell*.45,cell*2.)));
        c=mix(c,crown,block(p,at+vec2(lean*.5,-cell*2.5),vec2(cell*2.6,cell*1.6)));
        c=mix(c,crown*1.12,block(p,at+vec2(lean,-cell*3.7),vec2(cell*1.4,cell)));
    }
    float gust=pow(.5+.5*sin(TURN*(column*.03-seconds*10./64.)),4.);
    float blade=smoothstep(cell*.55,cell*.45,p.y-top);
    return mix(c,color*(1.+blade*(.12+.14*gust)-.10*smoothstep(0.,cell*5.,p.y-top)),inside);
}
float rain(vec2 p,float cell,float len,float rounds,float seed) {
    float x=p.x+p.y*.22,c=floor(x/cell),h=hash(c+seed),L=170.;
    float y=mod(p.y-L*(seconds*(rounds+floor(24.*hash(c+seed+31.)))/64.+h),L);
    float side=abs((fract(x/cell)-.5-.4*(hash(c+seed+57.)-.5))*cell);
    return cut(side-.9)*smoothstep(0.,len,y)*cut(y-len);
}
vec3 landscape(vec2 p,vec2 look,float ticks,float wet,float storm) {
    float angle=ticks/24000.*TURN,high=sin(angle);
    float day=smoothstep(-.12,.30,high),dusk=(1.-smoothstep(0.,.34,abs(high-.03)))*(1.-wet);
    vec3 top=mix(mix(hex(0x070a1c),hex(0x3f7bd6),day),hex(0x43397c),dusk*.75);
    vec3 low=mix(mix(hex(0x232b5c),hex(0xa8d0f7),day),hex(0xf59a5e),dusk);
    vec3 gray=mix(hex(0x5f6b7d),hex(0x343a49),storm)*mix(.45,1.,day);
    top=mix(top,gray*.75,.88*wet);
    low=mix(low,gray,.82*wet);
    vec3 c=mix(top,low,clamp(p.y/218.,0.,1.));
    float dark=(1.-day)*(1.-wet);

    if (dark>.02) {
        vec2 q=p-look*.2;
        float s=stars(q,19.,.42,13.)+1.2*stars(q+90.,41.,.5,9.);
        c+=dark*min(1.,s)*smoothstep(230.,90.,p.y)*vec3(.88,.92,1.);
        // The band of the galaxy.
        float away=(q.y-40.-(q.x-60.)*.34)/46.;
        c+=dark*exp(-away*away)*vec3(.10,.09,.18)*(.35+.65*noise(q*.035+4.))*1.1;
        float turn=floor(seconds/8.),fly=mod(seconds,8.)-4.6;
        if (fly>0. && fly<1.) {
            vec2 go=normalize(vec2(1.,.46)),r=q-vec2(60.+200.*hash(turn),24.+50.*hash(turn+9.))-go*130.*fly;
            float along=dot(r,-go),across=dot(r,vec2(-go.y,go.x)),tail=clamp(1.-along/62.,0.,1.)*step(-1.,along);
            c+=dark*sin(fly*3.14159)*tail*tail*exp(-across*across*.9)*vec3(.9,.92,1.);
        }
    }
    if (wet<.98) {
        // The sun and the moon of the game are square. They travel from the left to the right.
        bool sun=high>=-.09;
        float phase=mod(ticks+(sun?0.:12000.),24000.);
        if (sun && phase>18000.) phase-=24000.;
        float t=clamp(phase/12000.,-.05,1.05),size=sun?46.:38.;
        vec2 at=vec2(480.*(.12+.76*t),214.-150.*sin(3.14159265*clamp(t,0.,1.)))+look*.3,d=p-at;
        vec3 color=sun?mix(hex(0xfff6c8),hex(0xffd27a),dusk):hex(0xe6ebff);
        float far=length(d),clear=1.-wet;
        if (sun) {
            c+=clear*color*vec3(.34,.27,.16)*exp(-far*far/7600.);
            float beams=.5+.5*cos(atan(d.y,d.x)*8.+TURN*seconds*8./64.);
            c+=clear*color*.15*beams*beams*smoothstep(size*.5,size*.9,far)*exp(-far/56.);
            vec2 glow=d/vec2(190.,58.);
            c+=hex(0xff8a4a)*dusk*.42*exp(-dot(glow,glow));
        } else c+=clear*color*.15*exp(-far*far/5200.);
        for (int i=3;i>0;i--) {
            float r=size*(1.+float(i)*(.30+.06*wave(16.,.1*float(i))));
            c=mix(c,color,clear*(sun?.13:.075)*cut(rounded(d+r*.5,vec2(r),r*.16)));
        }
        c=mix(c,color,clear*block(p,at,vec2(size)));
        if (!sun) {
            c=mix(c,color*.86,clear*block(p,at+vec2(-8.,-5.),vec2(11.)));
            c=mix(c,color*.89,clear*block(p,at+vec2(9.,8.),vec2(8.)));
            c=mix(c,color*.91,clear*block(p,at+vec2(8.,-12.),vec2(6.)));
        }
    }
    vec3 white=mix(mix(hex(0x39426b),vec3(1.),day),hex(0xffd9c2),dusk*.6);
    white=mix(white,mix(hex(0xa3adbb),hex(0x6b7386),storm)*mix(.5,1.,day),wet);
    float flash=0.;
    if (storm>0.) {
        float s=mod(seconds,6.4);
        flash=storm*(.55*exp(-abs(s-.05)*9.)+.4*exp(-abs(s-.32)*12.));
    }
    white+=flash*vec3(.8,.85,1.);
    for (int i=0;i<4;i++) {
        // A cloud leaves on the right and comes back on the left.
        float n=float(i),s=.62+.42*hash(n+4.),room=480.+110.*s;
        vec2 at=vec2(mod(room*(n+.4*hash(n+40.))/4.+seconds*(i<2?1.:2.)*room/64.,room)-108.*s,34.+62.*hash(n+23.)+2.*wave(6.+n,n*.3))+look*(.4+.2*n);
        float shade=1.-.13*smoothstep(12.*s,44.*s,p.y-at.y);
        c=mix(c,white*shade,cloud(p,at,s)*mix(mix(.20,.80,day),.97,wet));
    }
    if (wet>0.) {
        for (int i=0;i<8;i++) {
            float n=float(i),s=1.25+.3*hash(n+11.),room=480.+110.*1.6;
            vec2 at=vec2(mod(room*n/8.+seconds*room/64.,room)-110.*1.6,-34.+13.*hash(n+3.))+look*.5;
            c=mix(c,white*(.96-.14*smoothstep(12.*s,46.*s,p.y-at.y)),wet*cloud(p,at,s));
        }
        c=mix(c,hex(0xb9d7f5),wet*.34*rain(p,13.,20.,60.,5.));
    }

    float shade=max(day,.13)*mix(1.,.62,wet);
    vec3 warm=1.+flash*vec3(1.3,1.5,1.9)+vec3(.35,.12,-.05)*dusk;
    vec3 fog=bright(low,.05);
    c=ridge(c,p-look*.5,13.,246.,2.,.16,0.,mix(mix(hex(0x141a30),hex(0x7fae8e),shade),fog,.42)*warm,vec3(0.));
    c=ridge(c,p-look*.9,11.,262.,5.,.13,.15,mix(mix(hex(0x10162a),hex(0x639c63),shade),fog,.16)*warm,mix(hex(0x0f1526),hex(0x4d8653),shade)*warm);
    c=ridge(c,p-look*1.5,15.,296.,8.,.12,.17,mix(hex(0x0a0e1b),hex(0x467e4b),shade)*warm,mix(hex(0x080b16),hex(0x35683d),shade)*warm);
    if (wet>0.) c=mix(c,hex(0xc6e0fa),wet*.42*rain(p,21.,30.,74.,80.));
    if (dark>.3) for (int i=0;i<8;i++) {
        // Fireflies between the trees.
        float n=float(i),pulse=.5+.5*wave(14.+n*3.,n*.23);
        vec2 r=p-look*1.2-vec2(30.+58.*n+20.*wave(5.+mod(n,4.),n*.31),222.+18.*wave(7.+mod(n*3.,4.),n*.17));
        c+=hex(0xcdf77a)*pulse*pulse*(dark-.3)*1.1*(exp(-dot(r,r)*.12)+.16*exp(-dot(r,r)*.012));
    }
    return c;
}
vec3 sky() {
    float ticks=floor(extra/256.),wet=mod(floor(extra/16.),16.)/15.,storm=mod(extra,16.)/15.;
    vec2 look=clamp((pair-SKY_SIZE*.5)*.028,-8.,8.)*hover;
    // The picture comes closer from the ground.
    float zoom=1.+.035*hover;
    vec2 base=vec2(240.,280.);
    px/=zoom;
    vec3 c=landscape((place-base)/zoom+base,look,ticks,wet,storm);
    px*=zoom;
    // White words have to be readable on every sky.
    vec2 corner=place/vec2(330.,190.),other=(place-vec2(480.,0.))/vec2(220.,110.);
    c*=1.-.40*exp(-dot(corner,corner)*1.6)-.26*exp(-dot(other,other)*1.6);
    return clamp(c,0.,1.);
}

#include <nova_visuals:friends.glsl>

// ---- Small things ----
/** One second of the graph. The curve goes through all points without a corner. */
vec4 graph() {
    float t=fract(place.x),a=floor(extra/2048.)/8.,d=mod(extra,2048.)/8.,b=pair.x,c=pair.y;
    const float STEP=8.;
    float k0=(c-a)*.5,k1=(d-b)*.5;
    float h=((2.*b-2.*c+k0+k1)*t+(-3.*b+3.*c-2.*k0-k1))*t*t+k0*t+b;
    float slope=(3.*(2.*b-2.*c+k0+k1)*t+2.*(-3.*b+3.*c-2.*k0-k1))*t+k0;
    // The heights are measured from the lower edge of the card.
    float y=280.-place.y,soft=px;
    float off=abs(y-h)/sqrt(1.+slope*slope/(STEP*STEP));
    float x=(place.x-hover*63./64.)*STEP;
    float line=clamp((1.75-off)/soft+.5,0.,1.);
    float under=clamp((h-y)/soft+.5,0.,1.);
    // Light runs along the line from time to time.
    float glint=(x-fract(seconds*8./64.)*760.+140.)/44.;
    glint=exp(-glint*glint);
    float deep=clamp(y/max(h,1.),0.,1.);
    float fill=under*deep*deep*mix(.30,.26,light)*(1.+.8*glint);
    vec3 color=mix(ink.rgb,bright(ink.rgb,mix(.65,.35,light)),line*glint);
    float glow=exp(-off*off/60.)*mix(.16,.10,light);
    float all=max(line,min(1.,fill+glow*(1.-under*.4)));
    all*=smoothstep(0.,46.,x)*cut(rounded(vec2(x,place.y),SKY_SIZE,28.)+1.7);
    return vec4(color,all*ink.a);
}
vec4 tile() {
    float on=mod(extra,64.)/63.,at=mod(floor(extra/64.),256.)/255.*1.2-.1,pulse=floor(extra/16384.)/63.;
    vec2 p=place,size=TILE_SIZE;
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
    return vec4(mix(A,c,edge),max(edge,circle_)*ink.a);
}
/** One feature of a page. It fills up from the left. */
vec4 pip() {
    float on=mod(extra,64.)/63.,w=floor(extra/64.);
    float d=rounded(place,vec2(w,9.),4.5);
    float full=clamp(.5+(on*(w+3.)-1.5-place.x)/1.5,0.,1.);
    vec3 c=mix(mix(vec3(.185),vec3(.86,.88,.925),light),ink.rgb,full);
    float glint=(fract(seconds*8./64.)*2600.-300.-pair.x-place.x)/30.;
    c=mix(c,bright(ink.rgb,mix(.6,.35,light)),full*exp(-glint*glint));
    return vec4(c,cut(d)*ink.a);
}
vec4 row() {
    float d=rounded(place,vec2(448.,52.),16.);
    return vec4(mix(vec3(1.),vec3(.12,.16,.30),light),cut(d)*hover*mix(.055,.06,light)*ink.a);
}
/** The second under the cursor on the graph: a thin line and a dot. */
vec4 mark() {
    float d=length(place),line=cut(abs(place.x)-.8)*step(0.,place.y)*smoothstep(130.,0.,place.y)*.55;
    float whole=cut(d-6.5),core=cut(d-3.6),halo=.28*exp(-d*d/160.)*smoothstep(20.,14.,d);
    vec3 c=mix(ink.rgb,mix(vec3(.07),vec3(1.),light),core);
    return vec4(c,max(max(line,whole),halo)*ink.a);
}

void main() {
    float reveal=1.;
    if (circle.x!=0. || circle.y!=0.) {
        float d=length(circle);
        reveal=clamp(.5-(d-1.)/max(fwidth(d),1e-6),0.,1.);
        if (reveal<=0.) discard;
    }
    px=max(max(fwidth(place.x),fwidth(place.y)),1e-4);
    vec4 c;
    if (kind==WORDS) {
        c=textureLod(Sampler0,place/SHEET,0.);
        c.a*=ink.a;
    }
    else if (kind==PANORAMA) c=panorama();
    else if (kind==FRIENDS_ART) c=textureLod(Sampler0,place,0.)*vec4(1.,1.,1.,ink.a);
    else if (kind==FRIENDS_HOVER) c=vec4(ink.rgb,ink.a*cut(rounded(place,pair,19.)));
    else if (kind==HERO) {
        c.rgb=hero();
        float d=rounded(place,HERO_SIZE,28.);
        c.rgb=mix(c.rgb,mix(vec3(.135),vec3(.80,.825,.88),light),clamp((d+1.7)/px+.5,0.,1.)*.8);
        c.rgb+=(hash(gl_FragCoord.xy)-.5)/255.;
        c.a=cut(d)*ink.a;
    }
    else if (kind==PLAYER) c=card(player()+(hash(gl_FragCoord.xy)-.5)/255.,PLAYER_SIZE,1.);
    else if (kind==SKY) c=card(sky(),SKY_SIZE,mix(.35,.55,light));
    else if (kind==SPEED) c=card(plain(),SKY_SIZE,1.);
    else if (kind==QUICK) c=card(plain(),vec2(982.,436.),1.);
    else if (kind==PARTS) c=card(plain(),vec2(480.,436.),1.);
    else if (kind==GRAPH) {
        // Across, its place counts in seconds.
        px=max(fwidth(place.y),1e-4);
        c=graph();
    }
    else if (kind==TILE) c=tile();
    else if (kind==PIP) c=pip();
    else if (kind==DISC) c=disc();
    else if (kind==ROW) c=row();
    else c=mark();
    c.a*=reveal;
    if (c.a<.002) discard;
    fragColor=c;
}
