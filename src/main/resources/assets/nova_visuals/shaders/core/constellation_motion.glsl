// Shared by constellation.vsh and constellation_light.vsh, so the light never leaves its star.
layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator; // core color, clock of this figure in seconds
    vec3 ModelOffset;
};
layout(std140) uniform Figure {
    vec4 star[20];  // place, time of the hit
    vec4 spark[20]; // point on the body, magnitude
    vec4 link[28];  // two stars, time
    vec4 leave[5];  // time when a star starts back to a healed enemy, four per vector
};
// Written every frame by ConstellationSwarm: how far each star is from its place, and its speed.
layout(std140) uniform Swarm {
    vec4 drift[20];
    vec4 pace[20];
};
const float FLIGHT=.9, GROW=.8, RETURN=1.15, BOOM=.05, TAU=6.2831853;
#define STYLE int(TextureMat[0].w+.5)
#define SCALE TextureMat[1].x
#define FINALE TextureMat[1].w
#define FADE TextureMat[2].z
#define NOW ColorModulator.w

vec3 seed(float i) {
    vec3 p=fract(i*vec3(.1031,.1030,.0973));
    p+=dot(p,p.yzx+33.33);
    return fract((p.xxy+p.yzz)*p.zyx);
}
// How far a star is on its way back into the body.
float homeward(int i,float now) {
    float r=clamp((now-leave[i/4][i%4])/RETURN,0.,1.);
    return r*r*(3.-2.*r);
}
// Lines let go of a star before it dives in.
float held(int i) {
    float r=clamp((NOW-leave[i/4][i%4])/(RETURN*.6),0.,1.);
    return 1.-r*r*(3.-2.*r);
}
float boom() { return FINALE-BOOM; }

// The body stops at the finale. What is left of the speed runs out quickly.
vec3 speed(int i) { return pace[i].xyz*(FINALE<0.?1.:exp(-8.*FINALE)); }

// The same path gives the star, the ends of its lines, its dust and its tail.
vec3 place(int i,float back) {
    vec3 r=seed(float(i)+3.);
    float now=NOW-back;
    vec3 home=star[i].xyz+.05*vec3(sin(now*.9+r.x*TAU),sin(now*.7+r.y*TAU),cos(now*.8+r.z*TAU));
    float t=clamp((now-star[i].w)/FLIGHT,0.,1.);
    // A soft start from the body, then a long glide into place.
    float e=1.-pow(1.-t*t*(1.6-.6*t),2.4);
    // The way back is the same arc, so a new hit can turn a star around anywhere on it.
    e*=1.-homeward(i,now);
    vec3 way=home-spark[i].xyz;
    vec3 p=spark[i].xyz+way*e;
    p+=vec3(-way.y,way.x,.35)*sin(3.1415927*e)*(r.z>.5?.34:-.34);
    // Each star flies after the enemy on its own. A little earlier it was further behind.
    p+=e*(drift[i].xyz-back*speed(i));
    float f=FINALE<0.?-1.:FINALE-back;
    if(f>0.) {
        vec3 heart=vec3(0.,.35,-.3);
        float b=max(f-BOOM,0.);
        vec3 away=normalize(p-heart+(r-.5)*vec3(.7,.6,1.6));
        p+=away*(1.5+1.5*r.y)*(1.-exp(-2.3*b))+vec3(0.,.5*b-.55*b*b,0.);
    }
    return p;
}
// Relative to the camera, along the axes of the world.
vec3 around(vec3 p) {
    float c=TextureMat[2].x,s=TextureMat[2].y;
    return ModelOffset+SCALE*(vec3(c,0.,-s)*p.x+vec3(0.,p.y,0.)+vec3(s,0.,c)*p.z);
}
// An abandoned figure goes out star by star.
float present(int i) {
    float r=seed(float(i)+3.).x*.55;
    float a=smoothstep(r,r+.45,FADE)*step(star[i].w,NOW);
    a*=1.-smoothstep(.82,1.,homeward(i,NOW));
    if(FINALE>BOOM) {
        float life=1.05+1.1*seed(float(i)+61.).y;
        a*=1.-smoothstep(life*.45,life,boom());
    }
    return a;
}
float wave(vec3 p) {
    float t=TextureMat[3].z;
    if(t<0. || t>2.4) return 0.;
    float d=distance(p,star[int(TextureMat[2].w+.5)].xyz)-2.9*t;
    return exp(-d*d*13.)*exp(-1.3*t);
}
float charge() { return FINALE<0.?0.:smoothstep(0.,BOOM,FINALE)*exp(-2.6*max(boom(),0.)); }
