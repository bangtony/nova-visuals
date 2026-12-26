// What SceneLight tells about the light of a scene. It is the same for all of its steps.
#ifndef SUN_BLOCK
#define SUN_BLOCK DynamicTransforms
#endif
layout(std140) uniform SUN_BLOCK {
    mat4 ModelViewMat;   // [0] seconds, how strong the haze, the light in it and the lens flares are, [1] to [3] see sunlight.glsl
    mat4 TextureMat;     // [0] the size of the small pictures, how strong the bounced light is, from how far away it is the sky,
                         // [1] the haze, [2] what is left in dark corners, [1].w and [2].w where the cursor pulls the camera,
                         // [3] where the sun is in the picture, the color of its light as one number, how strong the glow is
    vec4 ColorModulator; // the lens: how wide and how high one block away is, and where its middle is
    vec3 ModelOffset;    // from the camera
} light_;
/** The middle of the point of the large picture that belongs to this place. The small pictures are half as large, so their points lie
 *  exactly between two of the large one: without this, rounding chooses now the one and now the other, and whole rows become dark. */
vec2 middle(vec2 at,vec2 size) { return (clamp(floor(at*size+.25),vec2(0.),size-1.)+.5)/size; }