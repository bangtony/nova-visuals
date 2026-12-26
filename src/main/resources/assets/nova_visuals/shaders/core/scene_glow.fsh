#version 330
#extension GL_ARB_separate_shader_objects : require
// The glow around bright light: what is bright becomes smaller and smaller pictures, and these are added up again, each a little softer.
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator; // 0 takes the bright parts, 1 makes smaller, 2 makes larger and 3 brings it into the picture, then from where on it is bright, how strong
    vec3 ModelOffset;
};
uniform sampler2D Scene;
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;
vec3 look(vec2 at) {
    vec3 c=textureLod(Scene,at,0.).rgb;
    if (ColorModulator.x>.5) return c;
    float top=max(c.r,max(c.g,c.b)),over=max(top-ColorModulator.y,0.);
    return c*over*over/(over+.10)/max(top,1e-3);
}
void main() {
    vec2 at=texCoord,one=1./vec2(textureSize(Scene,0));
    if (ColorModulator.x>1.5) {
        vec3 c=look(at)*4.+(look(at+one*vec2(1.,0.))+look(at-one*vec2(1.,0.))+look(at+one*vec2(0.,1.))+look(at-one*vec2(0.,1.)))*2.
                +look(at+one)+look(at-one)+look(at+one*vec2(1.,-1.))+look(at+one*vec2(-1.,1.));
        c*=ColorModulator.z/16.;
        // Never quite white, so that what lies below stays visible.
        if (ColorModulator.x>2.5) c=.85*(1.-exp(-c));
        fragColor=vec4(c,1.);
        return;
    }
    vec3 c=(look(at+one*vec2(.5))+look(at-one*vec2(.5))+look(at+one*vec2(.5,-.5))+look(at+one*vec2(-.5,.5)))*.125
            +(look(at+one*vec2(1.5))+look(at-one*vec2(1.5))+look(at+one*vec2(1.5,-1.5))+look(at+one*vec2(-1.5,1.5)))*.125;
    fragColor=vec4(c,1.);
}