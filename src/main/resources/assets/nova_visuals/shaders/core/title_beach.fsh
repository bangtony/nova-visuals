#version 330
#extension GL_ARB_separate_shader_objects : require
#extension GL_ARB_gpu_shader5 : require

#include <nova_visuals:beach.glsl>
#include <nova_visuals:sunlight.glsl>
#ifdef BAY
#include <nova_visuals:joined.glsl>
#endif
uniform sampler2D Blocks;
uniform sampler2D Mirror;
uniform sampler2D Clouds;
layout(location=0) in vec2 uv;
layout(location=1) in vec4 tint;
layout(location=2) in vec3 light;
layout(location=3) in vec3 world;
layout(location=4) flat in int kind;
layout(location=5) in float far;
layout(location=0) out vec4 fragColor;

const int LAMP=1,LEAF=2,WOODS=3,SKY=4,SHORE=5,SAIL=6,HALO=7,HILL=8;

// ---- The sky ----
vec3 air(vec2 d) {
    float up=max(d.y,0.);
    vec3 day=mix(mix(vec3(.67,.87,.97),vec3(.34,.67,.94),smoothstep(0.,.13,up)),vec3(.085,.345,.790),smoothstep(.07,.44,up));
    float near=exp(-dot((d-LOW)*vec2(1.,1.7),(d-LOW)*vec2(1.,1.7))*5.5);
    vec3 low=mix(mix(mix(vec3(.93,.70,.62),vec3(1.,.80,.50),near),vec3(.80,.77,.72),smoothstep(.03,.17,up)),vec3(.27,.53,.66),smoothstep(.12,.42,up));
    vec3 dark=mix(vec3(.090,.155,.320),vec3(.014,.026,.085),smoothstep(0.,.40,up));
    return day*daytime()+low*evening()+dark*midnight();
}
vec3 heaven(vec2 d,float t) {
    vec3 c=air(d);
    float up=d.y,low=evening(),dark=midnight();
    if (dark>.01) {
        for (int i=0;i<3;i++) {
            float size=i==0?74.:i==1?46.:24.;
            vec2 at=d*size+float(i)*17.,cell=floor(at),q=fract(at)-.5;
            float h=hash(cell+3.),a=hash(cell+61.),b=hash(cell+97.);
            if (h>.72+.08*float(i)) {
                q-=(vec2(a,b)-.5)*.7;
                float r=dot(q,q)*(i==0?300.:170.)*(1.2+a);
                c+=dark*mix(vec3(.70,.82,1.),vec3(1.,.90,.76),step(.7,b))*exp(-r*2.)*(.45+.50*sin(t*(.7+1.9*a)+h*90.))*smoothstep(.02,.20,up);
            }
        }
        // The Milky Way stands above the sea.
        float w=(d.x-.34)*.80-(up-.2)*.60,band=exp(-w*w*60.),fine=noise(d*9.)*.5+noise(d*21.)*.3+noise(d*47.)*.2;
        c+=dark*vec3(.17,.20,.36)*band*fine*smoothstep(.0,.16,up)*1.1;
        vec2 m=d-MOON,s=abs(m);
        float r=dot(m,m);
        c+=dark*vec3(.45,.60,.95)*(exp(-r*120.)*.38+exp(-r*14.)*.10);
        c=mix(c,vec3(.97,.98,1.)*(.84+.16*hash(floor((m+.0265)/.0066)+3.)),dark*step(max(s.x,s.y),.0265));
    }
    if (low>.01) {
        vec2 m=d-LOW,s=abs(m);
        float r=dot(m,m);
        c+=low*(vec3(1.,.72,.36)*exp(-r*60.)*.55+vec3(1.,.86,.56)*exp(-r*420.)*.65);
        c=mix(c,vec3(1.35,1.25,1.),low*step(max(s.x,s.y),.029));
    }
    if (low+dark<.99) {
        vec2 m=d-NOON,s=abs(m);
        float r=dot(m,m);
        c+=daytime()*(vec3(1.,.92,.72)*exp(-r*42.)*.42+vec3(1.,.97,.86)*exp(-r*300.)*.6);
        c=mix(c,vec3(1.4,1.36,1.2),daytime()*step(max(s.x,s.y),.030));
    }
    // Two rows of clouds, the far one is smaller and goes slower. The picture is painted once, see title_cumulus.fsh.
    for (int i=0;i<2;i++) {
#ifdef BAY
        vec2 q=i==0?vec2(d.x/1.25-t*.0008+.78,(up-.004)/.150):vec2(d.x/1.7+t*.0013+.56,(up-.012)/.30);
#else
        vec2 q=i==0?vec2(d.x/1.15-t*.0008+.31,(up-.004)/.165):vec2(d.x/1.9+t*.0013+.12,(up-.012)/.33);
#endif
        if (q.y<0. || q.y>=1.) continue;
        q+=vec2(.0016,.0045)*vec2(sin(q.y*21.+t*.11),sin(q.x*47.+t*.13));
        vec4 cloud=texture(Clouds,q);
        cloud.rgb/=max(cloud.a,1e-3);
        vec3 day=mix(vec3(.50,.64,.84),vec3(1.02,1.005,.98),smoothstep(.05,.85,cloud.r))+vec3(.03,.05,.07)*cloud.b;
        float near=exp(-length((d-LOW)*vec2(1.,1.3))*2.6);
        vec3 eve=mix(mix(vec3(.47,.50,.60),vec3(.72,.56,.56),near),mix(vec3(1.,.70,.56),vec3(1.25,.86,.50),near),cloud.g);
        vec3 night=mix(vec3(.050,.080,.165),vec3(.30,.38,.56),cloud.r*.55);
        vec3 color=day*daytime()+eve*low+night*dark;
        color=mix(color,air(vec2(d.x,.01)),(i==0?.46:.10)+.30*smoothstep(.10,.0,up));
        vec2 sun=(d-NOON)*daytime()+(d-LOW)*low*1.4+vec2(9.)*dark;
        // A bright sun still comes through a thin cloud.
        c=mix(c,color,cloud.a*(i==0?.85:1.)*smoothstep(0.,.012,up)*(1.-.45*exp(-dot(sun,sun)*260.)));
    }
    // The show: a rainbow by day, falling stars at night.
    if (ModelViewMat[0].x>.5) {
        float r=length((d-vec2(.50,-.16))*vec2(1.,1.05)),k=(r-.455)/.034;
        if (k>0. && k<1.) {
            vec3 bow=clamp(abs(mod((1.-k)*.80*6.+vec3(0.,4.,2.),6.)-3.)-1.,0.,1.);
            c+=daytime()*bow*sin(k*3.14159)*.15*smoothstep(.0,.05,up)*smoothstep(.36,.12,up)*(.55+.45*sin(t*.09));
        }
        float n=floor(t/5.3),f=fract(t/5.3)*5.3;
        if (dark>.01 && f<.9) {
            vec2 from=vec2(hash(n)*1.1-.5,.20+.17*hash(n+5.)),way=normalize(vec2(hash(n+9.)<.5?-1.:1.,-.38)),q=d-from-way*f*.55;
            float back=-dot(q,way),side=abs(dot(q,vec2(-way.y,way.x)));
            c+=dark*vec3(.8,.9,1.)*exp(-side*side*4e5)*smoothstep(.17,0.,back)*step(0.,back)*sin(f/.9*3.14159);
        }
    }
    return c;
}

