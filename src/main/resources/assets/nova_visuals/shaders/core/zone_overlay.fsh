#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location=0) in vec4 color;
layout(location=1) in vec4 face;
layout(location=2) flat in vec4 look;
layout(location=0) out vec4 fragColor;

void main() {
    // A tile of the floor has round corners, a volume meets its neighbours in sharp ones.
    float curve=max(face.z,face.w)<1.5?0.17:0.0;
    vec2 near=min(face.xy,face.zw-face.xy);
    vec2 corner=max(curve-near,0.0);
    float inside=curve>0.0?curve-length(corner)+max(min(near.x,near.y)-curve,0.0):min(near.x,near.y);
    vec2 slope=max(fwidth(face.xy),vec2(1e-5));
    float pixel=curve>0.0?0.5*(slope.x+slope.y):near.x<near.y?slope.x:slope.y;
    float cover=clamp(inside/pixel+0.5,0.0,1.0);
    // Far away the outline stays a little wider than a pixel and gets softer instead.
    float wide=max(look.z,1.35*pixel),thin=mix(0.45,1.0,clamp(look.z/wide,0.0,1.0));
    float line=clamp((wide-inside)/pixel+0.5,0.0,1.0)*thin;
    float light=look.w*exp(-inside*(curve>0.0?5.5:1.15));
    float alpha=max(line*look.y,look.x*(0.62+1.5*light));
    alpha=min(alpha*cover*color.a,0.96);
    if (alpha<0.004) discard;
    fragColor=vec4(mix(color.rgb,vec3(1.0),0.16*line),alpha);
}
