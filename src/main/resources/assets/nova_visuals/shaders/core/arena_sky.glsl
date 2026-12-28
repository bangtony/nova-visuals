/** The smoke of the burning world and the eclipse in it. The way is the one of the world. */
#ifdef TEST
vec3 horizon(vec3 d) { return vec3(.74,.79,.83); }
vec3 heaven(vec3 d) {
    d=normalize(d);
    vec3 c=mix(vec3(.80,.85,.88),vec3(.20,.37,.64),pow(clamp(d.y*1.5,0.,1.),.62));
    vec2 on=d.xz/(max(d.y,0.)+.22)*1.1+vec2(seconds()*.006,0.);
    if (d.y<=0.) return c;
    float a=cloud(on),k=smoothstep(.50,.78,a);
    return mix(c,mix(vec3(1.12,1.10,1.07),vec3(.74,.78,.84),smoothstep(.62,.95,a)),k*smoothstep(0.,.10,d.y)*.9);
}
#elif defined(STAGE)
vec3 horizon(vec3 d) { return vec3(.020,.014,.018); }
vec3 heaven(vec3 d) { return horizon(d); }
#elif defined(SHRINE)
vec3 horizon(vec3 d) {
    float side=dot(normalize(d.xz+1e-5),normalize(STAR.xz));
    return mix(vec3(.022,.056,.064),vec3(.110,.215,.235),pow(.5+.5*side,5.));
}
vec3 heaven(vec3 d) {
    float t=seconds();
    d=normalize(d);
    vec3 right=normalize(cross(vec3(0.,1.,0.),-STAR)),up=cross(-STAR,right);
    float ahead=dot(d,STAR);
    vec2 q=vec2(dot(d,right),dot(d,up))/max(ahead,.02);
    float r=ahead>.02?length(q)/DISC:90.;
    vec3 c=mix(horizon(d),vec3(.008,.024,.040),smoothstep(-.02,.50,d.y));
    c+=vec3(.30,.56,.60)*(exp(-max(r-1.,0.)*.55)*.40+exp(-r*.15)*.20);
    vec3 s=d*90.,cell=floor(s),off=fract(s)-.5;
    float own=hash(cell.xy+cell.z*17.3);
    c+=vec3(.75,.95,1.)*step(.965,own)*smoothstep(.20,.03,length(off))*(.45+.55*sin(t*(1.+own*2.)+own*700.))*smoothstep(.05,.30,d.y)*smoothstep(1.5,5.,r)*1.1;
    if (r<1.03) {
        vec2 m=q/DISC;
        float seas=smoothstep(.44,.66,cloud(m*1.15+vec2(9.7,3.1))),pits=noise(m*9.+2.)*.10+noise(m*21.)*.06;
        c=mix(vec3(1.10,1.17,1.06)*(1.-.34*seas-pits)*mix(1.,.82,dot(m,m)),c,smoothstep(.985,1.012,r));
    }
    // Mist hangs between two rows of hills.
    float w=atan(d.x,-d.z);
    for (int i=0;i<2;i++) {
        float k=float(i);
        // Above the highest hill that could be here.
        if (d.y>.160-.062*k) continue;
        float ridge=.075-.030*k+(.080-.030*k)*(cloud(vec2(w*(2.4+1.7*k)+k*9.1+4.,k*5.+2.))-.45)*2.;
        vec3 stone=mix(vec3(.050,.110,.125),vec3(.018,.046,.054),k);
        stone=mix(stone,horizon(d),smoothstep(ridge,ridge-.075,d.y)*.75);
        c=mix(c,stone,smoothstep(ridge+.0014,ridge-.0014,d.y));
    }
    return c;
}
#elif defined(LAKE)
vec3 horizon(vec3 d) {
    float side=dot(normalize(d.xz+1e-5),normalize(STAR.xz));
    return mix(vec3(.205,.110,.205),vec3(.86,.360,.190),pow(.5+.5*side,3.5));
}
vec3 heaven(vec3 d) {
    float t=seconds();
    d=normalize(d);
    vec3 right=normalize(cross(vec3(0.,1.,0.),-STAR)),up=cross(-STAR,right);
    float ahead=dot(d,STAR);
    vec2 q=vec2(dot(d,right),dot(d,up))/max(ahead,.02);
    float r=ahead>.02?length(q)/DISC:90.,high=max(d.y,0.);
    vec3 c=mix(horizon(d),vec3(.255,.100,.225),smoothstep(0.,.24,high));
    c=mix(c,vec3(.040,.028,.105),smoothstep(.13,.60,high));
    c+=vec3(1.,.46,.17)*exp(-r*.40)*.60+vec3(.60,.20,.12)*exp(-r*.13)*.32;
    // The first stars.
    vec3 s=d*88.,cell=floor(s),off=fract(s)-.5;
    float own=hash(cell.xy+cell.z*17.3);
    c+=vec3(1.,.90,.95)*step(.972,own)*smoothstep(.19,.03,length(off))*(.45+.55*sin(t*(1.+own*2.)+own*700.))*smoothstep(.22,.50,d.y);
    // The sun behind thin stripes of clouds, which glow from below.
    if (r<1.03) {
        float line=smoothstep(.35,.65,sin(q.y/DISC*13.+.6*sin(q.x/DISC*2.))*.5+.5)*smoothstep(.15,-.75,q.y/DISC);
        c=mix(mix(vec3(1.65,1.02,.52),vec3(1.40,.55,.24),smoothstep(.9,-.9,q.y/DISC))*(1.-.40*line),c,smoothstep(.985,1.012,r));
    }
    float w=atan(d.x,-d.z);
    vec2 on=vec2(w*2.6+t*.006,d.y*13.);
    if (d.y>.06 && d.y<.62) {
        float a=cloud(on+3.),k=smoothstep(.50,.80,a)*smoothstep(.06,.15,d.y)*smoothstep(.62,.25,d.y),edge=smoothstep(.46,.58,a)*smoothstep(.74,.58,a);
        c=mix(c,vec3(.30,.105,.185)+vec3(.85,.34,.16)*exp(-r*.16)*.75,k*.62);
        c+=vec3(1.,.42,.22)*edge*k*(.20+.75*exp(-r*.14));
    }
    // A mountain with snow, and hills in front of it. Above the highest one nothing more comes.
    if (d.y>.181) return c;
    float peak=w-.40,slope=.205-.52*pow(abs(peak),.86)-.010*noise(vec2(w*60.,1.));
    slope=min(slope,.172-.006*sin(peak*70.));
    if (d.y<slope+.002) {
        float snow=smoothstep(.108+.022*noise(vec2(w*38.,3.)),.128+.030*noise(vec2(w*46.,7.)),d.y),lit_=smoothstep(.05,-.05,peak+.03*noise(vec2(w*30.,d.y*40.)));
        vec3 stone=mix(vec3(.175,.090,.190),vec3(.300,.140,.200),lit_);
        stone=mix(stone,mix(vec3(.52,.34,.50),vec3(1.05,.62,.52),lit_),snow);
        stone=mix(stone,horizon(d),smoothstep(.10,-.01,d.y)*.80);
        c=mix(c,stone,smoothstep(slope+.0014,slope-.0014,d.y));
    }
    for (int i=0;i<2;i++) {
        float k=float(i);
        if (d.y>.099-.034*k) continue;
        float ridge=.040-.014*k+(.055-.020*k)*(cloud(vec2(w*(2.6+1.9*k)+k*13.7,k*5.+1.))-.45)*2.-.018*exp(-pow((w+.12)*5.,2.));
        vec3 stone=mix(vec3(.260,.120,.200),vec3(.105,.052,.110),k);
        stone=mix(stone,horizon(d),smoothstep(ridge,ridge-.05,d.y)*.70);
        c=mix(c,stone,smoothstep(ridge+.0012,ridge-.0012,d.y));
    }
    return c;
}
#elif defined(DOJO)
vec3 horizon(vec3 d) {
    float side=dot(normalize(d.xz+1e-5),normalize(STAR.xz));
    return mix(vec3(.040,.066,.140),vec3(.165,.245,.420),pow(.5+.5*side,4.));
}
vec3 heaven(vec3 d) {
    float t=seconds();
    d=normalize(d);
    vec3 right=normalize(cross(vec3(0.,1.,0.),-STAR)),up=cross(-STAR,right);
    float ahead=dot(d,STAR);
    vec2 q=vec2(dot(d,right),dot(d,up))/max(ahead,.02);
    float r=ahead>.02?length(q)/DISC:90.;
    vec3 c=mix(horizon(d),vec3(.010,.018,.052),smoothstep(-.02,.55,d.y));
    c+=vec3(.36,.50,.80)*(exp(-max(r-1.,0.)*.62)*.42+exp(-r*.16)*.17);
    // Stars of every size, and a band of them.
    vec3 s=d*95.,cell=floor(s);
    float own=hash(cell.xy+cell.z*17.3),band=exp(-pow((d.x*.55+d.y-.42)*4.,2.));
    vec3 off=fract(s)-.5;
    c+=mix(vec3(.72,.84,1.),vec3(1.,.88,.80),hash(cell.yz+3.))*step(.962-.03*band,own)*smoothstep(.20,.03,length(off))*(.45+.55*sin(t*(1.+own*2.)+own*700.))*smoothstep(.05,.30,d.y)*smoothstep(1.5,5.,r)*1.2;
    if (d.y>.1 && band>.001) c+=vec3(.10,.11,.20)*band*cloud(d.xy*7.+3.)*smoothstep(.1,.4,d.y);
    if (r<1.03) {
        // The seas of the moon.
        vec2 m=q/DISC;
        float seas=smoothstep(.44,.66,cloud(m*1.25+vec2(4.1,1.7))),pits=noise(m*9.+2.)*.10+noise(m*21.)*.06;
        vec3 face=vec3(1.18,1.14,1.02)*(1.-.36*seas-pits)*mix(1.,.82,dot(m,m));
        c=mix(face,c,smoothstep(.985,1.012,r));
    }
    // Thin clouds go by, and the moon shines through their edges.
    float veil=d.y<=.02 || d.y>=.42?0.:smoothstep(.46,.80,cloud(vec2(atan(d.x,-d.z)*3.2+t*.008,d.y*15.)))*smoothstep(.02,.10,d.y)*smoothstep(.42,.16,d.y);
    c=mix(c,vec3(.075,.110,.205)+vec3(.62,.72,.92)*exp(-r*.42)*.72,veil*.66);
    // Three rows of mountains with mist between them.
    float w=atan(d.x,-d.z);
    for (int i=0;i<3;i++) {
        float k=float(i);
        // Above the highest mountain that could be here.
        if (d.y>.109-.030*k) continue;
        float low=.052-.017*k,ridge=low+(.050-.012*k)*(cloud(vec2(w*(2.1+1.5*k)+k*13.7,k*5.))-.42)*2.-.030*exp(-w*w*16.)*(1.-.3*k);
        vec3 stone=mix(vec3(.095,.150,.275),vec3(.020,.034,.075),(k+1.)/3.);
        stone=mix(stone,horizon(d)*.92,smoothstep(ridge,ridge-.055,d.y)*.72);
        c=mix(c,stone,smoothstep(ridge+.0012,ridge-.0012,d.y));
    }
    return c;
}
#else
vec3 horizon(vec3 d) {
    float side=dot(normalize(d.xz+1e-5),normalize(STAR.xz));
    return mix(vec3(.185,.048,.034),vec3(.56,.190,.066),pow(.5+.5*side,3.));
}
vec3 heaven(vec3 d) {
    float t=seconds(),high=max(d.y,0.);
    d=normalize(d);
    vec3 right=normalize(cross(vec3(0.,1.,0.),-STAR)),up=cross(-STAR,right);
    float ahead=dot(d,STAR);
    vec2 q=vec2(dot(d,right),dot(d,up))/max(ahead,.02);
    float r=ahead>.02?length(q)/DISC:90.,near=exp(-r*.20);
    vec3 c=mix(horizon(d),vec3(.034,.016,.034),smoothstep(-.02,.62,d.y));
    c+=vec3(.95,.33,.09)*exp(-r*.34)*.52+vec3(.62,.13,.05)*exp(-r*.11)*.22;
    // Two layers of smoke. What is in front of the corona glows at its edges.
    vec2 on=d.xz/(max(d.y,0.)+.16);
    float a=cloud(on*.62+vec2(t*.010,t*.004)),b=cloud(on*1.35-vec2(t*.017,-t*.006)+11.);
    float smoke=smoothstep(.40,.78,a)*.85+smoothstep(.46,.82,b)*.45,edge=smoothstep(.30,.50,a)*smoothstep(.70,.48,a);
    // Around the disc it is clear.
    smoke*=smoothstep(1.4,4.6,r);
    c=mix(c,mix(vec3(.040,.017,.024),vec3(.32,.085,.036),near*1.2+.16*smoothstep(.35,0.,high)),min(smoke,1.)*.86);
    c+=vec3(1.,.40,.13)*edge*(near*.62+.035)*smoothstep(1.2,3.2,r);
    if (r<16.) {
        float w=atan(q.y,q.x);
        // Rays of the corona: broad ones at the equator, fine ones between them. They hardly move.
        vec2 e=vec2(cos(w),sin(w));
        float broad=pow(noise(e*1.7+3.1),1.5),fine=noise(e*7.+vec2(t*.020,-t*.016)),hair=noise(e*23.+vec2(-t*.03,t*.02));
        float reach=.42+1.75*broad*(.55+.75*fine),out_=max(r-1.,0.);
        float corona=exp(-out_/(reach*.42))*(.62+.55*fine+.25*hair)+exp(-out_*5.5)*1.5;
        float face=smoothstep(.985,1.012,r);
        c=mix(vec3(.006,.003,.006),c,face);
        c+=mix(vec3(1.,.60,.27),vec3(1.,.95,.86),exp(-out_*2.4))*corona*face*1.35;
        // Red flames stand at the edge of the disc.
        float tongue=pow(noise(e*9.+5.),4.)*.16;
        c+=vec3(1.,.16,.13)*smoothstep(tongue,tongue*.3,out_)*step(.02,tongue)*face*1.2;
        // The last bead of the sun.
        vec2 bead=q/DISC-vec2(-.672,.742);
        float k=dot(bead,bead);
        c+=vec3(1.,.97,.90)*(exp(-k*150.)*4.+exp(-k*16.)*.95+exp(-k*3.2)*.26);
    }
    // Only a few stars come through.
    vec2 cell=floor(d.xy*vec2(150.,150.)+d.z*40.);
    float own=hash(cell);
    c+=vec3(1.,.86,.78)*step(.9965,own)*smoothstep(.22,.55,d.y)*(1.-min(smoke*1.4,1.))*(.35+.3*sin(t*(1.+own*3.)+own*900.));
    return c;
}
#endif