// ---- The sand ----
/** Pixels as on every block, but of the sand of this beach. */
vec3 grains(vec2 p,float far) {
    float close=exp(-far*.075),big=noise(p*.55)*.6+noise(p*1.7+7.)*.4;
    vec2 cell=floor(p*16.);
    float a=hash(cell),b=hash(floor(p*8.)+31.);
    vec3 c=mix(vec3(.895,.745,.525),vec3(.965,.845,.650),big);
    c*=1.+((a-.5)*.115+(b-.5)*.060)*close;
    // A few dark grains and pieces of shells.
    c=mix(c,a>.9985?vec3(.98,.93,.90):vec3(.62,.50,.36),step(.9965,a)*close*.75);
    return c;
}
/** Waves of sand that the wind has made. Its slope. */
float ripples(vec2 p) {
    vec2 q=p+.35*vec2(noise(p*.9),noise(p*.9+5.));
    float k=q.x*.55+q.y*1.0;
    return sin(k*17.+2.2*noise(p*1.3))*.5+.25*sin(k*31.+3.*noise(p*2.1+3.));
}
/** The steps of the player come from the forest and end where the player stands. Below 0 is deep, above 0 the rim. */
float steps(vec2 p) {
#ifdef BAY
    vec2 from=vec2(4.45,-2.45),way=vec2(.40,-.10)-from;
#else
    vec2 from=vec2(-5.8,-4.6),way=vec2(-.35,-.10)-from;
#endif
    float len=length(way);
    way/=len;
    vec2 r=p-from;
    float x=dot(r,way),y=dot(r,vec2(-way.y,way.x))-.16*sin(x*.9);
    if (x<0. || x>len || abs(y)>.5) return 0.;
    float n=floor(x/.36),side=mod(n,2.)<.5?1.:-1.;
    vec2 q=vec2(x-(n+.5)*.36,y-side*.13);
    float d=length(max(abs(q)-vec2(.085,.045),0.))-.03;
    return -smoothstep(.025,-.02,d)+.55*smoothstep(.055,.02,abs(d-.035));
}

