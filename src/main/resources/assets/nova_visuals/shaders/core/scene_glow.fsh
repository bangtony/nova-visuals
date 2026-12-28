#version 330
#extension GL_ARB_separate_shader_objects : require
// The glow around bright light: what is bright becomes smaller and smaller pictures, and these are added up again, each a little softer.
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator; // 0 takes the bright parts, 1 makes smaller, 2 makes larger and 3 brings it into the picture, then from where on it is bright, how strong, and whether there are flares
    vec3 ModelOffset;
};
uniform sampler2D Scene;
#ifdef POUR
uniform sampler2D Flares; // half as fine as the picture
#endif
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;
vec3 look(vec2 at) {
    vec3 c=textureLod(Scene,at,0.).rgb;
    if (ColorModulator.x>.5) return c;
    float top=max(c.r,max(c.g,c.b)),over=max(top-ColorModulator.y,0.);
    return c*over*over/(over+.10)/max(top,1e-3);
}
/**
 * 1 2 1 in both directions around a place, 9 looks. The graphics card mixes neighbours on its own, so 4 looks between the right points
 * give exactly the same.
 */
vec3 tent(vec2 at,vec2 one) {
    vec2 p=at/one-.5,i=floor(p),t=p-i,a=(i-.5+(2.-t)/(3.-2.*t))*one,b=(i+1.5+t/(1.+2.*t))*one,w=(3.-2.*t)*.25;
    return mix(mix(textureLod(Scene,b,0.).rgb,textureLod(Scene,vec2(a.x,b.y),0.).rgb,w.x),mix(textureLod(Scene,vec2(b.x,a.y),0.).rgb,textureLod(Scene,a,0.).rgb,w.x),w.y);
}
void main() {
    vec2 at=texCoord,one=1./vec2(textureSize(Scene,0));
    if (ColorModulator.x>1.5) {
        vec3 c=tent(at,one)*ColorModulator.z;
        // Never quite white, so that what lies below stays visible.
        if (ColorModulator.x>2.5) c=.85*(1.-exp(-c));
#ifdef POUR
        // Both only take away from the dark, so it is the same whether they come one after the other or together.
        if (ColorModulator.w>.5) c=1.-(1.-c)*(1.-texelFetch(Flares,min(ivec2(gl_FragCoord.xy)/2,textureSize(Flares,0)-1),0).rgb);
#endif
        fragColor=vec4(c,1.);
        return;
    }
    vec3 c=(look(at+one*vec2(.5))+look(at-one*vec2(.5))+look(at+one*vec2(.5,-.5))+look(at+one*vec2(-.5,.5)))*.125
            +(look(at+one*vec2(1.5))+look(at-one*vec2(1.5))+look(at+one*vec2(1.5,-1.5))+look(at+one*vec2(-1.5,1.5)))*.125;
    fragColor=vec4(c,1.);
}