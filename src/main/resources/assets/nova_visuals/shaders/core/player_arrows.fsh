#version 330
#extension GL_ARB_separate_shader_objects : require
layout(location=0) in vec2 plane;
layout(location=2) flat in vec4 tint;
layout(location=3) flat in int kind;
layout(location=4) flat in mat3 model;
layout(location=7) flat in float phase;
layout(location=8) flat in int planar;
layout(location=9) flat in vec3 bloom; // radius, exposure, quad half-width
layout(location=0) out vec4 fragColor;

float segment(vec2 p,vec2 a,vec2 b) {
    vec2 v=b-a;
    return length(p-a-v*clamp(dot(p-a,v)/max(1e-6,dot(v,v)),0.0,1.0));
}

const vec2 TIP=vec2(0.0,0.97), WING=vec2(0.82,-0.76), NOTCH=vec2(0.0,-0.35);

// The open dart has identical proportions on the compass and in flat mode.
float dart(vec2 p) {
    vec2 q=vec2(abs(p.x),p.y);
    return min(segment(q,TIP,WING),segment(q,WING,NOTCH));
}

// A travelling highlight changes intensity, never the chosen hue.
vec3 shimmer(vec2 p,out float glint) {
    float wave=0.5+0.5*cos(phase+2.65*p.x+1.85*p.y);
    glint=wave*wave*wave*wave;
    return tint.rgb*(0.87+0.13*wave);
}

// A tight fringe and progressively wider lobes approximate a multiscale
// bloom. Radius sets their spread, exposure scales energy before roll-off.
vec4 composite(vec3 light,vec3 ink,float edge,float coverage,float glint) {
    float spread=max(bloom.x,1.0);
    vec4 scales=vec4(spread,sqrt(spread),1.0,1.0);
    vec4 d=scales*max(0.0,edge)/max(0.01,bloom.x);
    vec4 lobes=exp(-d*d*vec4(44.0,14.0,4.8,1.65));
    // A larger radius redistributes energy into the outer layers without
    // expanding the bright core into a solid disc.
    float energy=dot(lobes,vec4(0.31,0.33,0.20,0.10)/vec4(1.0,sqrt(spread),sqrt(spread),spread));
    float glow=0.86*(1.0-exp(-bloom.y*energy*(1.02+0.28*glint)));
    glow*=smoothstep(0.0,0.12,bloom.x)*(1.0-smoothstep(1.02,bloom.z,length(plane)));
    // A partially additive fringe keeps the backdrop visible. The material
    // stays sharp and retains the same brightness even at zero exposure.
    float fringe=glow*(1.0-coverage);
    return vec4(ink*coverage+light*fringe,coverage+0.85*fringe)*tint.a;
}

// Project the luminous parts separately from the surface samples. A ray
// missing the solid can pass several facets, which must not produce bands.
vec2 projectPoint(vec3 local) {
    return (model*local).xy;
}

float projectedGlow(vec2 p) {
    if (kind==0) {
        vec2 tip=projectPoint(vec3(TIP,0.0)), notch=projectPoint(vec3(NOTCH,0.0));
        vec2 l=projectPoint(vec3(-WING.x,WING.y,0.0)), r=projectPoint(vec3(WING,0.0));
        return min(min(segment(p,tip,l),segment(p,notch,l)),
                   min(segment(p,tip,r),segment(p,notch,r)))-0.10;
    }
    if (kind==1) {
        vec2 front=projectPoint(vec3(0.0,0.77,0.04)), back=projectPoint(vec3(0.0,-0.09,-0.06));
        float a=min(segment(p,front,projectPoint(vec3(-0.72,0.158,0.04))),
                    segment(p,front,projectPoint(vec3(0.72,0.158,0.04))));
        float b=min(segment(p,back,projectPoint(vec3(-0.585,-0.588,-0.06))),
                    segment(p,back,projectPoint(vec3(0.585,-0.588,-0.06))));
        return min(a-0.19,b-0.155);
    }
    // The crystal tapers from its widest section toward the tip and tail.
    vec2 axis=projectPoint(vec3(0.0,1.0,0.0));
    float t=clamp(dot(p,axis)/max(dot(axis,axis),1e-6),-0.46,1.19);
    float head=length(p-axis*t)-0.55*(1.0-max(t/1.19,-t/0.46));
    return min(head,length(p+axis*0.83)-0.27);
}

