#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform TargetEspData {
    vec4 Center;
    vec4 ViewRight;
    vec4 ViewUp;
    vec4 Color;    // rgb=base color, a=opacity
    vec4 Params;   // x=mode, y=size, z=glow, w=rainbow
    vec4 Extra;    // x=appear, y=hurt, z=squareSpin, w=unused
};
layout(location=0) in vec2 vUv;
layout(location=1) in float vAlpha;
layout(location=2) in float vHue;
layout(location=3) in vec2 vExtra;
layout(location=4) flat in int vKind;
layout(location=0) out vec4 fragColor;

vec3 hsv(float h) {
    return clamp(abs(fract(h+vec3(0.0,2.0/3.0,1.0/3.0))*6.0-3.0)-1.0,0.0,1.0);
}

// Signed distance to a rounded box centered at origin with half-extents b and corner radius r.
float sdRoundedBox(vec2 p, vec2 b, float r) {
    vec2 q=abs(p)-b+r;
    return length(max(q,0.0))+min(max(q.x,q.y),0.0)-r;
}

// Signed distance to one crisp rounded L-bracket in the first quadrant (mirrored by abs(p)).
float sdCornerBracket(vec2 p, float halfExtent, float cornerR, float armLen) {
    vec2 q=abs(p);
    // Shift into the top-right quadrant and measure distance to the rounded box perimeter
    float box=abs(sdRoundedBox(q,vec2(halfExtent),cornerR));
    // Carve out the middle of each side, keeping only the rounded corner elbows
    float cutEdge=halfExtent-armLen;
    float gap=max(0.0,min(q.x,q.y)-cutEdge);
    // Actually we want to KEEP points near the corner where max(q.x,q.y) is close to halfExtent
    // and the other coord is >= cutEdge; smoothly mask with corner distance!
    float outsideArm=max(0.0,cutEdge-min(q.x,q.y));
    return length(vec2(box,outsideArm));
}

