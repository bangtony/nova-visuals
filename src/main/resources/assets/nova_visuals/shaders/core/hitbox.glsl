layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
struct Body {
    vec4 low;  // relative to the eye, how much of it is shown
    vec4 high; // how much it is aimed at
    vec4 look; // direction, height of the eyes, below 0 without a line
};
// Written by CustomHitbox every frame.
layout(std140) uniform Boxes {
    vec4 Color; // and the opacity
    vec4 Look;  // thickness, what a block of distance adds to it, style, fill
    Body Bodies[160];
};
const int SIDE=0,EDGE=1;
const float BOX=0.,CORNERS=1.,SOFT=2.;
