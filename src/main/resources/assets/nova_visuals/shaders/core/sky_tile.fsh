#version 330
#extension GL_ARB_separate_shader_objects : require
layout(location=0) in vec2 place;
layout(location=1) flat in vec4 ink;
layout(location=2) flat in int scene;
layout(location=3) flat in float ticks;
layout(location=4) flat in float seconds;
layout(location=5) flat in float focus;
layout(location=0) out vec4 fragColor;

// The living pictures of Time & Weather. Everything repeats after 64 seconds, so each motion has a whole number of
// rounds in that time.
const float TURN=6.28318530718, H=112.;
float w,px;

vec3 hex(int c) { return vec3(c>>16&255,c>>8&255,c&255)/255.; }
float hash(float n) { return fract(sin(n*127.1+3.7)*43758.5453); }
float wave(float rounds,float shift) { return sin(TURN*(seconds*rounds/64.+shift)); }
float cut(float d) { return clamp(.5-d/px,0.,1.); }
float box(vec2 p,vec2 center,vec2 size) {
    vec2 c=clamp((size*.5-abs(p-center))/px+.5,0.,1.);
    return c.x*c.y;
}
float rounded(vec2 p,vec2 center,vec2 size,float r) {
    vec2 q=abs(p-center)-size*.5+r;
    return length(max(q,0.))+min(max(q.x,q.y),0.)-r;
}
float line(vec2 p,vec2 a,vec2 b) {
    vec2 d=b-a;
    return length(p-a-d*clamp(dot(p-a,d)/dot(d,d),0.,1.));
}

// ---- The sky ----
float cloud(vec2 p,vec2 at,float s) {
    p-=at;
    float d=rounded(p,vec2(23.,17.)*s,vec2(46.,14.)*s,3.);
    d=min(d,rounded(p,vec2(23.,8.)*s,vec2(26.,16.)*s,3.));
    return min(d,rounded(p,vec2(42.,12.)*s,vec2(24.,14.)*s,3.));
}
// A cloud leaves on the right and comes back on the left.
float drift(float at,float rounds,float width) { return mod(at+(w+width)*seconds*rounds/64.,w+width)-width; }
vec3 clouds(vec3 sky,vec2 p,vec3 color,float opacity,float low,float s,int count,float rounds,float seed) {
    float width=70.*s;
    for (int i=0;i<count;i++) {
        vec2 at=vec2(drift((w+width)*(float(i)+.35*hash(seed+float(i)))/float(count),rounds,width),
                low+9.*hash(seed+7.+float(i))+.8*wave(8.+float(i),hash(seed+float(i))));
        float c=cut(cloud(p,at,s));
        sky=mix(sky,color*(1.-.13*smoothstep(8.*s,24.*s,p.y-at.y)),c*opacity);
    }
    return sky;
}

float rain(vec2 p,float cell,float len,float rounds,float seed) {
    float x=p.x+p.y*.27,c=floor(x/cell),h=hash(c+seed),L=74.;
    float y=mod(p.y-L*(seconds*(rounds+floor(24.*hash(c+seed+31.)))/64.+h),L);
    float side=abs((fract(x/cell)-.5-.4*(hash(c+seed+57.)-.5))*cell);
    return cut(side-.85)*smoothstep(0.,len,y)*cut(y-len);
}

const int FAR[14]=int[14](1,2,2,3,2,1,0,1,1,2,3,3,2,1);
const int NEAR[14]=int[14](2,1,1,0,0,1,1,2,1,0,0,1,2,2);
float top(int ridge,int column) {
    int i=clamp(column,0,13);
    return ridge==0?H*(.76-.045*float(FAR[i])):H*(.90-.045*float(NEAR[i]));
}
vec3 ridge(vec3 back,vec2 p,int kind,vec3 color,float wind) {
    float cell=w/14.,x=p.x/cell,soft=px/cell;
    int i=int(floor(x-soft*.5)),j=int(floor(x+soft*.5));
    float share=i==j?0.:clamp((x+soft*.5-float(j))/soft,0.,1.);
    float a=top(kind,i),b=top(kind,j);
    float inside=mix(clamp((p.y-a)/px+.5,0.,1.),clamp((p.y-b)/px+.5,0.,1.),share);
    // The upper blocks catch the light, and the wind goes through them.
    float crown=mix(clamp((a+4.6-p.y)/px+.5,0.,1.),clamp((b+4.6-p.y)/px+.5,0.,1.),share);
    float gust=pow(.5+.5*sin(TURN*(floor(x)/14.*1.5-seconds*16./64.)),3.);
    return mix(back,color*(1.+crown*(.10+wind*gust)),inside);
}

