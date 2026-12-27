/**
 * The gas of the disc at a place, seen from above: its light and how much it hides. smoke.png holds two pictures of it, unrolled.
 * The inner gas goes around faster. So that it never winds up endlessly, the two pictures take turns, each time from another side.
 */
vec4 gas(vec2 at,vec2 dx,vec2 dy,vec2 d,float time) {
    float r=length(at);
    if (r<NEAR || r>FAR) return vec4(0.);
    float a=atan(at.y,at.x),speed=2.6*inversesqrt(r*r*r);
    vec2 across=vec2(-at.y,at.x)/(r*r*TURN),down=at/(r*(FAR-NEAR));
    vec2 gx=vec2(dot(dx,across),dot(dx,down)),gy=vec2(dot(dy,across),dot(dy,down));
    float x=time/8.,k=fract(x),l=fract(x+.5),v=(r-NEAR)/(FAR-NEAR);
    float one=hash(vec2(mod(floor(x),8.),3.)),two=hash(vec2(mod(floor(x+.5),8.),7.));
    vec2 p=textureGrad(DISC_TEXTURE,vec2((a-speed*8.*(k-.5))/TURN+one,v),gx,gy).rg,q=textureGrad(DISC_TEXTURE,vec2((a-speed*8.*(l-.5))/TURN+two,v),gx,gy).ba;
    vec2 f=mix(p,q,abs(2.*k-1.));
#ifdef DISC_LOADING
    if(Burst.y<.5) f=vec2(.5,.8);
#endif
    // White hot inside, then the accent color, and torn dark smoke at the edge.
    float rough=f.x-.5,far=smoothstep(3.4,6.6,r),edge=smoothstep(9.4,7.6,r+1.3*rough+.6*(1.-f.y)),inner=smoothstep(2.05,2.75,r+.35*rough);
    float heat=9.*smoothstep(5.3,3.3,r+.5*rough)+3.1*smoothstep(7.6,4.4,r)+.62;
    float light=heat*mix(mix(.72,1.28,f.x),(.10+2.9*f.x*f.x)*mix(.20,1.15,f.y),far);
    // A brighter cloud goes around with the gas.
    light*=1.+.55*exp(-3.*(1.-cos(a-TURN*time*3./64.)))*far;
    float much=inner*edge;
    return vec4(light*much*glow(r,a,d),much*mix(1.,mix(.42,.94,f.x*.4+f.y*.6),far));
}
void accretion(vec2 way,float b,float s,float c,vec2 d,float time,out vec4 g,out vec4 lower) {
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
    g=gas(at[0],dFdx(at[0]),dFdy(at[0]),d,time);
    lower=gas(at[1],dFdx(at[1]),dFdy(at[1]),d,time);
    // Right at the shadow the second picture is thinner than a pixel.
    lower*=smoothstep(SHADOW+.10,SHADOW+.24,b);
}
