#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;     // [0] seconds, how bright, how much has come, 1 for upside down, [1] how many pixels are shown, how dark the corners are
    vec4 ColorModulator;
    vec3 ModelOffset;
};
uniform sampler2D Scene;
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;

vec3 scene(vec2 at) { return textureLod(Scene,at,0.).rgb; }

float hash(vec2 p) {
    vec3 q=fract(p.xyx*.1031);
    q+=dot(q,q.yzx+33.33);
    return fract((q.x+q.y)*q.z);
}
void main() {
    // A picture for the menu is painted upside down.
    vec2 place=vec2(texCoord.x,TextureMat[0].w>0.?1.-texCoord.y:texCoord.y),screen=place*2.-1.;
    // The picture is larger than the screen. Every pixel is the middle of all that lies in it, which is smooth and still sharp.
    vec2 one=1./TextureMat[1].xy,a=one*vec2(.33,.12),b=one*vec2(-.12,.33);
    vec3 c=.25*(scene(place+a)+scene(place-a)+scene(place+b)+scene(place-b));
    vec3 n=scene(place+vec2(0.,one.y)),s=scene(place-vec2(0.,one.y)),e=scene(place+vec2(one.x,0.)),w=scene(place-vec2(one.x,0.));
    // A little clearer, but never brighter or darker than what is around it.
    c=clamp(c+(c-.25*(n+s+e+w))*.55,min(c,min(min(n,s),min(e,w))),max(c,max(max(n,s),max(e,w))));
    // Deeper shadows and clearer lights.
    c=min(c,1.);
    c=mix(c,c*c*(3.-2.*c),.30);
    vec2 edge=screen*vec2(.44,.46);
    c*=1.-.62*TextureMat[1].z*dot(edge,edge);
    // Darker at the top, so that the buttons and the name of the game stay readable.
    c*=1.-.20*smoothstep(.70,1.,screen.y);
    float come=TextureMat[0].z;
    c=mix(vec3(.020,.026,.075),c,come);
    // Brighter or darker without a hard white.
    c=1.-pow(max(1.-min(c,1.),0.),vec3(TextureMat[0].y));
    c+=(hash(gl_FragCoord.xy+fract(TextureMat[0].x)*61.)+hash(gl_FragCoord.yx+7.)-1.)/255.;
    fragColor=vec4(max(c,0.),1.);
}