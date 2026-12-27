#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D Noise;
layout(location=0) in vec2 place;
layout(location=1) flat in vec4 form;
layout(location=2) flat in vec4 press;
layout(location=3) flat in float kind;
layout(location=0) out vec4 fragColor;   // how far inside, half at the edge, how deep, when, 1 for a place without snow

float box(vec2 p,vec2 middle,vec2 half_) {
    vec2 q=abs(p-middle)-half_;
    return length(max(q,0.0))+min(max(q.x,q.y),0.0);
}
void main() {
    if (kind>1.5) {
        fragColor=vec4(0.0);
        return;
    }
    if (kind>0.5) {
        // A block has gone or come. Its place begins without snow.
        if (max(abs(place.x),abs(place.y))>0.5) discard;
        fragColor=vec4(0.0,0.0,press.w,1.0);
        return;
    }
    // The sole and the heel, two plain shapes like the leg of a player. Each print has its own proportions.
    vec4 own=fract(form.w*vec4(7.31,13.17,23.71,41.93));
    float l=form.y,w=form.z,shift=(own.x-0.5)*0.34*w+(own.x<0.5?-0.10:0.10)*w;
    vec2 sole=vec2(l*(0.29+0.08*own.y)+press.z*0.5,w*(0.44+0.07*own.z)),heel=vec2(l*(0.22+0.07*own.w),w*(0.27+0.10*own.y));
    float d=min(box(place,vec2(l*0.5-sole.x,0.0),sole),box(place,vec2(heel.x-l*0.5,shift),heel));
    d+=0.010*(textureLod(Noise,place*1.3+form.w*vec2(7.1,3.7),0.0).r-0.5);
    float inside=0.5-d/0.11;
    if (inside<=0.0) discard;
    fragColor=vec4(min(inside,1.0),press.x,press.w,0.0);
}
