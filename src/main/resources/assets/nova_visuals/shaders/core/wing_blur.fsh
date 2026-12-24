#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator; // xy: one texel along this pass, z: reach in texels
    vec3 ModelOffset;
};
uniform sampler2D InSampler;
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;
// The same broad and narrow falloffs as the trail halo, normalized so the
// wing color is preserved. The fourth power gives exp2(-36*r*r).
vec2 weights(vec2 r) {
    vec2 wide=exp2(-9.*r*r);
    vec2 narrow=wide*wide;
    return (.34*wide+.24*narrow*narrow)*(1.-smoothstep(.72,1.,r));
}
void main() {
    vec2 stepUV=ColorModulator.xy;
    float reach=max(ColorModulator.z,1.);
    // Wing fragments are opaque and the clear color is transparent black.
    // Sample neighboring texels as a weighted pair in one bilinear fetch.
    vec4 sum=.58*texture(InSampler,texCoord);
    float total=.58;
    for(float i=1.;i<reach;i+=2.) {
        vec2 w=weights(vec2(i,i+1.)/reach);
        float pair=w.x+w.y;
        if(pair<.0001) break;
        vec2 offset=stepUV*(i+w.y/pair);
        sum+=pair*(texture(InSampler,texCoord-offset)+texture(InSampler,texCoord+offset));
        total+=2.*pair;
    }
    fragColor=sum/total;
}
