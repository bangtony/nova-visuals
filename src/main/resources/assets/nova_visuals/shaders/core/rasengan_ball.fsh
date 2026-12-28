#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:rasengan.glsl>
layout(location=0) in vec3 place;
layout(location=0) out vec4 fragColor;
// The ball itself: thousands of thin threads of light that race around a bright heart, each layer around an axis of its own.
mat3 around(vec3 a,float t) {
    float c=cos(t),s=sin(t),k=1.0-c;
    return mat3(a.x*a.x*k+c,a.x*a.y*k+a.z*s,a.x*a.z*k-a.y*s,a.x*a.y*k-a.z*s,a.y*a.y*k+c,a.y*a.z*k+a.x*s,a.x*a.z*k+a.y*s,a.y*a.z*k-a.x*s,a.z*a.z*k+c);
}
// One layer of threads on the skin of a ball. The first is light, the second the dark between.
vec2 threads(vec3 n,float seed,float fast) {
    vec3 axis=normalize(vec3(hash(seed+1.0),hash(seed+2.0),hash(seed+3.0))*2.0-1.0+1e-3);
    n=around(axis,Right.w*fast+seed*5.0)*n;
    float lat=asin(clamp(n.y,-1.0,1.0)),lon=atan(n.z,n.x),thin=max(cos(lat),0.05);
    // They are a little bent and of different length.
    lat+=0.10*sin(lon*2.0+seed*7.0)+0.05*sin(lon*5.0-seed*3.0);
    float row=lat*(20.0+7.0*hash(seed+4.0)),id=floor(row),in1=fract(row)-0.5;
    float shift=hash(vec3(id,seed,1.0)),long1=1.6+2.6*hash(vec3(id,seed,2.0));
    float u=fract(lon/6.2831853*long1+shift),len=0.22+0.50*hash(vec3(id,seed,floor(lon/6.2831853*long1+shift)));
    float body=smoothstep(0.0,0.10,u)*smoothstep(len,len-0.20,u),off=(hash(vec3(id,seed,4.0))-0.5)*0.5,w=fwidth(row)*0.8+0.055;
    float line=exp(-pow((in1-off)/w,2.0))*min(1.0,0.10/w+0.35);
    float fade=smoothstep(0.05,0.30,thin);
    return vec2(line*body*fade*(0.35+0.65*hash(vec3(id,seed,5.0))),body*fade*smoothstep(0.35,0.0,abs(in1+0.22))*hash(vec3(id,seed,6.0)));
}
void main() {
    vec3 d=normalize(place-Eye.xyz),o=Eye.xyz-Ball.xyz;
    float R=Ball.w,b=dot(o,d),miss=sqrt(max(dot(o,o)-b*b,0.0)),r=miss/R,h=R*R-miss*miss;
    vec3 near=o-b*d;
    vec2 q=vec2(dot(near,Right.xyz),dot(near,Up.xyz))/R;
    float angle=atan(q.y,q.x),drill=Power.y,strong=min(Power.x,1.5),beat=floor(Right.w*22.0);
    // Around it: a soft light, and strokes of light that stand away from it and change all the time, as they are drawn in the film.
    float halo=exp(-max(r-0.92,0.0)*(2.1-1.0*drill))*0.46+0.20*exp(-r*r*0.32);
    float a1=noise(vec2(angle*15.0+beat*3.1,beat*1.7)),a2=noise(vec2(angle*34.0-beat*5.3,beat*2.9+7.0)),seam=smoothstep(3.1415,2.9,abs(angle));
    float reach=1.25+0.75*noise(vec2(angle*5.0,beat*0.9))+drill*(1.2+3.6*a1*a1);
    float strokes=pow(mix(0.5,max(a1*a1*1.25,a2*a2),seam),2.0)*smoothstep(0.95,1.12,r)*smoothstep(reach,mix(1.05,1.0,drill),r);
    vec3 light=(vec3(0.20,0.52,1.05)*halo+vec3(0.62,0.95,1.10)*strokes*(0.75+1.1*drill))*strong;
    float cover=0.16*halo*strong;
    float edge=smoothstep(1.0,0.90,r)*(1.0-smoothstep(0.0,0.05,Power.z)),far=-b-R*0.6;
    if (h>0.0) {
        h=sqrt(h);
        vec3 front=(o+d*(-b-h))/R,back=(o+d*(-b+h))/R;
        far=-b-h;
        float grown=clamp(Power.w<0.0?0.45:1.0,0.0,1.0);
        vec2 all=vec2(0.0);
        for (int i=0;i<5;i++) all+=threads(front,float(i)*3.7+1.0,(7.0+2.6*float(i))*(i%2==0?1.0:-1.0));
        for (int i=0;i<3;i++) all+=0.55*threads(back,float(i)*5.1+31.0,(9.0+2.0*float(i))*(i%2==0?-1.0:1.0));
        // Deeper layers are smaller balls inside.
        float m=miss/(0.66*R);
        if (m<1.0) {
            vec3 inner=(o+d*(-b-sqrt(max(0.4356*R*R-miss*miss,0.0))))/(0.66*R);
            for (int i=0;i<3;i++) all+=0.8*threads(inner,float(i)*4.3+61.0,(12.0+3.0*float(i))*(i%2==0?1.0:-1.0));
        }
        float heart=exp(-r*r*6.0),mist=exp(-r*r*1.9),pulse=0.94+0.06*sin(Right.w*39.0);
        // Pale violet blue at the edge, deeper blue where it is thick, white in the middle.
        vec3 body=mix(vec3(0.46,0.63,0.98),vec3(0.20,0.46,0.98),0.55*(1.0-r)+0.35*noise(front.xy*2.6+Right.w*3.0));
        body=body*(0.80+0.25*mist)-vec3(0.16,0.17,0.10)*min(all.y,1.2)*(1.0-heart)*grown*grown+vec3(0.30,0.42,0.42)*(1.0-grown);
        body+=vec3(0.44,0.52,0.42)*min(all.x,1.8)*(0.75+0.25*grown);
        body=mix(body,vec3(0.93,0.99,1.06)*pulse,min(1.0,heart*mix(1.6,1.05,grown)+0.30*mist*drill));
        body+=vec3(0.10,0.18,0.24)*pow(r,6.0);
        float solid1=edge*min(0.82+0.20*mist+0.10*min(all.x,1.0),1.0)*mix(0.80,1.0,grown);
        light=mix(light,body*1.02,solid1);
        cover=mix(cover,1.0,solid1);
    }
    // When it bursts, nothing but light is left.
    float burst=Power.z>0.0?1.0-smoothstep(0.0,0.16,Power.z):1.0;
    fragColor=vec4(light,cover*(Power.z>0.0?burst*burst:1.0))*burst*Shown.w;
    if (fragColor.a+fragColor.b<0.004) discard;
    // Its front side stands before the hand or behind it, as it really is. In the body it shines through a little.
    vec3 seen=Eye.xyz+d*max(far-0.10*drill,0.06);
    vec4 clip=ToClip*vec4(seen,1.0);
    float z=clip.z/clip.w;
    gl_FragDepth=clamp(Eye.w>1.5?z*0.5+0.5:z,0.0,1.0);
}
