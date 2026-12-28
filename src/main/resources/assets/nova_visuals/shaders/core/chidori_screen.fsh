#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:chidori.glsl>
uniform sampler2D Picture;
layout(location=0) out vec4 fragColor;
// Over the finished picture of the film: the wave out of the red eye that bends everything it goes through, the strokes of speed of the run,
// the two drawings in black and white of the blow, the white light, and the own lids.
vec2 on(vec3 p) {
    vec4 q=ToClip*vec4(p,1.0);
    return q.w>0.05?clamp(q.xy/q.w,-1.3,1.3)*vec2(Up.w,1.0):vec2(0.0);
}
void main() {
    vec2 size=vec2(textureSize(Picture,0)),st=gl_FragCoord.xy/size,q=(st*2.0-1.0)*vec2(Up.w,1.0),shift=vec2(0.0);
    float split=0.0,red=0.0,ring=0.0,wake=Sight.x;
    if (wake>0.0 && wake<0.95) {
        vec2 d=q-(Feet.y>0.5?vec2(0.0):on(EyeL.xyz));
        float r=length(d),calm=1.0-smoothstep(0.35,0.95,wake);
        for (int i=0;i<2;i++) {
            // A strong one and a weak one behind it.
            float age=wake-0.13*float(i),front=3.6*(1.0-exp(-max(age,0.0)*3.3)),w=0.10+0.55*max(age,0.0);
            if (age<=0.0) continue;
            float x=(r-front)/w,band=exp(-x*x*3.0)*calm*(i==0?1.0:0.5);
            shift-=d/max(r,1e-3)*band*x*0.17+d/max(r,1e-3)*band*0.045;
            split+=band*0.012;
            ring+=band*smoothstep(0.9,-0.2,x);
        }
        // Behind the wave everything is red for a moment.
        red=smoothstep(0.25,-0.25,r-3.6*(1.0-exp(-wake*3.3)))*exp(-wake*4.2)*0.85+0.35*exp(-wake*16.0);
        shift*=smoothstep(0.02,0.12,wake);
    }
    vec2 at=st+shift*vec2(1.0/Up.w,1.0)*0.5,way=split*normalize(q+1e-4)*vec2(1.0/Up.w,1.0);
    vec3 c=vec3(texture(Picture,at+way).r,texture(Picture,at).g,texture(Picture,at-way).b);
    float blow=Light.w,burst=Power.z,near=Feet.w>0.0 && blow<0.0?Film.y:0.0;
    vec2 mid=on(blow>0.0?Contact.xyz:Ball.xyz);
    if (near>0.01 || blow>0.0 && blow<0.13 || burst>0.0 && burst<0.09) {
        // Pulled out of the lightning.
        vec2 d=(mid/vec2(Up.w,1.0)*0.5+0.5-st)*(near>0.01?0.10*near:0.10);
        vec3 all=c;
        for (int i=1;i<7;i++) all+=texture(Picture,at+d*float(i)/6.0).rgb;
        c=all/7.0;
    }
    c=mix(c,vec3(dot(c,vec3(0.36,0.52,0.12)))*vec3(1.35,0.16,0.14),clamp(red,0.0,0.9));
    c+=vec3(1.00,0.13,0.09)*ring*0.34;
    if (Film.y>0.0 && (blow>0.0 && blow<0.10 || burst>0.0 && burst<0.06)) {
        // Drawn in ink: first white on black, then black on white.
        float t=blow<0.10?blow/0.10:burst/0.06,l=dot(c,vec3(0.30,0.55,0.15)),turn=atan(q.y-mid.y,q.x-mid.x);
        float rays=step(0.60,noise(vec2(turn*13.0,floor(Right.w*24.0)*3.0)))*smoothstep(0.35,1.5,length(q-mid));
        float ink=max(smoothstep(0.30,0.36,l),rays*0.9);
        c=t<0.5?mix(vec3(0.004,0.008,0.030),vec3(0.86,0.95,1.0),ink):mix(vec3(0.90,0.97,1.0),vec3(0.006,0.012,0.045),ink);
    } else c=mix(c,vec3(0.86,0.96,1.06),clamp(Film.y,0.0,1.0)*(0.72+0.28*exp(-dot(q-mid,q-mid)*0.8)));
    if (Film.z>0.01) {
        vec2 d=q-mid*0.4;
        float r=length(d),turn=atan(d.y,d.x),beat=floor(Right.w*24.0);
        float a=noise(vec2(turn*26.0+beat*7.7,beat*1.3)),b=noise(vec2(turn*61.0-beat*3.1,beat*2.1)),seam=smoothstep(3.1415,3.05,abs(turn));
        float line=pow(max(a*0.75+b*0.45-0.54,0.0)*2.4,1.5)*smoothstep(0.95+0.55*b,1.9,r)*seam*Film.z*0.42;
        c+=vec3(0.45,0.72,1.0)*line;
    }
    if (Film.w>0.001) {
        // Lids are round, and light comes through them.
        float open=1.0-Film.w,edge=open*(1.55-0.32*q.x*q.x/(Up.w*Up.w)*(1.0+open)),lid=smoothstep(edge-0.10*Film.w-0.02,edge+0.05,abs(q.y));
        c=mix(c,vec3(0.030,0.002,0.003)+vec3(0.16,0.008,0.006)*exp(-dot(q,q)*0.8)*smoothstep(0.12,0.36,Right.w),lid);
    }
    fragColor=vec4(c,1.0);
    fragColor*=Shown.w;
}