// ---- The water ----
/** Small waves everywhere, as a height. */
float ripple(vec2 p,float t,float close) {
    float a=noise(p*vec2(.62,1.05)+vec2(t*.23,t*.34))*.50+noise(p*vec2(1.55,2.3)+vec2(-t*.41,t*.52))*.27;
    return close<=0.?a:a+(noise(p*vec2(3.6,5.1)+vec2(t*.71,t*.62))*.15+noise(p*vec2(8.3,10.7)+vec2(-t*1.1,t*.95))*.065)*close;
}
/** A net of light, which bent water throws on the ground. */
float net(vec2 p,float t) {
    vec2 q=p*1.55+.42*vec2(noise(p*1.7+t*.31),noise(p*1.7-t*.27+9.));
    float a=1.-abs(2.*noise(q*1.6+vec2(t*.37,-t*.21))-1.),b=1.-abs(2.*noise(q*2.1-vec2(t*.29,t*.33)+4.)-1.);
    return pow(a*b,3.2)*1.9;
}
/**
 * The sea at three places that are close together: here, a little further out, and a little along the coast. The first two have the same waves,
 * so these are found once. crests is where the two waves are.
 */
vec3 swells(float s,float q,float e,out vec2 crests) {
    float n=floor((s-BREAKS)/APART+beat()),m=floor((s+e-BREAKS)/APART+beat());
    vec3 sum=vec3(0.,0.,swell(s,q+e));
    for (int i=0;i<2;i++) {
        float own=n+float(i),f=front(own,q);
        crests[i]=f;
        float high=(.035+.200*exp(-pow((f-3.6)/2.1,2.)))*power(own)*smoothstep(-.2,1.4,f)*(.70+.60*noise(vec2(q*.22,own*7.3)));
        vec2 x=vec2(s,s+e)-f;
        sum.xy+=high*exp(-x*x*mix(vec2(.75),vec2(3.6),lessThan(x,vec2(0.))));
    }
    if (m!=n) sum.y=swell(s+e,q);
    return sum;
}
/** Foam is a net as well: thick at first, then holes grow in it. */
float lace(vec2 p,float full) {
    p+=.22*vec2(noise(p*2.3),noise(p*2.3+5.));
    float best=9.,second=9.;
    vec2 cell=floor(p);
    for (int j=-1;j<=1;j++) for (int i=-1;i<=1;i++) {
        vec2 c=cell+vec2(i,j),at=c+.15+.7*vec2(hash(c+.5),hash(c+7.5));
        float d=length(p-at);
        if (d<best) { second=best; best=d; } else second=min(second,d);
    }
    float wall=second-best;
    return smoothstep(full*1.05,full*.35,wall);
}