vec4 landscape(vec2 p,int weather) {
    float angle=ticks/24000.*TURN,height=sin(angle);
    float day=smoothstep(-.12,.30,height),dusk=1.-smoothstep(0.,.34,abs(height-.03));
    vec3 high=mix(mix(hex(0x090c20),hex(0x4a86dd),day),hex(0x4b3f86),dusk*.75);
    vec3 low=mix(mix(hex(0x232b5c),hex(0xa8d0f7),day),hex(0xf59a5e),dusk);
    if (weather>1) {
        vec3 gray=hex(weather==2?0x5f6b7d:0x343a49);
        high=mix(high,gray*.75,.88);
        low=mix(low,gray,.82);
    }
    vec3 c=mix(high,low,clamp(p.y/(H*.86),0.,1.));
    float dark=weather>1?0.:1.-day;

    if (dark>.02) {
        for (int i=0;i<26;i++) {
            float n=float(i);
            vec2 at=vec2(6.+fract(n*.61803398875)*(w-12.),5.+fract(n*.7548776662+.13)*H*.62);
            bool large=i%5==0;
            float shine=dark*(.35+float(i*53%150)/255.)*(.62+.38*wave(10.+float(i%7)*4.,n*.37));
            c=mix(c,vec3(1.),shine*box(p,at,vec2(large?2.6:1.7)));
            if (large) {
                vec2 d=abs(p-at);
                c+=shine*.5*max(0.,1.-max(d.x,d.y)/5.)*max(cut(d.x-.45),cut(d.y-.45))*hex(0xc8d4ff);
            }
        }
        // One falling star every eight seconds.
        float round=floor(seconds/8.)+float(scene)*11.,s=(mod(seconds,8.)-1.-float(scene))/.95;
        if (dark>.6 && s>0. && s<1.) {
            vec2 way=normalize(vec2(1.,.46)),from=vec2(w*(.06+.42*hash(round)),H*(.07+.2*hash(round+9.)));
            vec2 head=from+way*62.*s,r=p-head;
            float along=dot(r,-way),across=abs(dot(r,vec2(-way.y,way.x)));
            float tail=clamp(1.-along/30.,0.,1.)*step(-.8,along);
            c+=dark*sin(s*3.14159)*tail*tail*(cut(across-.8)+.35*exp(-across*across*.18))*hex(0xe6ebff);
        }
    }

    if (weather<2) {
        // The sun and the moon of the game are square. They travel from the left to the right.
        bool sun=height>=-.09;
        float phase=mod(ticks+(sun?0.:12000.),24000.);
        if (sun && phase>18000.) phase-=24000.;
        float t=clamp(phase/12000.,-.05,1.05),size=H*(sun?.23:.19);
        vec2 at=vec2(w*(.14+.72*t),H*(.74-.52*sin(3.14159265*clamp(t,0.,1.))));
        // In the picture of the sunset the sun goes down between the hills.
        if (scene==2) at=vec2(w*.48,at.y-7.);
        vec2 d=p-at;
        vec3 color=sun?mix(hex(0xfff6c8),hex(0xffd27a),dusk):hex(0xe6ebff);
        float far=length(d);
        if (sun) {
            c+=color*vec3(.34,.27,.16)*exp(-far*far/1100.);
            // Slow beams of light.
            float beams=.5+.5*cos(atan(d.y,d.x)*8.+TURN*seconds*8./64.);
            c+=color*.16*beams*beams*smoothstep(size*.5,size*.9,far)*exp(-far/24.);
            vec2 glow=d/vec2(52.,20.);
            c+=hex(0xff8a4a)*dusk*.42*exp(-dot(glow,glow));
        } else c+=color*.13*exp(-far*far/760.);
        for (int i=3;i>0;i--) {
            float r=size*(1.+float(i)*(.32+.07*wave(16.,.1*float(i))));
            c=mix(c,color,(sun?.14:.08)*cut(rounded(p,at,vec2(r),r*.17)));
        }
        c=mix(c,color,box(p,at,vec2(size)));
        if (!sun) {
            c=mix(c,color*.86,box(p,at+vec2(-4.,-2.5),vec2(5.)));
            c=mix(c,color*.89,box(p,at+vec2(4.5,4.),vec2(4.)));
            c=mix(c,color*.91,box(p,at+vec2(4.,-6.),vec2(2.8)));
        }
    }

    if (weather==0 && day>.05) {
        // Three birds on their way.
        for (int i=0;i<3;i++) {
            float n=float(i);
            vec2 at=vec2((w+50.)*fract(seconds*4./64.+.12+.27*float(scene)+n*.055+.5*step(2.,n))-25.,H*(.30+.07*n)+3.*wave(12.+n,n*.3));
            float flap=wave(92.+n*8.,n*.4)*2.4,sway=.8*max(0.,-flap)*.3;
            vec2 r=vec2(abs(p.x-at.x),p.y-at.y+sway);
            float bird=min(line(r,vec2(0.),vec2(2.4,-1.2-flap*.4)),line(r,vec2(2.4,-1.2-flap*.4),vec2(5.4,-flap)));
            c=mix(c,hex(0x26324f),.72*day*cut(bird-.7));
        }
    }
    if (weather==1) {
        c=clouds(c,p,mix(hex(0xaeb7d8),vec3(1.),day),.5*day+.1,H*.36,.5,2,3.,40.);
        c=clouds(c,p,mix(hex(0xaeb7d8),vec3(1.),day),.72*day+.16,H*.13,.78,2,2.,11.);
    }

    float flash=0.,bolt=1e3,shown=0.;
    if (weather==3) {
        // A strike every 3.2 seconds: it runs down, stays for a moment and goes out softly.
        float round=floor(seconds/3.2),s=mod(seconds,3.2);
        flash=.34*smoothstep(0.,.06,s)*exp(-s*3.4);
        shown=(1.-.35*smoothstep(.1,1.9,s))*(1.-smoothstep(1.9,2.5,s));
        float side=mod(round,2.)*2.-1.;
        vec2 q=vec2((p.x-w*(.5+.17*(mod(round,3.)-1.)))*side+w*.53,p.y);
        vec2 v[7]=vec2[7](vec2(.545,.26),vec2(.44,.58),vec2(.51,.58),vec2(.46,.84),vec2(.62,.50),vec2(.54,.50),vec2(.615,.26));
        vec2 full=vec2(151.,H);
        q.x+=151.*.53-w*.53;
        float sign=1.;
        bolt=1e6;
        for (int i=0,j=6;i<7;j=i,i++) {
            vec2 a=v[i]*full,e=v[j]*full-a,r=q-a;
            vec2 near=r-e*clamp(dot(r,e)/dot(e,e),0.,1.);
            bolt=min(bolt,dot(near,near));
            bvec3 k=bvec3(q.y>=a.y,q.y<v[j].y*H,e.x*r.y>e.y*r.x);
            if (all(k) || all(not(k))) sign=-sign;
        }
        bolt=max(sign*sqrt(bolt),p.y-H*mix(.26,.9,clamp(s/.1,0.,1.)));
    }
    if (weather>1) {
        vec3 color=hex(weather==2?0xb4bdcb:0x6b7386);
        c=mix(c,color*.72,.95*cut(p.y-7.));
        c=clouds(c,p,color*.80,.95,-1.,1.05,4,1.,3.)+flash*.6*hex(0xcfdcff);
        vec3 lit=hex(0xffe9a0)*shown;
        if (weather==3) {
            c+=lit*.40*exp(-max(bolt,0.)/7.);
            c=mix(c,hex(0xfff3c4),shown*cut(bolt));
        }
        c=clouds(c,p,color+flash*hex(0xcfdcff),.97,-9.,1.2,4,2.,23.);
        c=mix(c,hex(0xb9d7f5),.40*rain(p,7.5,10.,132.,5.));
    }

    // Two ridges of blocks.
    float shade=max(day,.12)*(weather>1?.62:1.);
    vec3 light=1.+flash*vec3(1.3,1.5,1.9)+vec3(.35,.12,-.05)*dusk;
    c=ridge(c,p,0,mix(hex(0x141a30),hex(0x6ba36b),shade)*light,.10);
    c=ridge(c,p,1,mix(hex(0x0b0f1d),hex(0x4a8450),shade)*light,.14);

    if (weather>1) {
        c=mix(c,hex(0xc6e0fa),.52*rain(p,12.5,15.,170.,80.));
        // The drops that reach the ground.
        float cell=w/14.,column=floor(p.x/cell);
        for (int i=-1;i<2;i++) {
            float n=column+float(i);
            if (n<0. || n>13.) continue;
            float h=hash(n+90.),s=fract(seconds*(52.+floor(h*22.))/64.+h*3.)/.4;
            if (s>=1.) continue;
            vec2 r=vec2(abs(p.x-(n+.5)*cell),p.y-top(1,int(n)));
            c=mix(c,hex(0xd8ebff),.8*(1.-s)*box(r,vec2(1.+3.6*s,-.6-9.*s*(1.-s)),vec2(1.5)));
        }
    }
    if (dark>.3) for (int i=0;i<5;i++) {
        // Fireflies between the trees.
        float n=float(i),pulse=.5+.5*wave(14.+n*3.,n*.23);
        vec2 at=vec2(w*(.14+.18*n)+9.*wave(5.+n,n*.31)+4.*wave(11.-n,n*.7),H*.77+7.*wave(7.+mod(n*3.,4.),n*.17));
        vec2 r=p-at;
        c+=hex(0xcdf77a)*pulse*pulse*(dark-.3)*1.2*(exp(-dot(r,r)*.30)+.22*exp(-dot(r,r)*.028));
    }
    return vec4(c,1.);
}