void main() {
    if (vAlpha<0.005) discard;
    vec3 tint=Params.w>0.5?mix(vec3(1.0),hsv(vHue),0.82):Color.rgb;
    float glowAmt=Params.z;
    float hurt=Extra.y;
    float op=vAlpha*Color.a;

    vec3 outRgb=vec3(0.0);
    float outA=0.0;

    if (vKind==0) {
        // Soft circular bloom halo (spirit outer glow / comet bloom)
        float d=dot(vUv,vUv);
        if (d>1.0) discard;
        float r=sqrt(d);
        float halo=pow(1.0-r,2.2)*(0.45+0.65*glowAmt);
        float core=exp(-d*12.0)*0.65;
        float a=clamp((halo+core)*op,0.0,1.0);
        if (a<0.006) discard;
        outRgb=mix(tint,vec3(1.0),core*0.35)*a;
        outA=a*0.58;
    } else if (vKind==1) {
        // Square: compact chunky rounded corner brackets inside an oversized quad (zero clipped edges!).
        float halfExt=0.28;
        float cornerR=0.088;
        float armLen=0.155;
        float thickness=0.044+0.008*hurt;
        float dist=sdCornerBracket(vUv,halfExt,cornerR,armLen);

        // Smooth radial fade guarantees exact zero alpha well before the quad boundary.
        float edgeFade=1.0-smoothstep(0.60,0.92,length(vUv));
        float body=1.0-smoothstep(thickness-0.015,thickness+0.020,dist);
        float bloom=exp(-max(0.0,dist-thickness)*7.8)*(0.52+0.48*glowAmt)*edgeFade;
        float a=clamp(max(body*0.96,bloom*0.72)*op*edgeFade,0.0,1.0);
        if (a<0.006) discard;
        vec3 col=mix(tint,vec3(1.0),hurt*0.22);
        outRgb=col*a;
        outA=a*0.92;
    } else if (vKind==7) {
        // Restored classic Ghosts orb (soft bright core + glowing halo)
        float d=dot(vUv,vUv);
        if (d>1.0) discard;
        float r=sqrt(d);
        float core=exp(-d*9.5);
        float halo=pow(1.0-r,2.2)*glowAmt;
        float alpha=clamp((core+halo)*op,0.0,1.0);
        if (alpha<0.008) discard;
        vec3 col=mix(tint,vec3(1.0),core*0.55);
        outRgb=col*alpha;
        outA=alpha*0.45;
    } else if (vKind==2) {
        // Square outer micro-ticks (subtle signature Nova detail)
        float halfExt=0.66;
        float dist=sdCornerBracket(vUv,halfExt,0.08,0.16);
        float line=1.0-smoothstep(0.012,0.026,dist);
        float glow=exp(-dist*18.0)*0.30*glowAmt;
        float a=clamp((line*0.75+glow)*op,0.0,1.0);
        if (a<0.006) discard;
        outRgb=mix(tint,vec3(1.0),line*0.20)*a;
        outA=a*0.70;
    } else if (vKind==3) {
        // Hit shockwave rounded diamond frame
        float wave=vExtra.y;
        float dist=abs(sdRoundedBox(vUv,vec2(0.58),0.14));
        float thickness=mix(0.055,0.012,wave);
        float ring=1.0-smoothstep(thickness-0.014,thickness+0.018,dist);
        float bloom=exp(-dist*10.0)*0.45*glowAmt;
        float a=clamp((ring+bloom)*op,0.0,1.0);
        if (a<0.006) discard;
        outRgb=mix(tint,vec3(1.0),ring*0.55)*a;
        outA=a*0.65;
    } else if (vKind==4) {
        // Continuous smooth 3D ribbon strip (Ghosts tail / Circle edge / Orbit / Rings / Ribbons)
        float across=abs(vUv.y);
        float core=exp(-across*across*11.0);
        float bloom=pow(max(0.0,1.0-across),1.9)*(0.50+0.55*glowAmt);
        float edge=vExtra.y>0.5?1.0:1.0-smoothstep(0.80,1.0,abs(vUv.x));
        float solidA=clamp(core*op*edge,0.0,1.0);
        float glowA=clamp(bloom*op*edge*0.62,0.0,1.0);
        if (solidA<0.006 && glowA<0.006) discard;
        vec3 bodyCol=mix(tint,vec3(1.0),core*0.42+hurt*0.25);
        outRgb=bodyCol*solidA+tint*(glowA*(1.0-solidA*0.65));
        outA=clamp(solidA*0.86+glowA*0.36,0.0,1.0);
    } else if (vKind==5) {
        // Crisp 4-point diamond star glint (comet heads, spirit cores, stardust sparks)
        vec2 p=abs(vUv);
        float diamond=p.x+p.y;
        float flare=exp(-min(p.x*10.0,p.y*10.0)-diamond*3.4);
        float center=exp(-dot(p,p)*18.0);
        float star=max(center,flare*0.72);
        float halo=pow(max(0.0,1.0-length(vUv)),2.2)*0.45*glowAmt;
        float a=clamp((star+halo)*op,0.0,1.0);
        if (a<0.006) discard;
        vec3 col=mix(tint,vec3(1.0),clamp(center*0.78+flare*0.32,0.0,1.0));
        outRgb=col*a;
        outA=clamp(star*0.88*op+halo*0.35*op,0.0,1.0);
    } else {
        // Circle sweeping light curtain (smooth vertical gradient fading away from leading ring)
        float t=vExtra.x>0.5?(vUv.y*0.5+0.5):(0.5-vUv.y*0.5);
        float grad=pow(clamp(t,0.0,1.0),2.4);
        float a=clamp(grad*op*(0.38+0.34*glowAmt),0.0,1.0);
        if (a<0.005) discard;
        vec3 col=mix(tint,vec3(1.0),pow(t,6.0)*0.22);
        outRgb=col*a;
        outA=a*0.55;
    }

    fragColor=vec4(outRgb,outA);
}
