#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection {
    mat4 ProjMat;
};
layout(std140) uniform TargetEspData {
    vec4 Center;    // xyz=relative world center (feet), w=height
    vec4 ViewRight; // xyz=camera right, w=radius
    vec4 ViewUp;    // xyz=camera up, w=time
    vec4 Color;     // rgb=base color, a=opacity
    vec4 Params;    // x=mode (0..5), y=size, z=glow, w=rainbow(0/1)
    vec4 Extra;     // x=appear (0..1), y=hurt (0..1), z=squareSpin, w=unused
};

layout(location=0) out vec2 vUv;
layout(location=1) out float vAlpha;
layout(location=2) out float vHue;
layout(location=3) out vec2 vExtra; // x=param along strip / phase, y=secondary
layout(location=4) flat out int vKind;

const float TAU=6.28318530718;
const float PI=3.14159265359;

void hide() {
    vUv=vec2(0.0);
    vAlpha=0.0;
    vHue=0.0;
    vExtra=vec2(0.0);
    vKind=0;
    gl_Position=vec4(0.0,0.0,-2.0,1.0);
}

// Builds a camera-facing billboard quad centered at pos.
void billboard(vec3 pos, vec3 right, vec3 up, vec2 corner, float halfW, float halfH) {
    vUv=corner;
    vec3 wp=pos+right*(corner.x*halfW)+up*(corner.y*halfH);
    gl_Position=ProjMat*vec4(wp,1.0);
}

// Builds a rotated billboard quad centered at pos.
void billboardRot(vec3 pos, vec3 right, vec3 up, vec2 corner, float halfSize, float ang) {
    float cs=cos(ang), sn=sin(ang);
    vec2 r=vec2(corner.x*cs-corner.y*sn, corner.x*sn+corner.y*cs);
    vUv=corner;
    vec3 wp=pos+(right*r.x+up*r.y)*halfSize;
    gl_Position=ProjMat*vec4(wp,1.0);
}

// Connects two 3D points a->b with a camera-facing ribbon segment.
void ribbonSeg(vec3 a, vec3 b, vec3 toCam, vec2 corner, float halfWidth) {
    vec3 dir=b-a;
    float len=length(dir);
    if (len<1e-4) { hide(); return; }
    dir/=len;
    vec3 side=cross(dir,toCam);
    float sLen=length(side);
    side=sLen>1e-4?side/sLen:vec3(0.0,1.0,0.0);
    vec3 p=mix(a,b,corner.x*0.5+0.5)+side*(corner.y*halfWidth);
    vUv=corner;
    gl_Position=ProjMat*vec4(p,1.0);
}

// Vertical cylinder curtain quad between angle a0 and a1 at heights y0..y1.
void curtainQuad(vec3 base, float rad, float a0, float a1, float y0, float y1, vec2 corner) {
    float ang=mix(a0,a1,corner.x*0.5+0.5);
    float y=mix(y0,y1,corner.y*0.5+0.5);
    vec3 p=base+vec3(cos(ang)*rad,y,sin(ang)*rad);
    vUv=corner;
    gl_Position=ProjMat*vec4(p,1.0);
}

// Computes position along a tilted 3D ellipse orbit.
vec3 orbitPos(float ang, float rad, float tilt, float yaw) {
    float lx=cos(ang)*rad;
    float lz=sin(ang)*rad;
    float ly=lz*sin(tilt);
    float rz=lz*cos(tilt);
    float cy=cos(yaw), sy=sin(yaw);
    return vec3(lx*cy-rz*sy, ly, lx*sy+rz*cy);
}

