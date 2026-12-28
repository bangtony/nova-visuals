#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:hollow.glsl>
uniform sampler2D WorldDepth;
layout(location=0) in vec4 farPoint;
layout(location=1) flat in vec4 depthStep;
layout(location=2) flat in vec4 ball;
layout(location=3) flat in int kind;
layout(location=0) out vec4 fragColor;
// The balls, worked out along the look of each pixel, so that they are round from everywhere and the world cuts into them as it is.
vec3 turn(vec3 p,vec3 a,float t) {
    float c=cos(t),s=sin(t);
    return p*c+cross(a,p)*s+a*dot(a,p)*(1.0-c);
}
/** Liquid glass as it is drawn in the film: flat colors with hard edges that flow over the ball, and white lights. */
vec4 glass(vec3 n,vec3 d,float rho) {
    bool blue=kind==0;
    float time=Right.w,s=blue?1.0:-1.0,soft=max(fwidth(rho)*2.5,0.02);
    vec3 r=reflect(d,n),q=turn(n,normalize(vec3(0.3*s,1.0,0.2)),time*2.6*s);
    float flow=noise(q*2.1+vec3(0.0,time*0.9,3.0*s))*0.65+noise(q*4.3-vec3(time*1.3,0.0,0.0))*0.35,band=noise(r*2.6+vec3(time*1.1*s,0.0,7.0));
    vec3 deep=blue?vec3(0.015,0.075,0.62):vec3(0.52,0.012,0.030),mid=blue?vec3(0.050,0.36,1.25):vec3(1.22,0.120,0.105),pale=blue?vec3(0.46,0.94,1.45):vec3(1.40,0.60,0.52);
    vec3 c=mix(deep,mid,smoothstep(0.42-soft,0.42+soft,flow));
    c=mix(c,pale,smoothstep(0.60-soft,0.60+soft,flow)*0.85);
    c=mix(c,vec3(1.25,1.30,1.35),smoothstep(0.64-soft,0.64+soft,band));
    // The window that every drop shows, and the light that has gone through it on the other side.
    float spot=dot(n,normalize(Up.xyz*0.75-Right.xyz*0.55-d*0.75)),low=dot(n,normalize(-Up.xyz*0.8+Right.xyz*0.5-d*0.35));
    c=mix(c,vec3(1.45),smoothstep(0.93-soft,0.93+soft,spot));
    c=mix(c,pale*1.25,smoothstep(0.90-soft*2.0,0.90+soft*2.0,low)*0.8);
    float rim=smoothstep(0.80,0.98,rho);
    c=mix(c,deep*0.7,smoothstep(0.68,0.86,rho)*0.6)+(blue?vec3(0.25,0.75,1.40):vec3(1.40,0.45,0.35))*rim*0.9;
    return vec4(c,1.0);
}
/** The purple one: a white heart, magenta and violet threads that are pulled into it, white sparks, a skin that crackles. */
vec3 purple(vec3 hit,vec3 n,vec3 d,float rho,float young) {
    float time=Right.w,deep=1.0-rho;
    // It turns around the look, faster near its heart.
    vec3 q=turn(n*rho,d,time*1.5+3.4*deep)+vec3(0.0,0.0,time*0.35);
    vec3 w=q*2.2+0.7*vec3(noise(q*2.0+3.0),noise(q*2.0+17.0),noise(q*2.0+31.0));
    float f=noise(w)*0.55+noise(w*2.3-time*0.8)*0.30+noise(w*5.1+time*1.3)*0.15;
    float thread=pow(max(1.0-abs(noise(w*1.7+vec3(0.0,time*1.1,9.0))*2.0-1.0),0.0),9.0),fine=pow(max(1.0-abs(noise(w*3.9-vec3(time*1.7,0.0,5.0))*2.0-1.0),0.0),11.0);
    float x=deep*1.04+(f-0.5)*0.66;
    vec3 c=mix(vec3(0.045,0.012,0.30),vec3(0.30,0.045,1.02),smoothstep(0.02,0.30,x));
    c=mix(c,vec3(1.10,0.13,1.18),smoothstep(0.26,0.52,x));
    c=mix(c,vec3(1.45,0.86,1.50),smoothstep(0.50,0.70,x));
    c=mix(c,vec3(1.75,1.62,1.80),smoothstep(0.66,0.82,x));
    c+=vec3(1.20,0.55,1.45)*(thread*0.95+fine*0.60)*smoothstep(1.02,0.80,rho);
    // White sparks inside of it.
    vec3 cell=q*13.0,id=floor(cell);
    float spark=hash(id+floor(time*9.0)*0.37);
    c+=vec3(1.5,1.3,1.6)*step(0.955,spark)*smoothstep(0.42,0.10,length(fract(cell)-0.5))*smoothstep(0.25,0.55,rho);
    c+=vec3(0.85,0.34,1.55)*pow(rho,16.0)*1.5;
    // Before the shot most of it is light, but still a ball: white in the middle, violet at its edge.
    return mix(c,mix(vec3(1.85,1.60,1.90),vec3(0.62,0.20,1.15),smoothstep(0.30,0.98,rho)),young);
}
void main() {
    vec4 q=farPoint+texelFetch(WorldDepth,ivec2(gl_FragCoord.xy),0).r*depthStep;
    vec3 far1=q.xyz/max(q.w,1e-7);
    // Also with nothing behind it the point has a way.
    vec3 d=normalize(q.w<1e-6?q.xyz:far1-Eye.xyz);
    float wall=q.w<1e-6?1e6:distance(far1,Eye.xyz);
    vec3 to=ball.xyz-Eye.xyz;
    float along=dot(to,d),b2=max(dot(to,to)-along*along,0.0),R=ball.w,rho=sqrt(b2)/R,time=Right.w;
    if (kind>=2) {
        // Its skin is never quiet.
        vec3 n0=normalize(Eye.xyz+d*along-ball.xyz+1e-5);
        rho*=1.0-0.055*(noise(n0*5.0+vec3(0.0,time*5.0,0.0))-0.5)-0.045*(noise(n0*13.0-vec3(time*8.0,0.0,0.0))-0.5);
    }
    float half1=R*sqrt(max(1.0-rho*rho,0.0)),front=along-half1;
    bool inside=dot(to,to)<R*R*1.02;
    vec4 result=vec4(0.0);
    float soft=clamp(fwidth(rho)*1.5,0.004,0.25),skin=inside?1.0:1.0-smoothstep(1.0-soft,1.0,rho);
    if (along+half1<0.0) skin=0.0;
    // As much of it as is before the world.
    float free=inside?1.0:smoothstep(0.0,0.10*R,wall-front),behind=clamp((wall-along+R)/(1.2*R),0.0,1.0);
    if (along<0.0 && !inside) behind=0.0;
    if (kind<2) {
        vec3 n=normalize(Eye.xyz+d*front-ball.xyz);
        if (skin>0.0) result=glass(n,d,rho)*skin*free;
        vec3 c=kind==0?vec3(0.10,0.42,1.35):vec3(1.35,0.17,0.13);
        float out1=max(rho-1.0,0.0),halo=exp(-out1*2.6)*0.55*smoothstep(2.2,0.6,out1);
        // The blue one pulls everything towards it, the red one pushes it away.
        vec2 at=vec2(dot(Eye.xyz+d*along-ball.xyz,Right.xyz),dot(Eye.xyz+d*along-ball.xyz,Up.xyz))/R;
        float ang=atan(at.y,at.x),wave=0.5+0.5*sin(rho*9.0+(kind==0?1.0:-1.0)*time*22.0+3.0*ang);
        halo*=0.72+0.5*wave*smoothstep(0.1,0.6,out1);
        result+=vec4(c*halo,0.10*halo)*(1.0-result.a)*behind;
    } else {
        vec3 hit=inside?Eye.xyz+d*max(along,0.0):Eye.xyz+d*front,n=normalize(hit-ball.xyz+1e-5);
        float young=kind==3?0.0:1.0-smoothstep(-0.02,0.20,Light.w),fade=1.0;
        if (kind==3) {
            fade=1.0-smoothstep(0.18,1.35,Burst.w);
            young=exp(-Burst.w*5.0);
        }
        if (skin>0.0) {
            vec3 c=purple(hit,n,d,min(rho,1.0),young*0.66);
            // Nothing shines through: the lens winds up whatever is behind it, and the bars of a window become a cross with hooks.
            result=vec4(c,kind==3?0.80:1.0)*skin*free;
        }
        float out1=max(rho-1.0,0.0),wide=R<0.5?1.7:4.6;
        float halo=exp(-out1*wide)*(R<0.5?0.95:0.62);
        halo*=smoothstep(R<0.5?2.4:0.68,0.0,out1);
        result+=vec4(mix(vec3(0.42,0.10,1.25),vec3(1.10,0.36,1.45),exp(-out1*wide*1.6))*halo,0.16*halo)*(1.0-result.a)*behind;
        result*=fade;
    }
    result*=Shown.w;
    if (result.a+result.b+result.r<0.004) discard;
    fragColor=result;
}