// ---- The symbols for "as the server has it", on the grid of MenuIcon ----
float clock(vec2 p) {
    vec2 r=p-12.;
    float minute=TURN*seconds*12./64.,hour=TURN*(seconds/64.+.17);
    float d=abs(length(r)-10.);
    d=min(d,line(r,vec2(0.),6.*vec2(sin(minute),-cos(minute))));
    return cut(min(d,line(r,vec2(0.),4.1*vec2(sin(hour),-cos(hour))))-.925);
}
float weather(vec2 p) {
    vec2 q=p-vec2(.55*wave(12.,0.),0.),r=p-vec2(15.5,7.6);
    float sky=min(length(q-vec2(7.2,16.75)),length(q-vec2(17.1,16.95))+.2)-3.75;
    sky=min(min(sky,length(q-vec2(12.2,13.9))-4.7),max(abs(q.x-12.15)-4.95,abs(q.y-17.2)-3.3));
    float angle=atan(r.y,r.x)+TURN*seconds*3./64.,part=TURN/8.;
    angle=mod(angle,part)-part*.5;
    vec2 ray=length(r)*vec2(cos(angle),sin(angle));
    float beam=6.7+.35*wave(16.,.2);
    float sun=min(abs(length(r)-3.7),line(ray,vec2(beam,0.),vec2(beam+.5,0.)))-.925;
    return max(cut(abs(sky)-.925),cut(sun)*clamp((sky-1.7)/px+.5,0.,1.));
}

void main() {
    bool time=scene<5;
    w=time?116.:151.;
    px=max(fwidth(place.y),1e-4);
    float edge=cut(rounded(place,vec2(w,H)*.5,vec2(w,H),14.));
    if (edge<=0.) discard;
    float zoom=1.+.07*focus;
    vec2 center=vec2(w,H)*.5;
    vec4 color;
    if (scene==0 || scene==5) {
        zoom*=44./24.;
        px/=zoom;
        vec2 p=(place-center)/zoom+12.;
        color=vec4(ink.rgb,scene==0?clock(p):weather(p));
    } else {
        px/=zoom;
        // The picture comes closer from the ground, so that the horizon keeps its place.
        vec2 base=vec2(center.x,H);
        color=landscape((place-base)/zoom+base,time?0:scene-5);
    }
    fragColor=vec4(clamp(color.rgb,0.,1.),color.a*edge*ink.a);
}