vec4 flatArrow(float px) {
    vec2 p=plane;
    vec2 q=vec2(abs(p.x),p.y);
    float glint;
    vec3 light=shimmer(vec2(p.x,-p.y),glint);
    vec3 ink;
    float edge;
    if (kind==0) {
        edge=dart(vec2(p.x,-p.y))-max(0.081,px*0.54);
        ink=mix(light,vec3(1.0),0.065+0.39*glint);
    } else if (kind==1) {
        // Two separate swept chevrons with a lighter leading edge.
        float front=segment(q,vec2(0.0,-0.78),vec2(0.74,-0.07))-0.155;
        float back=segment(q,vec2(0.0,-0.01),vec2(0.58,0.58))-0.124;
        edge=min(front,back);
        ink=front<back?mix(light,vec3(1.0),0.3):light*0.82;
    } else {
        // Folded diamond with two facets, a fine spine and a detached tail.
        vec2 tip=vec2(0.0,-1.0),wing=vec2(0.58,0.20),base=vec2(0.0,0.56);
        float dist=min(segment(q,tip,wing),segment(q,wing,base));
        bool inside=q.x*1.2<0.58*(q.y+1.0) && q.x*0.36<0.58*(0.56-q.y);
        edge=min(inside?-dist:dist,segment(q,vec2(0.0,0.91),vec2(0.36,0.66))-0.075);
        float facet=smoothstep(-px,px,-p.x);
        ink=mix(0.66*light,mix(light,vec3(1.0),0.5),facet);
        ink=mix(ink,vec3(1.0),0.55*(1.0-smoothstep(0.0,0.10+px,q.x)));
    }
    float line=1.0-smoothstep(-0.58*px,0.58*px,edge);
    return composite(light,ink,edge,line,glint);
}

// Signed distance to a solid with a chamfer and a narrow rounded lip.
float bevel(float edge,float z,float cut) {
    return max(max(edge,z),(edge+z+cut)*0.707107)-0.021;
}

float chevron(vec3 p) {
    float side=max(p.x-0.77,abs(p.y+0.85*p.x)-0.19);
    return bevel(max(p.x-0.77,side*0.76),abs(p.z)-0.17,0.092);
}

float shape(vec3 p) {
    p.x=abs(p.x);
    if (kind==0) {
        return bevel(dart(p.xy)-0.077,abs(p.z)-0.167,0.055);
    } else if (kind==1) {
        float front=chevron(p-vec3(0.0,0.77,0.04));
        float rear=chevron((p-vec3(0.0,-0.09,-0.06))*1.23)/1.23;
        return min(front,rear);
    }
    // Two diamond bipyramids with an offset tail and a high central ridge.
    float crossSection=0.58*p.x+0.81*abs(p.z);
    float gem=max(0.93*(crossSection+0.29*(p.y-1.12)),
                  0.79*(crossSection-0.76*(p.y+0.43)));
    float tail=0.72*(crossSection+0.72*abs(p.y+0.83)-0.17);
    return min(gem,tail)-0.02;
}

vec3 normalAt(vec3 p,float epsilon) {
    vec2 k=vec2(epsilon,-epsilon);
    vec3 n=k.xyy*shape(p+k.xyy)+k.yyx*shape(p+k.yyx)
          +k.yxy*shape(p+k.yxy)+k.xxx*shape(p+k.xxx);
    return n*inversesqrt(max(dot(n,n),1e-12));
}

