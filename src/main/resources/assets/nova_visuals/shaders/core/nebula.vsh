#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(location=0) out vec3 direction;
layout(location=1) flat out vec4 skyParams;
layout(location=2) flat out vec3 starColor;
layout(location=3) flat out vec4 lowerBand;
layout(location=4) flat out vec4 middleBand;
layout(location=5) flat out vec4 upperBand;
layout(location=6) flat out vec4 zenith;
layout(location=7) flat out vec4 horizonTint;
layout(location=8) flat out vec4 optical;
layout(location=9) flat out vec4 geometryParams;
layout(location=10) flat out vec4 dynamics;
layout(location=11) flat out vec2 orientation;
layout(location=12) flat out vec3 observer;

vec3 unpackColor(float raw) {
    int n=int(raw);
    return vec3(n>>16,(n>>8)&255,n&255)/255.0;
}
vec2 controls(float raw) {
    return vec2(floor(raw/1024.0),mod(raw,1024.0)-64.0);
}

void main() {
    vec2 corner=vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2)*2.0-1.0;
    gl_Position=vec4(corner,0.0,1.0);
    // The sky is infinitely far away. Unproject clip x,y,w with view-space
    // w=0, retaining FOV and camera rotation but no per-step translation.
    mat3 angular=mat3(ProjMat[0].xyw,ProjMat[1].xyw,ProjMat[2].xyw);
    vec3 view=inverse(angular)*vec3(corner,1.0);
    direction=transpose(mat3(ModelViewMat))*view;
    skyParams=ColorModulator;
    starColor=skyParams.z==1.0?unpackColor(TextureMat[3].w):ModelOffset;
    observer=ModelOffset;
    vec2 light=controls(TextureMat[1].y);
    vec2 chroma=controls(TextureMat[1].w);
    vec2 structure=controls(TextureMat[2].z);
    vec2 motion=controls(TextureMat[3].y);
    vec2 medium=controls(TextureMat[3].z);
    // Both passes use the same integrated clock. Rate changes preserve phase.
    const float AURORA_RATE=6.0;
    lowerBand=vec4(unpackColor(TextureMat[0].x),TextureMat[3].x*AURORA_RATE);
    middleBand=vec4(unpackColor(TextureMat[0].y),structure.x);
    upperBand=vec4(unpackColor(TextureMat[0].z),medium.y);
    zenith=vec4(unpackColor(TextureMat[0].w),chroma.x*.01);
    horizonTint=vec4(unpackColor(TextureMat[1].x),chroma.y*.01);
    optical=vec4(light,controls(TextureMat[1].z))*.01;
    geometryParams=vec4(controls(TextureMat[2].x),controls(TextureMat[2].y))*.01;
    dynamics=vec4(controls(TextureMat[2].w),motion.x,medium.x)*.01;
    orientation=radians(vec2(structure.y,motion.y));
}
