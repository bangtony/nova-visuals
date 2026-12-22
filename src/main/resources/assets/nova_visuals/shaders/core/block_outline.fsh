#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location=0) in vec2 uv;
layout(location=1) in vec4 tint;
layout(location=2) flat in float phase;
layout(location=3) flat in int mode;
layout(location=0) out vec4 fragColor;

const float PI=3.14159265;
float hash(vec2 p) {
    vec3 h=fract(p.xyx*vec3(.1031,.1030,.0973));
    h+=dot(h,h.yzx+33.33);
    return fract((h.x+h.y)*h.z);
}
float noise(vec2 p) {
    vec2 i=floor(p), f=fract(p);
    f=f*f*(3.-2.*f);
    return mix(mix(hash(i),hash(i+vec2(1,0)),f.x),
               mix(hash(i+vec2(0,1)),hash(i+1.),f.x),f.y);
}
float clouds(vec2 p) {
    float s=0.,w=.53;
    for(int i=0;i<5;i++) {
        s+=noise(p)*w;
        p=mat2(1.65,1.21,-1.21,1.65)*p+7.;
        w*=.5;
    }
    return s;
}
float starField(vec2 p,float scale,float t,float aa) {
    vec2 q=p*scale;
    vec2 cell=floor(q);
    float seed=hash(cell);
    vec2 d=abs(fract(q)-.25-.5*vec2(hash(cell+21.),hash(cell+89.)));
    float r=length(d);
    float pixel=aa*scale;
    float pulse=.64+.36*sin(t+seed*38.);
    float size=mix(.031,.08,seed*seed)*(.75+.5*pulse);
    float core=1.-smoothstep(0.,size+pixel,r);
    float rays=(1.-smoothstep(0.,.24,r))*(1.-smoothstep(0.,.019+pixel,min(d.x,d.y)));
    return pulse*(core+(.8*rays+.44*exp(-14.*r))*smoothstep(.55,.96,seed))*smoothstep(.16,.53,seed);
}
float lightning(float y, float t) {
    vec2 drift=vec2(cos(t),sin(t));
    float offset=0., amp=.26;
    for(int i=0;i<5;i++) {
        float s=y+drift.x;
        vec2 n=vec2(floor(s),8.+drift.y);
        offset+=amp*(mix(noise(n),noise(n+vec2(1,0)),fract(s))-.5);
        y=y*2.17+13.;
        drift=drift.yx*vec2(1.,-1.);
        amp*=.47;
    }
    return offset;
}
float boltDistance(float x,float aa) {
    // Measure across the stroke, even where it runs almost horizontally.
    float gradient=length(vec2(dFdx(x),dFdy(x)));
    return abs(x)*aa/max(aa,gradient);
}
void main() {
    float aa=max(.0008,max(fwidth(uv.x),fwidth(uv.y)));
    vec2 p=uv-.5;
    vec3 base=tint.rgb, col=base;
    float a=.188;
    float t=phase;
    if (mode==1) {
        vec2 drift=.027*vec2(cos(t),sin(t));
        float stars=starField(uv+drift,6.,5.*t,aa)+.72*starField(uv-drift,12.,7.*t,aa);
        col=mix(base*.54,mix(base,vec3(1),.85),smoothstep(.015,.65,stars));
        a=.19+1.33*stars;
    } else if (mode==2) {
        vec2 q=p*5.;
        for(int i=1;i<=3;i++) {
            float k=float(i);
            q+=.83/k*sin(q.yx*k+vec2(t*2.,-t*3.)+k);
        }
        float field=sin(q.x+t*2.)+cos(1.5*q.y-3.*t)+sin(1.8*length(q)-4.*t);
        float d=abs(field);
        float arc=exp(-5.*d)+.8*exp(-24.*d);
        col=mix(base*(.67+.27*sin(field)),vec3(1),min(.87,arc*.54));
        a=.22+.3*exp(-1.5*d)+.5*arc;
    } else if (mode==3) {
        vec2 drift=vec2(cos(t),sin(t));
        vec2 q=p*3.;
        float dust=clouds(q+drift*.58);
        float gas=clouds(q+vec2(2.2*dust,-1.6*dust)-drift*.46);
        float band=exp(-3.6*abs(p.y-.49*p.x+.55*(dust-.5)));
        float light=band*(.32+1.22*gas)+.34*dust;
        float stars=starField(uv,14.,6.*t,aa);
        col=mix(base*.27,base,smoothstep(.22,.88,light));
        col=mix(col,vec3(1),clamp((light-.8)*1.23+stars,0.,.89));
        a=.25+.49*light+.75*stars;
    } else if (mode==4) {
        // Tensioned radial strands and curved silk between adjacent spokes.
        p-=.028*vec2(sin(t),cos(t));
        float r=length(p), angle=atan(p.y,p.x+.00001);
        float sector=(angle+.06*sin(3.*angle+t)+.18*r)*6./PI;
        float f=fract(sector);
        float spoke=min(f,1.-f)*r*PI/6.;
        float wave=r*(1.+.29*f*(1.-f))+.006*sin(4.*angle-3.*t);
        float ring=abs(fract(wave*9.+.5)-.5)/9.;
        float d=min(spoke,ring);
        float strand=1.-smoothstep(.001,.004+aa*.8,d);
        float shine=pow(.5+.5*cos(23.*wave-4.*t),8.);
        col=mix(base,vec3(1),strand*(.28+.58*shine));
        a=.11+.19*exp(-67.*d)+strand*(.56+.25*shine);
    } else if (mode==5) {
        // Expanding wave fronts with a trailing, refracted rim.
        vec2 q=p+.038*vec2(sin(2.*t),cos(2.*t));
        float r=length(q);
        float wave=r*30.-6.*t+.36*sin(q.x*10.+3.*t)*cos(q.y*12.-4.*t);
        float edge=.5+.5*cos(wave);
        float ripple=pow(edge,14.)+.24*pow(.5+.5*cos(wave-1.12),9.);
        float glint=.58+.42*cos(atan(q.y,q.x+.0001)*3.+3.*t);
        col=mix(base*(.54+.44*edge),vec3(1),ripple*(.28+.61*glint));
        a=.13+.17*edge+ripple*(.28+.36*glint);
    } else if (mode==6) {
        // A staggered hex lattice. The wave lights each cell as a unit.
        vec2 scale=vec2(1.,1.73205);
        vec2 q=p*6.;
        vec2 h1=mod(q+.5*scale,scale)-.5*scale;
        vec2 h2=mod(q,scale)-.5*scale;
        vec2 h=dot(h1,h1)<dot(h2,h2)?h1:h2;
        vec2 cell=q-h;
        float d=.5-max(abs(h.x),dot(abs(h),vec2(.5,.8660254)));
        float wire=1.-smoothstep(.01,.031+aa*4.,d);
        float flux=pow(.5+.5*cos(1.62*cell.x+.86*cell.y-4.*t),4.);
        float core=exp(-70.*dot(h,h))*flux;
        col=mix(base*(.55+.44*flux),vec3(1),wire*(.28+.57*flux)+core*.75);
        a=.13+.36*flux+.43*wire+.32*core;
    } else if (mode==7) {
        // Two luminous curtains, each with its own height and fine rays.
        float glow=0., rim=0.;
        for(int i=0;i<2;i++) {
            float k=float(i),x=p.x+.13*p.y+.09*sin(p.y*3.+2.*t)+k*2.;
            float foot=-.26+.28*k+.13*sin(6.*x+2.*t)+.046*sin(16.*x-3.*t);
            float y=p.y-foot;
            float rays=.4+.6*noise(vec2(43.*x+3.*sin(t),k+2.*cos(t)));
            float envelope=.7+.3*cos(x*8.-3.*t);
            glow+=rays*envelope*smoothstep(-.045,0.,y)*exp(-max(y,0.)*4.8);
            rim+=envelope*exp(-abs(y)*38.);
        }
        vec3 upper=mix(base,base.gbr,.37);
        col=mix(mix(upper,base,clamp(glow,0.,1.)),vec3(1),min(.85,.64*rim+.27*glow));
        a=.13+.89*glow+.42*rim;
    } else if (mode==8) {
        float y=1.-uv.y;
        float path=.14-.28*y+lightning(y*5.,t*5.);
        float dx=p.x-path;
        float fork=dx-.54*max(0.,y-.31)-lightning(y*7.,4.*t)*smoothstep(.31,.58,y);
        float fork2=dx+.68*max(0.,y-.57)+lightning(y*9.,5.*t)*smoothstep(.57,.8,y);
        float d=min(boltDistance(dx,aa),min(boltDistance(fork,aa),boltDistance(fork2,aa))*1.65);
        float flash=.72+.28*sin(14.*t+1.7*sin(9.*t));
        float arc=1.-smoothstep(.002,.009+aa,d);
        float bloom=exp(-23.*min(abs(dx),min(abs(fork),abs(fork2))*1.65));
        col=mix(base,vec3(1),min(.98,arc*.9+.32*bloom));
        a=.14+.74*arc+.57*bloom*flash;
    } else if (mode==9) {
        // Independent, looping streams of tiny three-by-five glyphs.
        vec2 q=uv*vec2(9.,6.);
        float column=floor(q.x);
        float seed=hash(vec2(column,9.));
        float travel=t/(2.*PI)*(2.+floor(seed*4.));
        float tail=fract(q.y/6.+seed+travel);
        vec2 cell=floor(q);
        vec2 pixel=fract(q)*vec2(4.,6.);
        vec2 sub=floor(pixel);
        float glyph=hash(cell+floor(tail*2.));
        float ink=step(.55,hash(cell*7.+sub+floor(tail*2.)));
        if (sub.x==floor(glyph*3.) || sub.y==floor(5.*fract(glyph*9.))) ink=1.;
        ink*=step(sub.x,2.)*step(sub.y,4.);
        vec2 edge=abs(fract(pixel)-.5);
        ink*=1.-smoothstep(.27,.44+min(.4,aa*25.),max(edge.x,edge.y));
        float fade=exp(-3.8*tail);
        col=mix(base,vec3(1),.92*exp(-14.*tail));
        a=.10+.14*fade+ink*(.15+1.14*fade);
    }
    fragColor=vec4(col,min(.98,min(a,.98)*tint.a*1.5));
}