vec3 material(vec3 n,vec3 eye,vec3 p,vec3 base,float glint) {
    vec3 light=normalize(vec3(-0.56,-0.77,-0.68));
    vec3 reflection=reflect(-eye,n);
    float facing=clamp(dot(n,eye),0.0,1.0);
    float rim=pow(1.0-facing,3.0);
    float diffuse=clamp(0.5+0.5*dot(n,light),0.0,1.0);
    // Use neutral reflections on both bevels, even for saturated accents.
    float soft=pow(max(0.0,dot(reflection,light)),10.0);
    float strip=exp(-95.0*pow(abs(reflection.x*0.8+reflection.y*0.6-0.52),2.0));
    vec3 color=base*mix(0.37,1.0,diffuse*diffuse);
    float top=smoothstep(0.55,0.97,dot(n,model[2]));
    color+=base*(0.07+0.25*top)+rim*(base+0.18)*0.49;
    color+=vec3(soft*0.56+strip*0.34);
    if (kind==0) {
        // A bright cap and darker extruded wall keep the hollow dart legible
        // in motion, even where the halo overlaps the silhouette.
        float cap=smoothstep(0.09,0.16,p.z);
        color=mix(base*(0.30+0.32*diffuse)+vec3(0.18*strip),
                  mix(color,base,0.65)+base*0.13,cap);
        color=mix(color,vec3(1.0),cap*(0.09+0.46*glint));
    }
    if (kind==1 && p.y+0.85*abs(p.x)<0.25) color*=0.76;
    if (kind==2) color=0.88*color+0.10*base+0.34*exp(-34.0*abs(p.x));
    return color/max(1.0,max(color.r,max(color.g,color.b)));
}

vec4 surface(vec2 samplePoint,vec3 view,float pixel) {
    // Cast through the projected centre plane in local model space. Only the
    // closest surface contributes, including the inner walls of the dart.
    vec3 rd=transpose(model)*view;
    vec3 centre=transpose(model)*vec3(samplePoint,0.0);
    float t=-dot(centre,rd);
    vec3 nearest=centre+rd*t;
    float radius2=dot(nearest,nearest);
    if (radius2>1.56) return vec4(0.0);
    t-=sqrt(1.56-radius2);
    float closest=1.0;
    vec3 hit=nearest;
    for (int i=0;i<28;i++) {
        vec3 p=centre+rd*t;
        float d=shape(p);
        if (d<closest) { closest=d; hit=p; }
        if (d<0.035*pixel || t>1.42) break;
        t+=max(d*0.82,0.055*pixel);
    }

    if (closest>0.42*pixel) return vec4(0.0);
    float coverage=1.0-smoothstep(0.035*pixel,0.42*pixel,closest);
    float glint;
    vec3 base=shimmer(hit.xy,glint);
    vec3 n=model*normalAt(hit,clamp(0.44*pixel,0.011,0.056));
    return vec4(material(n,-view,hit,base,glint),1.0)*coverage;
}

void main() {
    float pixel=max(length(dFdx(plane)),0.001);
    if (planar!=0) {
        fragColor=flatArrow(pixel);
        return;
    }
    if (length(plane)>bloom.z) discard;
    // Four subpixel rays smooth both the bevels and the outer silhouette.
    // Orthographic rays keep the tilt independent of HUD radius and aspect.
    vec3 view=vec3(0.0,0.0,1.0);
    vec2 a=vec2(0.375,0.125)*pixel, b=vec2(-a.y,a.x);
    vec4 sum=surface(plane+a,view,pixel)+surface(plane-a,view,pixel)
            +surface(plane+b,view,pixel)+surface(plane-b,view,pixel);
    float glint;
    vec3 light=shimmer((transpose(model)*vec3(plane,0.0)).xy,glint);
    fragColor=composite(light,sum.rgb/max(sum.a,0.001),projectedGlow(plane),sum.a*0.25,glint);
}
