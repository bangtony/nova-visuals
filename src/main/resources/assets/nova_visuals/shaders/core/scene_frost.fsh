#version 330
#extension GL_ARB_separate_shader_objects : require
// What stands behind a pane of frosted glass, at a quarter of the size. What stands before the glass is left out, or it would have a halo
// in it. The last number is how much of a place counts.
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator; // from which distance on it counts, or the direction in points and how wide the blur is
    vec3 ModelOffset;
};
uniform sampler2D Scene;
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;
#ifdef BEHIND
uniform sampler2D Depth;
/** Four points at once. The distance is .05/depth, so a larger depth is nearer. */
vec4 look(vec2 at) {
    vec2 half_=.5/vec2(textureSize(Depth,0));
    float near=max(max(textureLod(Depth,at+half_,0.).r,textureLod(Depth,at-half_,0.).r),
            max(textureLod(Depth,at+half_*vec2(1.,-1.),0.).r,textureLod(Depth,at+half_*vec2(-1.,1.),0.).r));
    return near>.05/ColorModulator.x?vec4(0.):vec4(textureLod(Scene,at,0.).rgb,1.);
}
void main() {
    vec2 one=1./vec2(textureSize(Scene,0));
    fragColor=(look(texCoord+one)+look(texCoord-one)+look(texCoord+one*vec2(1.,-1.))+look(texCoord+one*vec2(-1.,1.)))*.25;
}
#else
void main() {
    // Two points with every look, between them where their weights want it.
    vec2 way=ColorModulator.xy/vec2(textureSize(Scene,0));
    float wide=ColorModulator.z,k=-.5/(wide*wide),total=1.;
    vec4 sum=textureLod(Scene,texCoord,0.);
    int count=int(min(ceil(wide*1.4),16.));
    for (int i=0;i<count;i++) {
        float d=1.+2.*float(i),a=exp(d*d*k),b=exp((d+1.)*(d+1.)*k),w=a+b;
        vec2 off=way*(d+b/w);
        sum+=(textureLod(Scene,texCoord+off,0.)+textureLod(Scene,texCoord-off,0.))*w;
        total+=2.*w;
    }
    fragColor=sum/total;
}
#endif
