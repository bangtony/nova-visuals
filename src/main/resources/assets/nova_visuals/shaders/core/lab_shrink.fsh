#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D InSampler;
// The place on the board from its lower left corner, and the size of the board. Then how many samples each side of a pixel gets, and how much is missing from it.
layout(std140) uniform Numbers { vec4 place; vec4 board; };
layout(location=0) in vec2 uv;
layout(location=0) out vec4 fragColor;

void main() {
    vec2 at=(uv*board.xy-place.xy)/place.zw,one=1./place.zw;
    vec3 c=vec3(0.);
    int n=int(board.z+.5);
    for (int y=0;y<n;y++) for (int x=0;x<n;x++) c+=textureLod(InSampler,at+one*((vec2(x,y)+.5)/float(n)-.5),0.).rgb;
    fragColor=vec4(clamp(c/float(n*n),0.,1.),1.-board.w);
}
