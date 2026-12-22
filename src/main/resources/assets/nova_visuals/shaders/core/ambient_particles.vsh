#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(location=0) out vec2 uv;
layout(location=1) flat out vec4 tint;
layout(location=2) flat out float shape;

vec3 seed(float i) {
    vec3 p=fract(i*vec3(.1031,.1030,.0973));
    p+=dot(p,p.yzx+33.33);
    return fract((p.xxy+p.yzz)*p.zyx);
}

void main() {
    int idx=gl_VertexIndex%4;
    vec2 corner=vec2(idx==1||idx==2?1.0:-1.0,idx>=2?1.0:-1.0);
    float id=float(gl_VertexIndex/4);
    vec3 r=seed(id+11.0);
    vec3 b=seed(id+1447.0);
    float mode=TextureMat[0][0];
    float t=ColorModulator.w*.78;
    float phase=b.y*6.2831853+t*(.46+.6*b.z);
    vec3 velocity=vec3(.24,.08,-.19);
    if (mode>.5) velocity=mode<1.5?vec3(.06,1.05,0):vec3(.30,-1.65,.12);
    vec3 drift=(.24+.38*b.x)*vec3(sin(phase),cos(phase*.82),cos(phase));
    vec3 center=48.0*r+t*(.66+.6*b.x)*velocity+drift;
    vec3 v=mod(center-ModelOffset+24.0,48.0)-24.0;
    float d=length(v);
    // Keep real parallax, but fade out close particles before they whip past the lens.
    float fade=smoothstep(3.,6.75,d)*(1.0-smoothstep(16.5,23.7,d));
    vec3 view=mat3(ModelViewMat)*v;
    float radius=(.0675+.132*b.y)*smoothstep(2.8,6.,d);
    shape=mode>1.5?0.0:(mode>.5?.65:b.z);
    float rotation=mode>1.5?0.0:phase*.4;
    float c=cos(rotation),s=sin(rotation);
    uv=corner;
    view.xy+=mat2(c,-s,s,c)*corner*radius;
    gl_Position=ProjMat*vec4(view,1.0);
    tint=vec4(ColorModulator.rgb,fade*(.64+.36*sin(phase*1.8)));
}
