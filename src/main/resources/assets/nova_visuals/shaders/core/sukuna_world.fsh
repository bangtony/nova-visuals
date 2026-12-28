#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:sukuna.glsl>
uniform sampler2D WorldDepth;
uniform sampler2D Sky;
layout(location=0) in vec4 farPoint;
layout(location=1) flat in vec4 depthStep;
layout(location=0) out vec4 fragColor;
// The domain in the place of the world. It grows out of the hands as a black shell. Whoever it has reached sees only its inside.
const float TURN=6.2831853;
vec3 sky(vec3 d) {
    // Its heart is turned to its place.
    vec2 flat1=vec2(d.x*Core.x+d.z*Core.y,d.z*Core.x-d.x*Core.y);
    float around=atan(flat1.y,flat1.x)/TURN,up=sqrt(clamp(asin(clamp(d.y,0.0,1.0))*2.0/3.14159265,0.0,1.0));
    vec2 uv=vec2(around,0.004+0.992*up),way=vec2(0.030,0.016*sin(around*TURN*3.0));
    // Two pictures drift one after the other, so that nothing ever jumps back.
    float t=Right.w*0.085,a=fract(t),b=fract(t+0.5);
    vec3 one=textureLod(Sky,uv-way*(a-0.5),0.0).rgb,two=textureLod(Sky,uv-way*(b-0.5),0.0).rgb;
    vec3 color=mix(one,two,abs(2.0*a-1.0))*(1.0+0.10*sin(Right.w*2.3));
    // A soft shoulder, so that the bright part keeps its clouds, and a hotter color where it burns the most.
    float m=max(color.r,1e-4);
    color*=(1.0-exp(-m*0.95))/m;
    color+=vec3(0.0,0.22,0.09)*smoothstep(1.5,3.6,m);
    // Before the fire the sky is only dark, with its violet light on the clouds.
    return mix(color,color.r*vec3(0.24,0.030,0.50),0.86*Fire.z);
}
vec3 inside(vec3 d,vec3 eye) {
    if (d.y>-0.0005) return sky(d);
    float s=(Core.w-eye.y)/d.y;
    vec2 q=eye.xz+d.xz*s;
    float calm=1.0/(1.0+0.16*s),t=Right.w;
    // Water of blood: slow waves, and rings around everything that moves in it.
    vec2 slope=calm*0.020*(vec2(1.0,0.4)*cos(dot(q,vec2(1.9,0.7))+t*0.9)+vec2(-0.5,1.0)*cos(dot(q,vec2(-1.3,2.3))+t*1.2)+vec2(0.8,-0.9)*cos(dot(q,vec2(3.7,-4.1))-t*1.7)*0.6);
    float foam=0.0;
    for (int i=0;i<4;i++) {
        vec4 ring=Rings[i];
        if (ring.w<=0.0) continue;
        vec2 o=q-ring.xy;
        float far=length(o),front=far-ring.z*3.1,wave=sin(front*7.5)*exp(-abs(front+0.35)*1.5)*ring.w*exp(-ring.z*0.55)*min(1.0,far*4.0);
        slope+=o/max(far,1e-3)*wave*0.20*calm;
        foam+=max(wave,0.0);
    }
    vec3 n=normalize(vec3(slope.x,1.0,slope.y)),r=reflect(d,n);
    r.y=abs(r.y)+0.004;
    float fresnel=0.30+0.70*pow(1.0-clamp(dot(-d,n),0.0,1.0),3.0);
    vec3 color=vec3(0.040,0.0012,0.0035)+sky(normalize(r))*fresnel*0.82+vec3(0.55,0.030,0.028)*foam*0.24*calm;
    // Far away it is as black as the smoke on the horizon.
    return color*mix(0.16,1.0,exp(-s*0.022));
}
void main() {
    vec2 size=vec2(textureSize(WorldDepth,0)),uv=gl_FragCoord.xy/size;
    vec4 q=farPoint+texelFetch(WorldDepth,ivec2(gl_FragCoord.xy),0).r*depthStep,close=farPoint+depthStep;
    vec3 eye=Eye.xyz,d=normalize(close.xyz-eye*close.w);
    float dist=min(length(q.xyz-eye*q.w)/max(q.w,1e-7),1e6),radius=Heart.w;
    bool keep=Mode.x>0.5;
    vec4 result=vec4(0.0);
    if (State.x>0.0) {
        // The world around sinks into the dark, and only what is close to the hands is left.
        float far=distance(eye+d*min(dist,1e3),Heart.xyz);
        float dark=State.x*(0.30+0.685*smoothstep(0.6,5.5,far));
        result=vec4(vec3(0.010,0.002,0.012)*dark,dark);
    }
    if (radius>0.0) {
        vec3 o=eye-Heart.xyz;
        float b=dot(o,d),c=dot(o,o)-radius*radius;
        if (c<0.0) {
            float edge=distance(eye+d*min(dist,1e4),Heart.xyz)-radius;
            if (!keep) result=vec4(inside(d,eye),1.0);
            else if (dist>5e4 || edge<0.0) {
                // The blocks stay, in the colors of the domain.
                if (dist>5e4) result=vec4(sky(vec3(d.x,abs(d.y),d.z)),1.0);
                else {
                    float mist=1.0-exp(-dist*0.020);
                    vec3 air=sky(normalize(vec3(d.x,abs(d.y)+0.05,d.z)));
                    result=vec4(vec3(0.105,0.004,0.008)*0.55*(1.0-mist)+air*mist*0.8,0.60+0.40*mist);
                }
                result.rgb+=vec3(1.0,0.10,0.06)*exp(edge*2.6)*step(dist,5e4);
            }
        } else {
            float h=b*b-c,t=b<0.0 && h>0.0?-b-sqrt(max(h,0.0)):1e7;
            if (t<dist) {
                // From outside: a black shell with veins that run around it.
                vec3 n=(eye+d*t-Heart.xyz)/radius;
                float edge=1.0-abs(dot(n,d)),turn=Right.w*5.0;
                vec2 way=vec2(atan(n.z,n.x)*2.5,n.y*4.0);
                float vein=pow(1.0-abs(2.0*noise(way+vec2(noise(way*2.0+turn)*1.6,turn))-1.0),7.0);
                result=vec4(vec3(0.012,0.0,0.002)+vec3(1.15,0.055,0.040)*(pow(edge,3.0)*1.5+vein*0.55),1.0);
            } else if (b<0.0) {
                // And a glow around it.
                float far=sqrt(max(dot(o,o)-b*b,0.0))-radius;
                result.rgb+=vec3(1.0,0.055,0.035)*0.85*exp(-max(far,0.0)*3.2/(0.12+0.35*radius))*step(-b,dist);
            }
        }
        vec2 m=(uv-0.5)*vec2(1.05,0.95);
        result.rgb*=1.0-0.62*smoothstep(0.16,0.62,dot(m,m)*1.65)*step(c,0.0);
        // A heavy cut: for one picture the sky is bright and everything before it black.
        if (c<0.0 && !keep) result.rgb=mix(result.rgb,mix(vec3(0.95,0.045,0.035),vec3(1.0,0.90,0.87),smoothstep(0.32,0.02,dot(m,m))),State.z*0.86);
    }
    float open=0.0;
    if (Mode.y>0.0 && radius>0.0) {
        // At the end it is cut into pieces itself, and the world comes through the gaps.
        vec2 p=(uv*2.0-1.0)*vec2(abs(Up.w),1.0);
        float white=0.0;
        for (int i=0;i<5;i++) {
            float luck=hash(vec3(float(i),Mode.z*9.0,2.0)),angle=(float(i)-2.0)*0.62+0.42*(luck-0.5)+0.35,start=float(i)*0.07;
            float across=dot(p,vec2(-sin(angle),cos(angle)))-(luck-0.5)*1.5,run=dot(p,vec2(cos(angle),sin(angle)))*(luck>0.5?1.0:-1.0);
            float age=Mode.y-start-(run+2.0)*0.018;
            if (age<=0.0) continue;
            float wide=max(0.0,age-0.10);
            wide=wide*wide*6.5;
            float far=abs(across)-wide;
            open=max(open,smoothstep(0.004,-0.004,far));
            white=max(white,smoothstep(0.012,0.002,abs(far))+0.32*exp(-max(far,0.0)*16.0));
        }
        float leaves=smoothstep(0.55,1.0,Mode.y);
        result*=1.0-open;
        result.rgb+=vec3(1.0,0.42,0.36)*white*(1.0-open)*(1.0-leaves);
        result*=1.0-leaves;
    }
    // Dark red has few steps on a screen.
    result.rgb+=(hash(vec3(gl_FragCoord.xy,Right.w))-0.5)/200.0*result.a;
    fragColor=max(result*State.w,0.0);
}
