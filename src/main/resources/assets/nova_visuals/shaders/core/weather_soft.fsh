#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D Mist;
layout(location=0) out vec4 fragColor;   // brightness times opacity, opacity, the distance, 1 where all neighbours are as far
// Mixes the small picture of the clumps once, so that weather_air.fsh needs a single look at it wherever there is no edge.
float distance1(vec4 v) { return (v.b*255.0+v.a)/25.5; }
void main() {
    ivec2 here=ivec2(gl_FragCoord.xy),last=textureSize(Mist,0)-1;
    float own=distance1(texelFetch(Mist,here,0)),most=0.0,all=0.0;
    vec2 sum=vec2(0.0);
    for (int i=0;i<9;i++) {
        ivec2 o=ivec2(i%3,i/3)-1;
        vec4 v=texelFetch(Mist,clamp(here+o,ivec2(0),last),0);
        float off=abs(distance1(v)-own),w=(o.x==0?0.75:0.125)*(o.y==0?0.75:0.125);
        most=max(most,off);
        w=(w+0.02)/(0.02+off*off*8.0);
        sum+=v.rg*vec2(v.g,1.0)*w;
        all+=w;
    }
    fragColor=vec4(sum/all,own*0.1,most<0.12?1.0:0.0);
}
