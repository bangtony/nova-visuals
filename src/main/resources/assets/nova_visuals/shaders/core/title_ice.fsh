#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;

// The ice of a deep lake, painted once: 24 blocks to each side, and it goes on at its other side without a seam. Red and green are the way
// to the next crack in blocks, blue is how strong it is, and alpha its number.
const float SIDE=24.;
float hash(vec2 p) {
    vec3 q=fract(p.xyx*.1031);
    q+=dot(q,q.yzx+33.33);
    return fract((q.x+q.y)*q.z);
}
/** Noise with so many cells over the whole side. */
float noise(vec2 at,vec2 many) {
    vec2 p=at/SIDE*many,i=floor(p),f=p-i;
    f=f*f*(3.-2.*f);
    float own=many.x*3.+many.y;
    return mix(mix(hash(mod(i,many)+own),hash(mod(i+vec2(1.,0.),many)+own),f.x),
               mix(hash(mod(i+vec2(0.,1.),many)+own),hash(mod(i+1.,many)+own),f.x),f.y);
}
vec2 bent(vec2 p,float by) {
    vec2 a=vec2(noise(p,vec2(11.)),noise(p+vec2(5.3,9.1),vec2(11.)))-.5,b=vec2(noise(p,vec2(43.)),noise(p+vec2(3.7,1.9),vec2(43.)))-.5,
         c=vec2(noise(p,vec2(120.)),noise(p+vec2(7.7,2.3),vec2(120.)))-.5;
    return p+by*(a*1.5+b*.34+c*.05);
}
// What is known of the nearest crack so far, and the strength of all around, the nearer the more.
vec3 nearest;
vec2 way;
float sum,all_;
void crack(vec2 to,float d,float strong,float number) {
    float w=1./((d+.10)*(d+.10));
    sum+=w*strong;
    all_+=w;
    if (d<nearest.x) {
        nearest=vec3(d,strong,number);
        way=to;
    }
}
void main() {
    // Ice breaks in straight lines with corners. They are only a little uneven.
    const float MANY=8.;
    vec2 p=texCoord*SIDE,q=bent(p,.22),g=q/SIDE*MANY,n=floor(g),f=g-n,best=vec2(0.),mine=vec2(0.);
    nearest=vec3(9.,0.,0.);
    way=vec2(1.,0.);
    sum=all_=0.;
    float near=9.;
    for (int j=-1;j<=1;j++) for (int i=-1;i<=1;i++) {
        vec2 o=vec2(i,j),id=mod(n+o,MANY),r=o+vec2(hash(id+MANY),hash(id+MANY+37.))-f;
        float d=dot(r,r);
        if (d<near) {
            near=d;
            best=r;
            mine=o;
        }
    }
    vec2 own=mod(n+mine,MANY);
    for (int j=-2;j<=2;j++) for (int i=-2;i<=2;i++) {
        vec2 o=mine+vec2(i,j),id=mod(n+o,MANY),r=o+vec2(hash(id+MANY),hash(id+MANY+37.))-f;
        if (dot(best-r,best-r)<1e-5) continue;
        // Many plates still hold together: there the crack has no strength.
        float number=fract(hash(own+MANY*5.)+hash(id+MANY*5.));
        vec2 to=normalize(r-best);
        crack(to,dot(.5*(best+r),to)*SIDE/MANY,smoothstep(.20,.50,number)*(.45+.55*fract(number*7.)),number);
    }
    // Two cracks run straight through the whole lake.
    for (int i=0;i<2;i++) {
        vec2 to=i==0?vec2(1.,2.):vec2(-2.,1.);
        float s=(fract(dot(q,to)/SIDE+(i==0?.30:.62)+.5)-.5)*SIDE/length(to);
        crack(-sign(s)*normalize(to),abs(s),smoothstep(.30,.75,noise(p+float(i)*8.,vec2(5.)))*.9,i==0?.37:.71);
    }
    // The way to the crack with its whole length: it goes evenly through zero there, so the edge of the crack is even as well.
    fragColor=vec4(way*nearest.x,sum/all_,nearest.z);
}