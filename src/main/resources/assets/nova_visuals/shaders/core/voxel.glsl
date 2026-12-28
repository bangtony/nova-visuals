// What stands in front of the blocks on the page of the totems and on the first page of the Studio: things out of pixels, the canvas and the cards. See HallStage.
layout(std140) uniform Projection { mat4 ProjMat; };
// view: from the scene to the eye, without the tilt, as arena.glsl has it. tone: the color of the page, seconds. wave: seconds since the last ring of light, nothing, how far the canvas has opened.
// more[0]: the circle of the change of the theme on the page, and whether it is light around it; more[1]: whether it is light inside, how far all stand in rows;
// more[2]: the brush: pixel, size, mirrored; more[3]: its color and how much of it is there
layout(std140) uniform Stage { mat4 view; mat4 more; vec4 tone; vec3 wave; } stage_;
// model: the place in the scene. rest[0]: how much it shines itself, how much its side of the pixels glows.
// shape: cell of the picture, how far it has burst, how much smaller its pixels are, the gap between them. state: under the brush, flash, darkness.
// Of a card: rest[0]: the pointer on it, how much it is there, how far it steps back for another one; rest[1]: the tail of the pointer. shape: its color, how much the pointer is on it. state: half of its size in units of the page, how bright
layout(std140) uniform DynamicTransforms { mat4 model; mat4 rest; vec4 shape; vec3 state; } item_;

const vec2 PAGE=vec2(1701.,1269.);
const ivec2 CELLS=ivec2(8,6);
/** As in arena.glsl. */
const float WATER=-3.;

float hash(vec2 p) { return fract(sin(dot(p,vec2(127.1,311.7)))*43758.5453); }
/** 1 where the page is light. The place comes as clip coordinates. */
float lit(vec4 clip) {
    vec2 at=(clip.xy/clip.w*vec2(.5,-.5)+.5)*PAGE;
    float r=stage_.more[0].z;
    if (r<=0.) return stage_.more[0].w;
    return mix(stage_.more[1].x,stage_.more[0].w,smoothstep(r-.6,r+.6,distance(at,stage_.more[0].xy)));
}
/** 1 for the pixels of the picture that the brush would paint. */
float brushed(ivec2 cell) {
    vec4 b=stage_.more[2];
    if (stage_.more[3].w<=0. || b.x<0.) return 0.;
    ivec2 from=ivec2(b.xy);
    int size=int(b.z);
    bool in_=all(greaterThanEqual(cell,from)) && all(lessThan(cell,from+size));
    ivec2 other=ivec2(31-cell.x,cell.y);
    bool too=b.w>.5 && all(greaterThanEqual(other,from)) && all(lessThan(other,from+size));
    return in_ || too?stage_.more[3].w:0.;
}
/** From the scene to the picture. The lake shows the same upside down. */
vec4 seen(vec3 world) {
#ifdef MIRRORED
    world.y=2.*WATER-world.y;
#endif
    return ProjMat*(stage_.view*vec4(world,1.));
}
