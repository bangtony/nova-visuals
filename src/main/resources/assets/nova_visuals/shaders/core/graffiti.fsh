#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D Art;
layout(location=0) in vec2 uv;
layout(location=1) flat in vec2 info;
layout(location=0) out vec4 fragColor;

void main() {
    vec2 cell=vec2(mod(info.x,8.),floor(info.x/8.));
    vec4 ink=texture(Art,(cell+clamp(uv,.004,.996))/vec2(8.,5.));
    float t=info.y;
    float grit=fract(sin(dot(floor(uv*180.),vec2(12.9898,78.233)))*43758.5453);
    float edge=t*2.35-.13-uv.x+.085*sin(uv.y*12.)+.12*(grit-.5);
    float alpha=t<0.?smoothstep(0.,2.,-t):smoothstep(-.06,.06,edge);
    float shine=.06+.10*pow(max(0.,cos(uv.x*5.-max(0.,t)*3.)),6.);
    if (t>=0. && abs(edge)<.08 && grit>.86)
        ink+=vec4(.54,.72,.84,.85)*(1.-ink.a)*(1.-abs(edge)/.08);
    fragColor=vec4(ink.rgb*(1.+shine),ink.a)*alpha;
}