void main() {
    int vid=gl_VertexIndex;
    int quad=vid/6;
    int cornerIdx=vid%6;
    vec2 c=cornerIdx==0?vec2(-1.0,-1.0):cornerIdx==1?vec2(1.0,-1.0):cornerIdx==2?vec2(1.0,1.0)
          :cornerIdx==3?vec2(-1.0,-1.0):cornerIdx==4?vec2(1.0,1.0):vec2(-1.0,1.0);

    int mode=int(round(Params.x));
    float size=Params.y;
    float time=ViewUp.w;
    float appear=Extra.x;
    float hurt=Extra.y;
    float r=ViewRight.w;
    float h=Center.w;
    vec3 base=Center.xyz;
    vec3 right=ViewRight.xyz;
    vec3 up=ViewUp.xyz;
    vec3 toCam=normalize(cross(right,up));

    if (appear<0.005) { hide(); return; }

    float scaleIn=0.72+0.28*appear;
    r*=scaleIn;
    float hitBoost=1.0+hurt*0.14;
    vExtra=vec2(0.0);
    vKind=0;
    vAlpha=appear;
    vHue=0.0;

    if (mode==0) {
        // Ghosts: exact restored 3 orbiting spiraling trails of glowing circular orbs (3 x 16 = 48 quads)
        if (quad>=48) { hide(); return; }
        int ghost=quad/16;
        int idx=quad%16;
        float t=time*2.3-float(idx)*0.09+float(ghost)*2.0943951;
        float elev=h*(0.52+0.32*sin(t*0.85+float(ghost)*1.1));
        float rad=r*(0.92+0.12*sin(t*1.6))*hitBoost;
        vec3 pos=base+vec3(cos(t)*rad,elev,sin(t)*rad);
        float fade=1.0-float(idx)/16.0;
        float qSize=(0.06+0.14*fade)*size;
        vKind=7;
        vAlpha=appear*fade*fade;
        vHue=float(ghost)*0.12+float(idx)*0.02+time*0.25;
        billboard(pos,right,up,c,qSize,qSize);
    } else if (mode==1) {
        // Circle: sleek sweeping scanner halo ring + trailing translucent light curtain (48 skirt + 48 ring = 96 quads)
        float phase=time*1.85;
        float s=sin(phase);
        float cs=cos(phase);
        // Smoothly ease near top/bottom turnaround
        float wave=0.5+0.5*(s*(1.12-0.12*s*s));
        float elev=clamp(wave,0.03,0.97)*h;
        float dirSign=cs>=0.0?1.0:-1.0; // trail always follows behind direction of travel
        float trailLen=h*(0.16+0.26*abs(cs))*(0.7+0.3*size);
        float rad=r*(1.04+0.03*sin(time*3.0))*hitBoost;

        if (quad<48) {
            // Trailing light curtain behind the sweeping ring
            float a0=float(quad)*(TAU/48.0)+time*0.4;
            float a1=float(quad+1)*(TAU/48.0)+time*0.4;
            float yEdge=elev;
            float yTail=clamp(elev-dirSign*trailLen,0.0,h);
            float y0=dirSign>0.0?yTail:yEdge;
            float y1=dirSign>0.0?yEdge:yTail;
            vKind=6; // gradient curtain (top/bottom based on vExtra.x)
            float shimmer=0.80+0.20*sin(a0*2.0-time*3.2);
            vAlpha=appear*0.72*shimmer;
            vHue=float(quad)/48.0+time*0.18;
            vExtra=vec2(dirSign>0.0?1.0:0.0,0.0); // 1=bright at top (+1), 0=bright at bottom (-1)
            curtainQuad(base,rad,a0,a1,y0,y1,c);
        } else {
            // Crisp glowing leading scanner ring edge
            int seg=quad-48;
            float a0=float(seg)*(TAU/48.0)+time*0.4;
            float a1=float(seg+1)*(TAU/48.0)+time*0.4;
            vec3 p0=base+vec3(cos(a0)*rad,elev,sin(a0)*rad);
            vec3 p1=base+vec3(cos(a1)*rad,elev,sin(a1)*rad);
            float shimmer=0.72+0.28*sin(a0*3.0-time*4.2);
            vKind=4;
            vAlpha=appear*shimmer;
            vHue=float(seg)/48.0+time*0.18;
            vExtra=vec2(1.0,1.0); // y=1 means solid continuous bright ring
            ribbonSeg(p0,p1,toCam,c,(0.068+0.022*hurt)*size);
        }
    } else if (mode==2) {
        // Square: clean, compact, chunky glowing 4-bracket diamond right on target's torso (matches user's reference!)
        if (quad>0) { hide(); return; }
        vec3 center=base+vec3(0.0,h*0.58,0.0)+toCam*(r*0.78);
        float breathe=1.0+0.04*sin(time*2.4)-hurt*0.09;
        // Oversized billboard quad so the outer neon bloom fades strictly to zero before the quad edges.
        float mainSize=r*1.48*size*breathe*scaleIn;
        float rot=Extra.z;
        vKind=1;
        vAlpha=appear;
        vHue=time*0.22;
        vExtra=vec2(hurt,time);
        billboardRot(center,right,up,c,mainSize,rot);
    } else if (mode==3) {
        // Orbit: dual tilted smooth 3D orbital rings with racing comets + glint stars (2x40 ribbons + 16 stars/sparks = 96 quads)
        if (quad<80) {
            int ring=quad/40;
            int idx=quad%40;
            float tilt=ring==0?0.52:-0.52;
            float yaw=time*(ring==0?0.35:-0.28);
            float a0=float(idx)*(TAU/40.0);
            float a1=float(idx+1)*(TAU/40.0);
            float rad=r*(ring==0?1.15:1.05)*hitBoost;
            vec3 p0=base+vec3(0.0,h*0.53,0.0)+orbitPos(a0,rad,tilt,yaw);
            vec3 p1=base+vec3(0.0,h*0.53,0.0)+orbitPos(a1,rad,tilt,yaw);
            float cometAng=time*(ring==0?2.6:-2.2)+float(ring)*1.8;
            float dist1=mod(cometAng-a0+TAU*10.0,TAU)/TAU;
            float dist2=mod(cometAng+PI-a0+TAU*10.0,TAU)/TAU;
            float trail=max(exp(-dist1*5.2),exp(-dist2*5.2));
            vKind=4;
            vAlpha=appear*(0.16+0.84*trail);
            vHue=float(ring)*0.32+float(idx)/40.0+time*0.22;
            vExtra=vec2(0.35+0.65*trail,1.0);
            ribbonSeg(p0,p1,toCam,c,(0.032+0.055*trail)*size);
        } else if (quad<84) {
            // 4 bright orbiting diamond comet heads (2 per ring)
            int q=quad-80;
            int ring=q/2;
            int orb=q%2;
            float tilt=ring==0?0.52:-0.52;
            float yaw=time*(ring==0?0.35:-0.28);
            float cometAng=time*(ring==0?2.6:-2.2)+float(ring)*1.8+float(orb)*PI;
            float rad=r*(ring==0?1.15:1.05)*hitBoost;
            vec3 pos=base+vec3(0.0,h*0.53,0.0)+orbitPos(cometAng,rad,tilt,yaw);
            vKind=5;
            vAlpha=appear;
            vHue=float(ring)*0.32+float(orb)*0.15+time*0.22;
            billboardRot(pos,right,up,c,0.22*size,time*3.2+float(q));
        } else if (quad<88) {
            // Soft outer halo behind each comet head
            int q=quad-84;
            int ring=q/2;
            int orb=q%2;
            float tilt=ring==0?0.52:-0.52;
            float yaw=time*(ring==0?0.35:-0.28);
            float cometAng=time*(ring==0?2.6:-2.2)+float(ring)*1.8+float(orb)*PI;
            float rad=r*(ring==0?1.15:1.05)*hitBoost;
            vec3 pos=base+vec3(0.0,h*0.53,0.0)+orbitPos(cometAng,rad,tilt,yaw);
            vKind=0;
            vAlpha=appear*0.62;
            vHue=float(ring)*0.32+float(orb)*0.15+time*0.22;
            billboard(pos,right,up,c,0.34*size,0.34*size);
        } else {
            hide();
        }
    } else if (mode==4) {
        // Rings: 3 concentric harmonic gyroscope rings with smooth shimmer (3 x 32 = 96 quads)
        int ring=quad/32;
        int idx=quad%32;
        float rPhase=time*1.9+float(ring)*(TAU/3.0);
        float a0=float(idx)*(TAU/32.0)+time*(ring==1?-1.35:1.2);
        float a1=float(idx+1)*(TAU/32.0)+time*(ring==1?-1.35:1.2);
        float tilt=(ring==0?0.18:ring==1?-0.32:0.42)*sin(time*0.85+float(ring)*1.9);
        float yaw=time*(ring==1?0.5:-0.4)+float(ring)*1.1;
        float elev=h*(0.24+0.58*(0.5+0.5*sin(rPhase)));
        float rad=r*(0.88+0.22*(0.5+0.5*cos(rPhase)))*hitBoost;
        vec3 p0=base+vec3(0.0,elev,0.0)+orbitPos(a0,rad,tilt,yaw);
        vec3 p1=base+vec3(0.0,elev,0.0)+orbitPos(a1,rad,tilt,yaw);
        float shimmer=0.45+0.55*pow(0.5+0.5*sin(a0*2.0-time*3.5+float(ring)*2.0),2.0);
        vKind=4;
        vAlpha=appear*shimmer;
        vHue=float(ring)*0.22+float(idx)/32.0+time*0.20;
        vExtra=vec2(0.5+0.5*shimmer,1.0);
        ribbonSeg(p0,p1,toCam,c,(0.042+0.025*shimmer)*size);
    } else {
        // Ribbons: double vertical helical silk ribbons + rising sparks (2x44 + 8 = 96 quads)
        if (quad<88) {
            int rib=quad/44;
            int idx=quad%44;
            float f0=float(idx)/44.0;
            float f1=float(idx+1)/44.0;
            float a0=f0*TAU*1.65+time*2.1+float(rib)*PI;
            float a1=f1*TAU*1.65+time*2.1+float(rib)*PI;
            float y0=f0*h*1.04;
            float y1=f1*h*1.04;
            float r0=r*(0.90+0.16*sin(f0*TAU+time*2.4))*hitBoost;
            float r1=r*(0.90+0.16*sin(f1*TAU+time*2.4))*hitBoost;
            vec3 p0=base+vec3(cos(a0)*r0,y0,sin(a0)*r0);
            vec3 p1=base+vec3(cos(a1)*r1,y1,sin(a1)*r1);
            float taper=sin(f0*PI);
            float pulse=0.55+0.45*sin(f0*10.0-time*5.2+float(rib)*PI);
            vKind=4;
            vAlpha=appear*(0.15+0.85*taper)*pulse;
            vHue=f0*0.55+float(rib)*0.32+time*0.22;
            vExtra=vec2(taper,1.0);
            ribbonSeg(p0,p1,toCam,c,(0.028+0.072*taper)*size);
        } else {
            // 8 rising glowing diamond motes around the helix
            int m=quad-88;
            int rib=m/4;
            float age=fract(time*0.65+float(m%4)*0.25+float(rib)*0.5);
            float ang=age*TAU*1.65+time*2.1+float(rib)*PI;
            float rad=r*(1.05+0.15*sin(age*TAU))*hitBoost;
            vec3 pos=base+vec3(cos(ang)*rad,age*h*1.08,sin(ang)*rad);
            float fade=sin(age*PI);
            vKind=5;
            vAlpha=appear*fade*0.92;
            vHue=age*0.55+float(rib)*0.32+time*0.22;
            billboardRot(pos,right,up,c,(0.055+0.055*fade)*size,time*2.8+float(m));
        }
    }
}
