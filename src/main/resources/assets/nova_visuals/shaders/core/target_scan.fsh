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
    float y=localY;
    float scan=Motion.x, tail=Motion.y;
    float size=Params.x, glow=Params.y, flash=Params.z;
    vec3 baseColor=tint(y*0.35);

    // Bright glowing horizontal scanline bar sweeping directly across the player's body.
    float dy=y-scan;
    float band=0.014*clamp(size,0.45,1.8);
    float core=exp(-(dy*dy)/(band*band));
    float halo=exp(-(dy*dy)/(band*band*10.0))*(0.23+0.36*glow);

    // Luminous light trail dragging directly behind the moving bar along the body.
    float trail=0.0;
    if (abs(tail)>0.005) {
        float v=(scan-y)/tail;
        if (v>=0.0 && v<=1.0) {
            trail=pow(1.0-v,1.85)*smoothstep(0.0,0.10,abs(tail))*(0.22+0.33*glow);
        }
    }

    // Hit pulse expanding vertically along the body.
    float wave=0.0;
    for (int i=0;i<2;i++) {
        float age=Waves[i];
        if (age<1.0) {
            float left=1.0-age;
            float dist=abs(abs(y-0.5)-0.52*age);
            wave+=exp(-(dist*dist)/0.0020)*left*left*smoothstep(0.0,0.10,age)*1.15;
        }
    }

    float bright=core*(0.96+0.40*flash)+halo*0.85+trail*0.82+wave*1.20;
    vec3 col=mix(baseColor,vec3(1.0),clamp(core*0.48+wave*0.50+flash*0.18,0.0,0.92));
    vec3 rgb=col*bright*Color.a;
    float alpha=clamp((core*0.92+halo*0.48+trail*0.56+wave*0.80)*Color.a,0.0,1.0);
    if (alpha<0.005) discard;
    fragColor=vec4(rgb,alpha);
}
