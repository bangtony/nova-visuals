#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(location=0) in vec3 spot;
layout(location=1) in vec4 face;
layout(location=2) flat in vec4 tile;
layout(location=0) out vec4 fragColor;

const vec3 GREEN=vec3(0.140,0.930,0.500), YELLOW=vec3(1.000,0.810,0.200), ORANGE=vec3(1.000,0.500,0.170), RED=vec3(1.000,0.220,0.330);

// From 0, close or likely, to 1. The colors flow into each other.
vec3 zone(float t) {
    vec3 color=mix(GREEN,YELLOW,smoothstep(0.10,0.46,t));
    color=mix(color,ORANGE,smoothstep(0.46,0.70,t));
    return mix(color,RED,smoothstep(0.68,0.94,t));
}

void main() {
    if (tile.y<0.004) discard;
    float time=TextureMat[0].w, strong=TextureMat[1].w;
    float far=length(spot);
    vec3 color=mix(zone((far-1.2)/8.6), zone(1.0-tile.x/0.5), TextureMat[2].y);
    color=mix(color, TextureMat[1].rgb, TextureMat[2].z);
    // A quiet wave of light runs away from the player.
    float ring=far-mod(time*3.4,21.0)+2.0, wave=exp(-ring*ring*0.42);

    float alpha;
    if (tile.w>0.5) {
        // The border: a curtain of light at the height of the feet, with a fine line in it.
        float high=spot.y-0.03;
        float slope=max(fwidth(high),1e-4);
        float line=clamp((max(0.022,0.7*slope)-abs(high))/slope+0.5,0.0,1.0);
        alpha=strong*0.85*exp(-abs(high)*1.25)*(1.0-smoothstep(1.4,2.6,abs(high)));
        alpha=max(alpha,line*min(0.95,strong+0.40));
        color=mix(color,vec3(1.0),0.25*line);
    } else {
        // Rounded glass, as everywhere in the menu.
        const float curve=0.20;
        vec2 near=min(face.xy,face.zw-face.xy);
        vec2 corner=max(curve-near,0.0);
        float inside=curve-length(corner)+max(min(near.x,near.y)-curve,0.0);
        vec2 slope=max(fwidth(face.xy),vec2(1e-5));
        float pixel=0.5*(slope.x+slope.y);
        float cover=clamp(inside/pixel+0.5,0.0,1.0);
        float wide=max(0.050,1.30*pixel), thin=mix(0.50,1.0,clamp(0.050/wide,0.0,1.0));
        float line=clamp((wide-inside)/pixel+0.5,0.0,1.0)*thin;
        float glow=exp(-inside*6.5);
        float fill=strong*(0.66+0.85*glow+0.55*wave);
        alpha=max(line*min(0.96,strong*0.70+0.52+0.25*wave),fill)*cover;
        color=mix(color,vec3(1.0),0.20*line+0.16*wave);
        // Fresh tiles are brighter for a moment.
        alpha*=1.0+0.45*(1.0-tile.z);
    }
    alpha=min(alpha*tile.y*ColorModulator.a,0.96);
    if (alpha<0.004) discard;
    fragColor=vec4(color*ColorModulator.rgb,alpha);
}