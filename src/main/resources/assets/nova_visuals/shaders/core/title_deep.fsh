#version 330
#extension GL_ARB_separate_shader_objects : require
// Paints the galaxy above the small planet once, strip by strip. On the left two thirds is the galaxy as one sees it from above, on the
// right third the clouds of the sky, lying on their side. Alpha is how much of what is behind is hidden.
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;
float hash(vec3 p) {
    p=fract(p*vec3(.1031,.1030,.0973));
    p+=dot(p,p.yxz+33.33);
    return fract((p.x+p.y)*p.z);
}
float noise(vec3 p) {
    vec3 i=floor(p),f=p-i;
    f=f*f*f*(f*(f*6.-15.)+10.);
    return mix(mix(mix(hash(i),hash(i+vec3(1.,0.,0.)),f.x),mix(hash(i+vec3(0.,1.,0.)),hash(i+vec3(1.,1.,0.)),f.x),f.y),
            mix(mix(hash(i+vec3(0.,0.,1.)),hash(i+vec3(1.,0.,1.)),f.x),mix(hash(i+vec3(0.,1.,1.)),hash(i+vec3(1.)),f.x),f.y),f.z);
}
/** Every step is turned, so that no lines along the axes stay. */
const mat3 TURN=mat3(.00,.80,.60,-.80,.36,-.48,-.60,-.48,.64);
float cloud(vec3 p,int fine) {
    float sum=0.,a=.5;
    for (int i=0;i<fine;i++) {
        sum+=a*noise(p);
        p=TURN*p*2.03+vec3(7.1,3.7,5.3);
        a*=.5;
    }
    return sum/(1.-a*2.);
}
float threads(vec3 p,int fine) {
    float sum=0.,a=.5;
    for (int i=0;i<fine;i++) {
        sum+=a*(1.-abs(2.*noise(p)-1.));
        p=TURN*p*2.07+vec3(3.1,9.7,1.3);
        a*=.5;
    }
    return sum/(1.-a*2.);
}
mat2 turn(float a) { return mat2(cos(a),sin(a),-sin(a),cos(a)); }
/** How far a place is from the middle of an arm, 0 on it and 1 between two of them. */
float beside(vec2 q) { return acos(clamp(abs(q.x),0.,1.))/1.5708; }
/** Round soft lights, each anywhere in its own place, small and large ones. */
float lights(vec2 p,float seed,float share) {
    vec2 i=floor(p-.5);
    float sum=0.;
    for (int k=0;k<4;k++) {
        vec2 c=i+vec2(float(k&1),float(k>>1));
        float own=hash(vec3(c,seed));
        if (own>share) continue;
        vec2 d=p-c-vec2(hash(vec3(c,seed+1.)),hash(vec3(c,seed+2.)));
        float s=.10+.30*pow(hash(vec3(c,seed+3.)),2.),q=dot(d,d)/(s*s);
        sum+=(exp(-q*1.4)+.18/(1.+q))*max(0.,1.-dot(d,d)*4.)*(.35+.65*hash(vec3(c,seed+4.)));
    }
    return sum;
}
vec4 galaxy(vec2 p) {
    float r=length(p);
    if (r>=1.) return vec4(0.);
    // The clouds are not drawn along the arms: they lie in the disc as they are, and only bend the arms a little.
    float l=log(max(r,.02)),big=cloud(vec3(p*2.4,3.),4),mid=cloud(vec3(p*7.,11.),5),fine=cloud(vec3(p*21.,17.),6);
    float bend=(big-.5)*.45+(mid-.5)*.35,edge=smoothstep(1.,.50,r),out_=smoothstep(.05,.20,r);
    vec2 q=turn(l*3.4+bend)*p/max(r,1e-4),k=turn(-.40)*q,w=turn(.95+.9*(big-.5))*q;
    float a=beside(q),b=beside(w),disc=exp(-r*1.95)*edge;
    float arm=out_*(exp(-a*a*8.5)+.46*exp(-b*b*15.)*smoothstep(.26,.55,r));
    float clump=smoothstep(.22,.78,mid)*(.45+1.15*fine);
    vec3 old=mix(vec3(1.,.79,.54),vec3(.66,.60,.86),smoothstep(.05,.60,r)),young=mix(vec3(.93,.84,.94),mix(vec3(.38,.60,1.),vec3(.72,.42,1.),smoothstep(.36,.62,cloud(vec3(p*1.7,41.),3))),smoothstep(.14,.46,r));
    vec3 c=old*disc*.46*(.70+.6*fine)+young*disc*arm*(.42+1.75*clump)*mix(.55,1.,smoothstep(.16,.42,r));
    // Dust: thin threads with many branches, on the inner side of the arms.
    float d=beside(k),web=threads(vec3(p*8.+(big-.5)*1.6,23.),6),hair=threads(vec3(p*20.+(mid-.5)*1.5,29.),5);
    float lane=exp(-d*d*8.)*(.30+.70*hair)*smoothstep(.60,.90,web+.24*(hair-.5))+.50*smoothstep(.70,.92,web*.62+hair*.40)*(.35+arm);
    lane=clamp(lane,0.,1.)*smoothstep(.06,.17,r)*edge;
    c*=mix(vec3(1.),vec3(.30,.20,.17),lane*.90);
    // Heaps of young stars, and red clouds where new ones are born.
    float place=arm*disc*smoothstep(.14,.30,r);
    c+=vec3(.66,.80,1.)*(lights(p*62.,3.,.55)+.6*lights(p*120.,13.,.6))*place*1.75*(1.-.8*lane)*smoothstep(.35,.65,mid);
    c+=vec3(1.,.30,.46)*lights(p*48.,33.,.24)*place*2.3*(1.-.5*lane);
    // The middle: a warm ball that fades slowly.
    float core=exp(-r*r*900.)*.85+exp(-r*16.)*.78+exp(-r*5.5)*.36;
    c+=mix(vec3(1.,.72,.44),vec3(1.,.90,.72),exp(-r*13.))*core*(1.-.50*lane);
    return vec4(c,clamp(disc*(.35+arm*.6)*1.3+lane*disc*1.3+exp(-r*r*60.),0.,.9));
}
vec4 heaven(vec2 d) {
    vec2 w=vec2(cloud(vec3(d*1.1+5.,2.4),5),cloud(vec3(d*1.1+9.,8.4),5))-.5;
    vec2 k=turn(.34)*(d-vec2(-.10,.10)+w*.30);
    float band=exp(-k.y*k.y*13.),gas=cloud(vec3(d*2.7+w*.9,4.),6),dark=smoothstep(.56,.86,threads(vec3(d*2.1+w*1.1,12.),6))*band;
    vec3 c=vec3(.0090,.0100,.032)+vec3(.009,.014,.040)*smoothstep(-.4,.5,d.y);
    c+=mix(vec3(.10,.115,.29),vec3(.19,.12,.32),smoothstep(-.5,.5,d.x+w.x))*band*smoothstep(.25,.85,gas)*.55;
    c+=vec3(.02,.12,.15)*smoothstep(.52,.80,cloud(vec3(d*1.7+w*1.4,21.4),6))*.42;
#ifdef CAMP
    c=c*vec3(.80,1.05,1.05)+vec3(0.,.004,.008);
#elif defined(MIRAGE)
    c=c*vec3(1.60,.86,1.55)+vec3(.012,.003,.026);
#endif
    return vec4(c*(1.-.55*dark),1.);
}void main() {
    if (texCoord.x<2./3.) fragColor=galaxy(vec2(texCoord.x*3.-1.,texCoord.y*2.-1.));
    else fragColor=heaven(vec2((texCoord.y-.5)*2.4,(texCoord.x*3.-2.)*1.1-.50));
}