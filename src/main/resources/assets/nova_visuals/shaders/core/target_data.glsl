// Everything about the light around a target. TargetRenderer.java writes it once for a frame. All places are in blocks.
layout(std140) uniform TargetData {
    mat4 Clip;
    mat4 Inverse;
    vec4 Center;     // the feet seen from the camera, the height
    vec4 ViewRight;  // the right of the camera, the radius
    vec4 ViewUp;     // the top of the camera, the time
    vec4 Color;      // the color, the opacity
    vec4 Params;     // the style, the size, the glow, 1 for the rainbow
    vec4 Extra;      // how far it has come, the turn of the square, the hue
    vec4 More;       // the range of the depth, the strength of the light, how bright the place is, where the sparks begin
    vec4 Area;       // the part of the screen with the effect
    vec4 Blow;       // after a blow: how much larger it is, how fast it grows, how fast it turns, its flash
    vec4 Waves;      // the age of the waves of the last two blows, the power of all lamps
    vec4 Rings[15];  // for each ring its middle and radius, its first axis and its comet, its second axis. The last two are the waves
    vec4 Points[66]; // the tails of the ghosts, then the sparks. From the feet, with their power
    vec4 Lamps[6];   // what lights the blocks. From the feet, with its power
    vec4 Hues[2];    // the hues of the lamps
};
const float TAU=6.28318530718;

vec3 hsv(float hue) {
    return clamp(abs(fract(hue+vec3(0.0,2.0/3.0,1.0/3.0))*6.0-3.0)-1.0,0.0,1.0);
}
// The rainbow, or one color that gets a little lighter and darker on its way.
vec3 tint(float hue) {
    if (Params.w>0.5) return mix(vec3(1.0),hsv(Extra.z+hue),0.86);
    return mix(Color.rgb*0.94,vec3(1.0),0.20*(0.5+0.5*sin(TAU*(hue+Extra.z*4.0))));
}
// A place on the line of sight, by its depth.
vec3 at(vec4 ray,float z) {
    vec4 p=ray+z*Inverse[2]*More.x;
    return p.xyz/max(p.w,1e-7);
}
vec4 sight(vec2 screen) { return Inverse*vec4(screen,1.0-More.x,1.0); }
