layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
// One way of an arrow, see Prediction.write. All places are relative to the eye.
layout(std140) uniform Shot {
    vec4 Points[64]; // and how much closer to the eye the point is drawn
    vec4 Color;      // and the opacity
    vec4 Look;       // thickness, what a block of distance adds to it, style, seconds
    vec4 Mark;       // the place that is hit, the size of the mark
    vec4 Normal;     // of the surface, how much of the mark is shown
    vec4 Turn;       // a direction on the surface, 1 in the preview
    vec4 Low;        // of the box, how much of it is shown
    vec4 High;
};
const int LINE=0,MARK=1,EDGE=2;
