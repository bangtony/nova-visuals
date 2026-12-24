#version 330
#extension GL_ARB_separate_shader_objects : require
#ifndef SHOWCASE
#include <minecraft:fog.glsl>
uniform sampler2D WorldLight;
#endif
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
uniform sampler2D Logo;
layout(location=0) in vec2 capeUv;
layout(location=1) in vec3 seen;
layout(location=2) in vec3 normalView;
layout(location=3) flat in float faceSide;
layout(location=4) in vec2 lamp;
layout(location=0) out vec4 fragColor;

// TextureMat[0] = (base.rgb, style)
// TextureMat[1] = (primary.rgb, glow)
// TextureMat[2] = (highlight.rgb, hue_or_neg1)
// TextureMat[3] = (shine, hurt, light_packed, time)

vec3 spectrum(float hue) {
    return mix(vec3(1.), clamp(abs(fract(hue+vec3(0.,2./3.,1./3.))*6.-3.)-1.,0.,1.), 0.80);
}
float hash21(vec2 p) {
    p=fract(p*vec2(123.34,456.21));
    p+=dot(p,p+45.32);
    return fract(p.x*p.y);
}
float noise(vec2 p) {
    vec2 i=floor(p), f=fract(p);
    f=f*f*(3.-2.*f);
    return mix(mix(hash21(i),hash21(i+vec2(1.,0.)),f.x),
               mix(hash21(i+vec2(0.,1.)),hash21(i+vec2(1.,1.)),f.x),f.y);
}
float fbm(vec2 p) {
    float v=0., a=0.5;
    for (int i=0;i<4;i++) { v+=a*noise(p); p*=2.05; a*=0.5; }
    return v;
}
float sdSegment(vec2 p, vec2 a, vec2 b) {
    vec2 pa=p-a, ba=b-a;
    float h=clamp(dot(pa,ba)/max(dot(ba,ba),1e-5),0.,1.);
    return length(pa-ba*h);
}

