#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform TargetScanData {
    mat4 Clip;
    vec4 Shift;   // camera-relative anchor shift (xyz)
    vec4 Feet;    // feet xyz, height w (<0 means Local.x already holds 0..1)
    vec4 Color;   // rgb, opacity a
    vec4 Params;  // size x, glow y, flash z, rainbow w
    vec4 Motion;  // scanPos x, tail y, hue z, time w
    vec4 Waves;   // wave0 age x, wave1 age y
};
uniform sampler2D Surface;
layout(location=0) in vec2 uv;
layout(location=2) in float localY;
layout(location=3) in vec3 spot;

layout(location=0) out vec4 fragColor;

const float TAU=6.28318530718;
vec3 hsv(float h) {
    return clamp(abs(fract(h+vec3(0.0,2.0/3.0,1.0/3.0))*6.0-3.0)-1.0,0.0,1.0);
}
vec3 tint(float shift) {
    if (Params.w>0.5) return mix(vec3(1.0),hsv(Motion.z+shift),0.86);
    return mix(Color.rgb*0.95,vec3(1.0),0.18*(0.5+0.5*sin(TAU*(shift+Motion.z*4.0))));
}

void main() {
    if (Feet.w<0.0) {
        if (texture(Surface,uv).a<.05) discard;
    } else {
        // Both nearer occluders and farther holes in skin or armor must stay untouched.
        float depth=texelFetch(Surface,ivec2(gl_FragCoord.xy),0).r;
        if (abs(depth-gl_FragCoord.z)>max(0.0000003,depth*0.00004)) discard;
    }
    float y=localY,scan=Motion.x,tail=Motion.y,glow=Params.y,flash=Params.z;
    float band=0.0115*clamp(Params.x,0.45,1.8),dy=y-scan;
    vec3 base=tint(y*0.35);

    // Which way this face looks. Faces seen from the side shine more, like a hologram.
    vec3 n=normalize(cross(dFdx(spot),dFdy(spot)));
    vec3 eye=Feet.w<0.0?vec3(0.0,0.0,1.0):normalize(-(spot+Feet.xyz));
    float side=1.0-abs(dot(n,eye)),rim=side*side;

    // The blade of light itself: a white core and a soft glow.
    float core=exp(-(dy*dy)/(band*band));
    float halo=exp(-abs(dy)/(band*3.4))*(0.20+0.34*glow);

    // Behind it the body stays read for a moment: fine contour lines, and pixels that go out one by one.
    float read=0.0;
    if (abs(tail)>0.005) {
        float v=(scan-y)/tail;
        if (v>=0.0 && v<=1.0) read=pow(1.0-v,1.6)*smoothstep(0.0,0.10,abs(tail));
    }
    float rows=y*46.0,px=max(fwidth(rows),0.001);
    float near=abs(fract(rows)-0.5);
    float lines=clamp((0.13-near)/px+0.5,0.0,1.0)*min(1.0,0.5/px);
    vec3 cell=floor(spot*16.0+0.37);
    float pick=fract(sin(dot(cell,vec3(12.9898,78.233,37.719)))*43758.5453);
    float lit=step(pick,read*read*0.42)*(0.45+0.55*sin(Motion.w*9.0+pick*TAU));
    float trail=read*(0.10+0.16*glow+0.30*lines+0.34*rim+0.36*max(lit,0.0));

    // A hit runs over the body up and down from the middle.
    float wave=0.0;
    for (int i=0;i<2;i++) {
        float age=Waves[i];
        if (age<1.0) {
            float left=1.0-age,dist=abs(abs(y-0.5)-0.56*(1.0-left*left));
            wave+=(exp(-(dist*dist)/0.0007)+0.35*exp(-dist*16.0))*left*left*smoothstep(0.0,0.06,age);
        }
    }
    float quiet=rim*(0.05+0.09*glow);  // the edges never go out completely
    float bright=core*(1.0+0.4*flash)+halo*0.85+trail+wave*1.1+quiet+flash*0.22*(0.4+rim);
    vec3 col=mix(base,vec3(1.0),clamp(core*0.72+wave*0.45+lines*read*0.18+flash*0.15,0.0,0.94));
    float alpha=clamp((core*0.92+halo*0.42+trail*0.62+wave*0.7+quiet*0.5)*Color.a,0.0,1.0);
    if (alpha<0.004) discard;
    fragColor=vec4(col*bright*Color.a,alpha);
}
