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
/** Sixteen different pairs of numbers from 0 to 1, for 4 x 4 points. scene_calm.fsh takes every one of them equally often, so nothing of
 *  this pattern is left: with random numbers one saw grain on everything that has one color. */
vec2 spread(vec2 pixel) {
    ivec2 k=ivec2(pixel)&3,a=k&1,b=k>>1;
    int p=2*a.x+3*a.y&3,q=2*b.x+3*b.y&3;
    return (vec2(4*p+q,4*q+p)+.5)/16.;
}
/** The middle of the point of the large picture that belongs to this place. The small pictures are half as large, so their points lie
 *  exactly between two of the large one: without this, rounding chooses now the one and now the other, and whole rows become dark. */
vec2 middle(vec2 at,vec2 size) { return (clamp(floor(at*size+.25),vec2(0.),size-1.)+.5)/size; }
/**
 * The same for a whole number of a point of the small picture, as a part of the lens: how far beside the middle it is, one block away. What does
 * not change is found out once for a picture: grow is one point of the large one, and odd is 1 where the large one has a point more than twice as many.
 */
struct Lens { vec2 grow,first,odd,edge; };
Lens lens(vec2 small_,vec2 large) {
    vec2 grow=2.*light_.ColorModulator.xy/large,odd=large-2.*small_;
    return Lens(grow,(light_.ColorModulator.zw-1.)*light_.ColorModulator.xy+1.5*grow,odd,.75*small_-.5);
}
vec2 beside(Lens l,vec2 k) { return (2.*k+l.odd*step(l.edge,k))*l.grow+l.first; }