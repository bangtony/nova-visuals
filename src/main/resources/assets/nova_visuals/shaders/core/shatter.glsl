layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
// One enemy. Written by ShatterRenderer every frame, in this order.
layout(std140) uniform Shatter {
    vec4 Parts[144];  // three rows for each part of the model
    vec4 Grow[12];    // how far the glass stands off each part, in pixels of the skin. See shatter.vsh for armor
    vec4 Impacts[8];  // place on the resting model, age
    mat4 Memory;      // to the picture of the enemy taken at its last moment
    vec4 Core;        // RGB, style
    vec4 Edge;        // RGB, glow
    vec4 Offset;      // to the camera, seconds since the death
    vec4 State;       // damage, opacity, brightness of the place, clock
    vec4 Sun;         // direction, strength
    vec4 Burst;       // depth range of the device, light on blocks, hold time or vortex strength, lifetime
    vec4 Screen;      // size of one pixel, impacts, flash
    vec4 View;        // xyz: orthographic view direction, w: orthographic
    vec4 Middle;      // light or singularity centre, light reach
    vec4 Lamps[5];    // places that shine, strength
};
const float TAU=6.28318530718;
vec3 random3(float n) {
    vec3 p=fract(vec3(n+1.7)*vec3(.1031,.1030,.0973));
    p+=dot(p,p.yzx+33.33);
    return fract((p.xxy+p.yzz)*p.zyx);
}
vec3 spectrum(float t) { return clamp(1.5-abs(fract(t+vec3(0.,.333,.667))*6.-3.)*.75,0.,1.); }

float horizon(float age) {
    return .192*smoothstep(0.,.16,age)*(1.-smoothstep(.76,.985,age));
}


vec3 riftNormal() {
    vec3 n=vec3(View.x,0.,View.z);
    return dot(n,n)<.0001?vec3(0.,0.,1.):normalize(n);
}
vec3 riftRight() { return cross(vec3(0.,1.,0.),riftNormal()); }
vec3 riftOffset() { return -.76*riftNormal()+.15*riftRight()+vec3(0.,.10,0.); }