void main() {
    float style=TextureMat[0].w;
    float glowAmt=TextureMat[1].w;
    float hue=TextureMat[2].w;
    float shineAmt=TextureMat[3].x;
    float hurt=TextureMat[3].y;
    float time=TextureMat[3].w;

    vec2 uv=capeUv;
    // Aspect-corrected coordinates centered on the cape (width 10 : height 16).
    vec2 p=vec2((uv.x-0.5)*1.0, (uv.y-0.5)*1.6);

    vec3 baseCol=TextureMat[0].rgb;
    vec3 primCol=hue<0. ? TextureMat[1].rgb : spectrum(hue-0.25*uv.y)*0.92;
    vec3 highCol=hue<0. ? TextureMat[2].rgb : spectrum(hue+0.12-0.38*uv.y);

    // Subtle hem border frame shared by all styles.
    float borderX=min(uv.x, 1.-uv.x);
    float borderY=min(uv.y, 1.-uv.y);
    float edgeDist=min(borderX, borderY*1.6);

    vec3 color=baseCol;
    float emissive=0.;

    if (style<0.5) {
        // 0: Silk — flowing gradient velvet with subtle diagonal weave sheen.
        float wave=0.5+0.5*sin(uv.y*4.5-time*1.8+sin(uv.x*5.0)*0.8);
        color=mix(baseCol, primCol, smoothstep(0.05, 0.92, uv.y*0.85+wave*0.2));
        float sheen=smoothstep(0.45, 0.98, sin((uv.x*1.2+uv.y*0.9)*7.5-time*2.2));
        color=mix(color, highCol, sheen*0.32+smoothstep(0.06, 0.0, edgeDist)*0.45);
        emissive=sheen*0.22+smoothstep(0.05, 0.0, borderY*1.6)*0.28;
    } else if (style<1.5) {
        // 1: Nova — official Nova Visuals logo mask with soft halo glow, stars and diagonal shimmer.
        float grad=smoothstep(0.0, 1.0, uv.y);
        float starCell=hash21(floor(vec2(uv.x*22., uv.y*36.)));
        float twinkle=0.55+0.45*sin(time*3.2+starCell*40.);
        float stars=smoothstep(0.955, 0.995, starCell)*twinkle;
        // Center the Nova mark cleanly on the upper-middle chest/back of the cape.
        vec2 luv=vec2((uv.x-0.5)/0.82+0.5, (uv.y-0.44)/0.51+0.5);
        vec2 lSample=texture(Logo, clamp(luv, 0., 1.)).rg;
        float inBox=step(0.,luv.x)*step(luv.x,1.)*step(0.,luv.y)*step(luv.y,1.);
        float logo=lSample.r*inBox;
        float halo=lSample.g*inBox;
        float shimmer=0.88+0.12*sin((uv.x*2.2-uv.y*1.4)*6.0-time*2.6);
        vec3 logoCol=mix(primCol, highCol, clamp(0.45+0.55*(1.-luv.y)*shimmer, 0., 1.));
        color=mix(baseCol, primCol*0.30, grad*0.45+halo*0.65);
        color=mix(color, highCol, stars*0.55);
        color=mix(color, logoCol, logo);
        color+=primCol*smoothstep(0.055, 0.0, edgeDist)*0.32;
        emissive=clamp(logo*0.95+halo*0.65+stars*0.45+smoothstep(0.04, 0.0, borderY*1.6)*0.25, 0., 1.);
    } else if (style<2.5) {
        // 2: Angel — dark cosmic cloth with symmetric radiant feathered wings emblem.
        float grad=smoothstep(0.1, 1.0, uv.y);
        float mist=fbm(vec2(uv.x*4.5, uv.y*6.0-time*0.25));
        color=mix(baseCol, primCol*0.32, mist*grad*0.7);
        vec2 ap=vec2(abs(p.x), p.y+0.08);
        // Radiant halo ring behind wings.
        float halo=smoothstep(0.022, 0.0, abs(length(vec2(p.x, p.y+0.26))-0.19));
        // Layered wing feathers via curved segments.
        float w=0.;
        w=max(w, smoothstep(0.048, 0.010, sdSegment(ap, vec2(0.02, 0.10), vec2(0.37, -0.22))));
        w=max(w, smoothstep(0.044, 0.008, sdSegment(ap, vec2(0.02, 0.16), vec2(0.35, -0.04))));
        w=max(w, smoothstep(0.039, 0.008, sdSegment(ap, vec2(0.02, 0.22), vec2(0.31,  0.12))));
        w=max(w, smoothstep(0.034, 0.007, sdSegment(ap, vec2(0.02, 0.28), vec2(0.24,  0.25))));
        w=max(w, smoothstep(0.030, 0.006, sdSegment(ap, vec2(0.02, 0.34), vec2(0.16,  0.37))));
        // Central body pillar.
        float core=smoothstep(0.034, 0.008, abs(p.x))*smoothstep(0.46, 0.02, abs(p.y-0.02));
        float emblem=clamp(max(w, core)*0.96+halo*0.85, 0., 1.);
        float soft=exp(-max(0., abs(ap.x-0.14))*5.5)*exp(-abs(ap.y)*3.0)*0.32;
        color=mix(color, primCol, soft);
        color=mix(color, highCol, emblem);
        emissive=emblem*0.95+soft*0.5;
    } else {
        // 3: Flame — rising ember fire tongues from the hem up the cloth.
        float tFlow=time*1.35;
        float n1=fbm(vec2(uv.x*4.2, uv.y*3.6+tFlow));
        float n2=fbm(vec2(uv.x*7.5+3.1, uv.y*5.8+tFlow*1.5));
        float heat=clamp((1.0-uv.y)*0.15 + uv.y*1.22 + (n1-0.5)*0.65 + (n2-0.5)*0.30, 0., 1.25);
        float fire=smoothstep(0.45, 0.92, heat);
        float core=smoothstep(0.82, 1.18, heat);
        // Floating sparks.
        float spark=smoothstep(0.96, 0.995, hash21(floor(vec2(uv.x*18., (uv.y+time*0.4)*26.))));
        color=mix(baseCol, primCol, fire*0.92);
        color=mix(color, highCol, clamp(core+spark*0.85, 0., 1.));
        emissive=clamp(fire*0.65+core*1.1+spark*0.9, 0., 1.);
    }

    // Subtle fabric texture grain so it reads as woven cloth up close.
    float weave=0.96+0.04*sin(uv.x*160.)*sin(uv.y*256.);
    color*=weave;

    // Two-lamp directional lighting + crisp cloth fold specular.
    vec3 n=normalize(normalView);
    vec3 eye=-normalize(seen);
    if (dot(n,eye)<0.) n=-n;
    vec3 l1=normalize(vec3(-0.35, 0.72, 0.60));
    vec3 l2=normalize(vec3(0.35, 0.68, -0.62));
    float diff=0.68+0.34*max(dot(n,l1),0.)+0.26*max(dot(n,l2),0.);
    // Emissive artwork stays vibrant in shadow.
    float selfLit=clamp(glowAmt*0.85+emissive*0.65, 0., 1.);
    color*=mix(diff, 1.08, selfLit);

    // Specular sheen & Fresnel rim highlight controlled by Shine.
    vec3 h1=normalize(l1+eye);
    float spec=pow(max(0., dot(n,h1)), 28.);
    float rim=pow(1.-max(0., dot(n,eye)), 3.0);
    color+=shineAmt*(spec*0.38*mix(vec3(1.), highCol, 0.35)+rim*0.24*mix(vec3(1.), highCol, 0.6));

    // Slightly darken inner/side faces for crisp 3D readability.
    if (faceSide<0.5) color*=0.82;
    color+=glowAmt*emissive*0.28*highCol;
    color=mix(clamp(color, 0., 1.), vec3(1.,0.,0.), 0.3*hurt);

#ifdef SHOWCASE
    fragColor=vec4(color, 1.);
#else
    vec3 light=textureLod(WorldLight, clamp((lamp+8.)/256., vec2(.03125), vec2(.96875)), 0.).rgb;
    color*=mix(light, vec3(1.), clamp(glowAmt+emissive*0.75, 0., 1.));
    fragColor=apply_fog(vec4(color, 1.), fog_spherical_distance(seen), fog_cylindrical_distance(seen),
            FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
#endif
}