vec3 coastline(vec3 p,float t) {
    vec2 g=p.xz,place=gl_FragCoord.xy/TextureMat[0].zw;
    vec3 look=normalize(p+ModelOffset);
    float s=shore(g),q=along(g),close=smoothstep(26.,5.,far),free=light.r;
    // The two waves that are on the sand now, and what the ones before them have left.
    float n=floor(beat()),end=99.,foam=0.,wet=smoothstep(-.75,.1,s+.16*noise(vec2(q*1.1,3.)))*.8,film=0.;
    // Out in the sea nothing is left of the waves on the sand. What is less than what is there already is not asked for, here and below.
    if (s<7.) {
    float fringe=.085*(noise(vec2(q*6.5,n))-.5)+.045*(noise(vec2(q*17.,n+3.))-.5);
    for (int i=0;i<4;i++) {
        float own=n-float(i),age,top=BREAKS-climb(own,q),e;
        if (i<2) {
            age=clamp((beat()-own)*.5,0.,1.);
            e=BREAKS-(BREAKS-top)*sin(3.14159*pow(age,.58))+fringe;
            end=min(end,e);
            float back=s-e,fresh=1.-smoothstep(.30,1.,age);
            // The white edge, and the net of foam behind it. When the water goes back, the foam stays longer than the water.
            float rim=smoothstep(.0,.02,back)*exp(-back*mix(16.,9.,fresh))*(.55+.45*fresh);
            float body=exp(-back*mix(2.3,1.15,fresh))*mix(.15,.88,fresh);
            if (back>=0.) {
                foam=max(foam,rim*1.25);
                float most=min(body*1.5,1.)*.92;
                if (most>foam) foam=max(foam,lace(vec2(q*2.6+own*7.,(s-e*.72)*3.4),body*.95)*most);
            }
        }
        float when=(beat()-own)*.5;
        if (when>.30) {
            // Sand that has been under water dries slowly from above.
            float dry=clamp((when-.30)/1.75,0.,1.);
            wet=max(wet,smoothstep(top-.02,top+.05+.9*dry,s)*(1.-.75*dry));
            film=max(film,smoothstep(top,top+.12,s)*(1.-smoothstep(0.,.55,dry)));
            // The highest line of a wave stays as a thin trace of foam.
            float line=smoothstep(.030,.0,abs(s-top-.015-fringe))*.60*(1.-smoothstep(.0,.75,dry));
            if (line>foam && noise(vec2(q*9.,own))>=.42) foam=line;
        }
    }
    } else end=0.;
    bool sea=s>end;
    float sun=light.g*sunlight(ModelViewMat[1],ModelViewMat[2],ModelViewMat[3],p,vec3(0.,1.,0.),gl_FragCoord.xy);
    vec3 c;
    if (!sea) {
        float dune=smoothstep(.9,.2,wet)*exp(-far*.085),foot=0.;
        vec3 up=vec3(0.);
        if (dune>.002) {
            float h=ripples(g),dx=ripples(g+vec2(.012,0.))-h,dz=ripples(g+vec2(0.,.012))-h;
            up=vec3(-dx,0.,-dz)*.62*dune;
        }
#ifdef BAY
        if (g.y>-3.1 && g.x>-.2 && g.x<5. && g.y<.6) {
#else
        if (g.y>-5.6 && g.x<.3 && g.y<1.) {
#endif
            foot=steps(g)*(1.-wet);
            up+=vec3(steps(g-vec2(.02,0.))-steps(g+vec2(.02,0.)),0.,steps(g-vec2(0.,.02))-steps(g+vec2(0.,.02)))*.42*(1.-wet);
        }
        vec3 slope=normalize(vec3(sand(g-vec2(.2,0.),shore(g-vec2(.2,0.)))-sand(g+vec2(.2,0.),shore(g+vec2(.2,0.))),.4,sand(g-vec2(0.,.2),shore(g-vec2(0.,.2)))-sand(g+vec2(0.,.2),shore(g+vec2(0.,.2)))));
        vec3 nrm=normalize(slope+up);
        c=grains(g,far)*.86*mix(vec3(1.),vec3(.60,.565,.55),wet)*lit(nrm,free*(1.+.22*min(foot,0.)),sun,light.b);
        // Wet sand is a dark mirror. Where a wave has just been, it is a clear one.
        float flat_=pow(1.-max(-look.y,0.),3.2),shine=wet*(.05+.36*flat_)+film*(.10+.34*flat_);
        vec2 rough=(vec2(noise(g*13.),noise(g*13.+5.))-.5)*mix(.020,.004,film);
        vec3 seen=vec3(0.);
        for (int i=0;i<5;i++) seen+=textureLod(Mirror,place+rough+vec2(0.,(float(i)-2.)*mix(.0052,.0014,film)),0.).rgb;
        c=mix(c,seen*.2,min(shine,.62));
        c=mix(c,vec3(.98,.99,1.)*lit(vec3(0.,1.,0.),1.,sun,light.b)*.80,foam*.80);
#ifdef BAY
        c=joined(c,g);
#endif
        return c;
    }
    // The surface, from the large waves to the small ones.
    float e_=.07;
    vec2 crests;
    vec3 three=swells(s,q,e_,crests);
    float high=three.x,ps=three.y-high,pq=three.z-high;
    float ground=sand(g,s),depth=max(SEA+high,ground+.03)-ground;
#ifdef BAY
    vec2 slope=(vec2(shore(g+vec2(.1,0.))-s,shore(g+vec2(0.,.1))-s)*10.*ps+vec2(1.,0.)*pq)/e_;
#else
    vec2 slope=(vec2(.85,-.527)*ps+vec2(.53,-.85)*pq)/e_;
#endif
    float r0=ripple(g,t,close),rx=ripple(g+vec2(.05,0.),t,close)-r0,rz=ripple(g+vec2(0.,.05),t,close)-r0;
    float rough=mix(.10,1.,smoothstep(.0,.55,depth));
    slope+=vec2(rx,rz)/.05*.150*rough*mix(.55,1.,close)/(1.+max(far-25.,0.)*.035);
    vec3 nrm=normalize(vec3(-slope.x,1.,-slope.y));
    float steep=max(-dot(look,nrm),.02);
    // What lies on the ground: sand, darker reefs and weed further out, and the net of light above them.
    vec2 below=normalize(look.xz)*min(1.05,sqrt(1.-look.y*look.y)/max(-look.y,.05)*.62)*min(depth,2.)-slope*depth*.45,bed=g+below;
    float reef=s<=4.?0.:smoothstep(.54,.72,noise(bed*vec2(.15,.21)+3.)*.7+noise(bed*vec2(.5,.66))*.3)*smoothstep(4.,10.,s);
    vec3 floor_=mix(grains(bed,far*.6)*.74,vec3(.20,.30,.25),reef*.80);
    vec3 above=lit(vec3(0.,1.,0.),1.,sun,light.b);
    float woven=smoothstep(.03,.28,depth)*exp(-depth*.5)*close*(.95*daytime()+.40*evening()+.25*midnight());
    floor_*=above*(1.+(woven>.0005?net(bed,t)*woven:0.));
    vec3 through=exp(-depth*vec3(1.55,.200,.165)*1.35);
    // Turquoise above the sand, deep blue far away.
    float out_=smoothstep(7.,52.,s+5.*noise(g*.07)-2.5);
    vec3 day=mix(vec3(.030,.665,.690),vec3(.010,.255,.560),out_),low=mix(vec3(.080,.435,.450),vec3(.040,.215,.330),out_),dark=mix(vec3(.012,.120,.170),vec3(.006,.045,.110),out_);
    vec3 body=day*(.55+.50*sun)*daytime()+low*evening()+dark*midnight();
    c=floor_*through+body*(1.-exp(-depth*vec3(.95,1.05,1.15)));
    // The sun shines through a wave before it breaks.
    c+=(vec3(.05,.46,.42)*daytime()+vec3(.42,.34,.16)*evening()+vec3(.01,.07,.09)*midnight())*smoothstep(.05,.26,high)*(.35+.65*smoothstep(-.02,.12,-ps/e_*.3+.05));
    // The sky and everything on the beach, bent by the waves.
    vec2 bend=vec2(nrm.x,nrm.z*.8)*mix(.030,.085,close);
    vec3 seen=vec3(0.);
    for (int i=0;i<4;i++) seen+=textureLod(Mirror,clamp(place+bend+vec2(0.,(float(i)-1.5)*.0030),vec2(.002),vec2(.998)),0.).rgb;
    seen*=.25;
    float shine=.020+.62*pow(1.-min(steep*1.18,1.),4.6);
    c=c*(1.-shine)+seen*shine;
    // Points of light where a small wave turns to the sun.
    vec3 back=reflect(look,nrm);
    float glint=noise(g*vec2(7.,13.)+vec2(t*1.7,-t*1.3))*noise(g*vec2(11.,19.)-vec2(t*1.1,t*1.9)+7.);
    c+=vec3(1.,.98,.92)*daytime()*smoothstep(.50,.80,glint+.20*nrm.x)*(.35+.65*out_)*.85*smoothstep(75.,14.,far)*sun;
    vec2 toSun=back.xy/max(-back.z,.05)-LOW,toMoon=back.xy/max(-back.z,.05)-MOON;
    c+=vec3(1.30,.80,.38)*evening()*(exp(-toSun.x*toSun.x*70.-toSun.y*toSun.y*5.)*(.25+1.5*smoothstep(.22,.55,glint))+.12*exp(-toSun.x*toSun.x*9.));
    c+=vec3(.55,.70,1.)*midnight()*exp(-toMoon.x*toMoon.x*90.-toMoon.y*toMoon.y*6.)*(.12+1.1*smoothstep(.24,.55,glint));
    // Waves that break: a white roll with a torn end behind it.
    float roll=foam;
    float number=floor((s-BREAKS)/APART+beat());
    for (int i=0;i<2;i++) {
        float own=number+float(i),f=crests[i];
        // It is white only close to the sand. Further out it can only have a crest.
        if (f>6.6) continue;
        f+=.16*(noise(vec2(q*2.2,own))-.5);
        float x=s-f,breaks=smoothstep(-.25,.3,f);
        if (f<4.4 && breaks>0. && x>-.13) {
            breaks*=smoothstep(3.6,2.3,f+1.6*noise(vec2(q*.42,own*3.))-.8);
            float most=smoothstep(-.13,.0,x)*exp(-max(x,0.)*2.1)*breaks;
            if (most*1.1>roll) roll=max(roll,most*(.75+.35*noise(g*5.+t)));
            if (x>=0. && breaks*.85>roll) roll=max(roll,lace(vec2(q*2.1+own*5.,x*2.6),.95*exp(-max(x,0.)*.62)*breaks)*breaks*.85);
        }
        // Before it breaks, only its crest is white here and there.
        float top=smoothstep(.16,.0,abs(x-.03))*smoothstep(6.5,3.6,f)*.75;
        if (top>roll) roll=max(roll,smoothstep(.50,.78,noise(vec2(q*.8,own*4.)))*top);
    }
    // White crests far out, and old foam that swims between the waves.
    float out2=smoothstep(9.,16.,s)*.62*smoothstep(95.,30.,far),old=smoothstep(6.5,1.,s)*.42*close;
    if (out2>roll) roll=max(roll,smoothstep(.50,.66,noise(vec2(q*.55,s*2.3+t*.55))*noise(vec2(q*1.7+t*.2,s*.42+t*.40)))*out2);
    if (old>roll) {
        float full=.36*smoothstep(.45,.75,noise(g*.33+vec2(t*.03,0.)));
        roll=max(roll,lace(g*1.35+vec2(t*.05,t*.03),full)*old);
    }
    foam=clamp(max(foam,roll),0.,1.);
    vec3 white=vec3(.97,.99,1.)*lit(normalize(vec3(-slope.x*.8,1.,-slope.y*.8+.1)),1.,sun,light.b)*.80;
    c=mix(c,white,foam*.94);
    // At night the waves wake small lights in the water.
    if (midnight()>0.) c+=midnight()*vec3(.05,.62,.95)*(foam*.55+smoothstep(.10,.24,high)*.16+.55*step(.985,hash(floor(g*17.)))*smoothstep(3.,.2,s)*close*(.5+.5*sin(t*3.+hash(floor(g*17.)+2.)*90.)));
    return c;
}

#include <nova_visuals:calm.glsl>
void main() {
    vec2 across=dFdx(uv),down_=dFdy(uv);
    vec3 nrm=cross(dFdx(world),dFdy(world));
    float t=seconds();
    bool mirrored=TextureMat[0].y>.5;
    if (mirrored && (kind==SHORE || kind!=SKY && world.y<SEA-.02)) discard;
    if (kind==SKY) {
        fragColor=vec4(calmed(heaven((world.xy+ModelOffset.xy)/far,t)),1.);
        return;
    }
    if (kind==HALO) {
        float r=dot(uv,uv);
        if (r>=1.) discard;
        float soft=(1.-r)*(1.-r),on=evening()*.65+midnight();
        fragColor=vec4(tint.rgb*(soft*.34+.66*exp(-r*11.))*(.90+.07*sin(t*7.3+light.r*20.)*sin(t*3.1+light.r*9.))*tint.a*on,1.);
        return;
    }
    vec3 c;
    if (kind==SHORE) c=coastline(world,t);
    else {
        nrm=normalize(nrm);
        if (dot(nrm,world+ModelOffset)>0.) nrm=-nrm;
        vec4 texel=calm(Blocks,uv,across,down_);
        if (kind==WOODS || kind==HILL) texel=vec4(mix(vec3(.34),texel.rgb,step(.3,texel.a)),1.);
        if (texel.a<.3) discard;
        c=texel.rgb*tint.rgb*(kind==WOODS?1.55:kind==HILL?1.35:1.);
        // What turns away from the sun needs no shadow, and the water shows everything softly anyway.
        float sun=kind!=LEAF && dot(nrm,ModelViewMat[3].xyz)<=0.?0.:light.g*sunlight(ModelViewMat[1],ModelViewMat[2],ModelViewMat[3],world,nrm,gl_FragCoord.xy,mirrored?5:12,mirrored?9:32);
        if (kind==LEAF) {
            // Leaves are thin: the sun behind them makes them glow yellow and green.
            vec3 on=dot(nrm,SUN)>0.?nrm:-nrm;
            float through=dot(nrm,SUN)<0.?1.:0.,sheen=pow(max(dot(reflect(normalize(world+ModelOffset),nrm),SUN),0.),14.);
            vec3 front=c*lit(nrm,light.r,sun,light.b);
            vec3 glow=c*vec3(1.15,1.20,.42)*max(dot(on,SUN),.0)*mix(.10,1.,sun)*daytime()*.95+c*vec3(1.7,.85,.25)*evening()*max(-nrm.z,.25)*mix(.15,1.,sun)*.65;
            c=front+glow*mix(.35,1.,through)+vec3(.85,.95,.90)*sheen*.24*sun*daytime();
        } else if (kind==LAMP) {
            float on=evening()*.8+midnight();
            c=mix(c*lit(nrm,light.r,sun,0.),tint.rgb*1.25,on);
        } else if (kind==SAIL) {
            float through=.42*max(dot(-nrm,SUN),0.)*daytime();
            c=c*(lit(nrm,light.r,sun,light.b)+through+.10*daytime());
        } else c*=lit(nrm,light.r,sun,light.b);
        if (world.y<.35) {
            // The foot of everything in the water is wet, and the light of the waves plays on it.
            float s=shore(world.xz);
            if (s>.3) {
                c*=mix(.58,1.,smoothstep(SEA+.02,SEA+.20,world.y));
                c+=c*net(world.xy*1.3+world.z,t)*.5*smoothstep(.35,.0,world.y)*daytime();
            }
        }
    }
    // The air of the sea lies in front of everything that is far away.
    if (far>14.) {
        float mist=1.-exp((14.-far)*(kind==SHORE?.0052:.0085));
        c=mix(c,haze(),min(mist,.90));
    }
    fragColor=vec4(calmed(max(c,0.)),1.);
}