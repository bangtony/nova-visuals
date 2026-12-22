layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
// One pearl: the aim in the hand, or a pearl in the air and the place where it fell.
// Written by PearlRenderer every frame, in this order.
layout(std140) uniform Pearl {
    vec4 Place[4];  // start of each leg relative to the camera, drag
    vec4 Speed[4];  // blocks per tick, first tick of the leg
    vec4 Hand;      // from the first point to the hand, ticks until the line joins the real path
    vec4 Normal;    // of the surface, style
    vec4 Color;     // red is -1 for RGB, clock
    vec4 Look;      // half of the line width, its growth with distance, glow, opacity
    vec4 State;     // AIM, FLY or FELL, tick of the pearl, revealed part, tick of the landing
    vec4 Land;      // place of the landing relative to the camera, seconds since then
    vec4 Beam;      // height, strength left, 1 if there is a surface, 0 or 1 + seconds since the beam began to rise
    vec4 Side;      // level direction across the path, size of the marker
    vec4 Mark;      // size set by the user, how far it has turned, its type, how much of it has appeared
    vec4 Turn;      // direction in the surface that the marker is drawn along
};
const float TAU=6.28318530718;
const float AIM=0.,FLY=1.,FELL=2.;
#define CLOCK Color.w
#define NOW State.y
#define END State.w
#define AGE Land.w
#define LIT (Beam.w-1.)
const int LINE=0,DASH=1,DOT=2,MARK=3,RING=4,GLOW=5,CORE=6,TUBE=7,WAVE=8;
// A negative red turns RGB on.
// RGB is light split by a prism: a red, a green and a blue ray, which are white where they meet.
const mat3 PRISM=mat3(1.,.07,.26, .06,1.,.40, .24,.26,1.);
const vec3 THIRDS=vec3(0.,2.0943951,4.1887902);
vec3 rainbow(float hue) {
    vec3 w=max(.5+.5*cos(6.2831853*hue-THIRDS),0.),c=PRISM*(w*sqrt(w));
    return c/max(max(c.r,c.g),c.b);
}
// How strong each ray is at x. They wind around each other, and one after another takes the lead.
vec3 braid(float x,float turn,float lead,float swing,float width,float px) {
    vec3 a=turn+THIRDS,d=x-swing*sin(a);
    float w=max(width,px*.8);
    return exp(-d*d/(w*w))*min(1.,.35+width/w)*(.8+.2*cos(a))*(.38+.62*(.5+.5*cos(lead-THIRDS)));
}
vec3 random3(float n) {
    vec3 p=fract(vec3(n+1.7)*vec3(.1031,.1030,.0973));
    p+=dot(p,p.yzx+33.33);
    return fract((p.xxy+p.yzz)*p.zyx);
}
