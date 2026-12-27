/** The smoke of the burning world and the eclipse in it. The way is the one of the world. */
#ifdef TEST
vec3 horizon(vec3 d) { return vec3(.74,.79,.83); }
vec3 heaven(vec3 d) {
    d=normalize(d);
    vec3 c=mix(vec3(.80,.85,.88),vec3(.20,.37,.64),pow(clamp(d.y*1.5,0.,1.),.62));
    vec2 on=d.xz/(max(d.y,0.)+.22)*1.1+vec2(seconds()*.006,0.);
    float a=cloud(on),k=smoothstep(.50,.78,a);
    return mix(c,mix(vec3(1.12,1.10,1.07),vec3(.74,.78,.84),smoothstep(.62,.95,a)),k*smoothstep(0.,.10,d.y)*.9);
}
#elif defined(STAGE)
vec3 horizon(vec3 d) { return vec3(.020,.014,.018); }
vec3 heaven(vec3 d) { return horizon(d); }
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
    c+=vec3(.10,.11,.20)*band*cloud(d.xy*7.+3.)*smoothstep(.1,.4,d.y);
    if (r<1.03) {
        // The seas of the moon.
        vec2 m=q/DISC;
        float seas=smoothstep(.44,.66,cloud(m*1.25+vec2(4.1,1.7))),pits=noise(m*9.+2.)*.10+noise(m*21.)*.06;
        vec3 face=vec3(1.18,1.14,1.02)*(1.-.36*seas-pits)*mix(1.,.82,dot(m,m));
        c=mix(face,c,smoothstep(.985,1.012,r));
    }
    // Thin clouds go by, and the moon shines through their edges.
    float veil=smoothstep(.46,.80,cloud(vec2(atan(d.x,-d.z)*3.2+t*.008,d.y*15.)))*smoothstep(.02,.10,d.y)*smoothstep(.42,.16,d.y);
    c=mix(c,vec3(.075,.110,.205)+vec3(.62,.72,.92)*exp(-r*.42)*.72,veil*.66);
    // Three rows of mountains with mist between them.
    float w=atan(d.x,-d.z);
    for (int i=0;i<3;i++) {
        float k=float(i),low=.052-.017*k,ridge=low+(.050-.012*k)*(cloud(vec2(w*(2.1+1.5*k)+k*13.7,k*5.))-.42)*2.-.030*exp(-w*w*16.)*(1.-.3*k);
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
