// Shared by everything on the arena of the kill effects, see KillStage: the numbers of the picture, the eclipse, the fires and the light.
// Everything is turned with the camera, so it always looks towards negative z. The height stays the height of the world.
#ifndef ARENA
#define ARENA DynamicTransforms
#endif
layout(std140) uniform ARENA {
    mat4 ModelViewMat;   // [0] seconds, the cosine and the sine of the turn, how bright the signs in the floor are, [1] to [3] see sunlight.glsl
    mat4 TextureMat;     // [0] the size of the picture, how strong the flash of a death is (below 0 when the body does not become embers), how old it is, [1] where the effect shines, how strong,
                         // [2] the second color of the effect, how much of the arena is charged by the hits, [3] the victim, from the middle of the arena, how close the cursor is to it
    vec4 ColorModulator; // the first color of the effect
    vec3 ModelOffset;    // from the camera
} arena_;
const float TAU=6.28318530718;
// There are three places: the arena below the eclipse, with TEST a room out of grey blocks, and with DOJO a courtyard at night. STAGE is the
// theatre of the emotes, see EmoteStage. Its numbers in TextureMat are: [0] nothing, how far the curtain stands apart, nothing, how far it is open,
// [1] as above, from the ring of lamps, [2] the places of the wheel, the one of this emote or -1, the angle of the first one, 1 while it is played.
// SHRINE is the pavilion of the totems and LAKE the first page of the Studio, see HallStage. Both are a HALL: [0] of TextureMat is how dark the scene
// is behind something else, how far the easel has come up, how far the stone in the middle is down, nothing.
#if defined(SHRINE) || defined(LAKE)
#define HALL
#endif
/** The height of the lake. Repeated in StudioLake. */
const float WATER=-3.;
/** Where the eclipse or the moon stands in the sky, in the world. Repeated in KillStage. */
#ifdef DOJO
const vec3 STAR=vec3(.0500,.0800,-.9955);
const float DISC=.066;
/** The four fires. Repeated in KillArena and KillDojo. */
const float BOWL_R=8.77,BOWL_Y=.86;
const vec3 BLAZE=vec3(1.,.55,.20),STARLIGHT=vec3(.62,.86,1.36),RIM=vec3(.42,.62,1.10);
#elif defined(STAGE)
const float BOWL_R=1.,BOWL_Y=0.;
const vec3 BLAZE=vec3(1.,.62,.28),STARLIGHT=vec3(1.62,1.50,1.28),RIM=vec3(.62,.52,.44);
#elif defined(SHRINE)
const vec3 STAR=vec3(.1900,.0800,-.9785);
const float DISC=.074,BOWL_R=1.,BOWL_Y=0.;
const vec3 BLAZE=vec3(1.,.62,.28),STARLIGHT=vec3(.78,1.16,1.36),RIM=vec3(.38,.62,.72);
#elif defined(LAKE)
const vec3 STAR=vec3(-.1195,.0697,-.9904);
const float DISC=.070,BOWL_R=1.,BOWL_Y=0.;
const vec3 BLAZE=vec3(1.,.62,.28),STARLIGHT=vec3(2.05,1.12,.62),RIM=vec3(1.,.55,.36);
#elif defined(TEST)
const vec3 STAR=vec3(-.4851,.7276,.4851);
const float DISC=.02,BOWL_R=1.,BOWL_Y=0.;
const vec3 BLAZE=vec3(0.),STARLIGHT=vec3(1.62,1.52,1.38),RIM=vec3(.34,.38,.44);
#else
const vec3 STAR=vec3(.0550,.1350,-.9893);
const float DISC=.083;
const float BOWL_R=8.30,BOWL_Y=1.45;
const vec3 BLAZE=vec3(.22,.72,1.),STARLIGHT=vec3(2.15,1.22,.66),RIM=vec3(1.,.56,.27);
#endif
float seconds() { return arena_.ModelViewMat[0].x; }
/** From the world to the picture and back. */
vec3 turned(vec3 p) { float c=arena_.ModelViewMat[0].y,s=arena_.ModelViewMat[0].z; return vec3(c*p.x-s*p.z,p.y,s*p.x+c*p.z); }
vec3 back(vec3 p) { float c=arena_.ModelViewMat[0].y,s=arena_.ModelViewMat[0].z; return vec3(c*p.x+s*p.z,p.y,c*p.z-s*p.x); }
float hash(float n) { return fract(sin(n*127.1+3.7)*43758.5453); }
float hash(vec2 p) {
    vec3 q=fract(p.xyx*.1031);
    q+=dot(q,q.yzx+33.33);
    return fract((q.x+q.y)*q.z);
}
float noise(vec2 p) {
    vec2 i=floor(p),f=p-i;
    f=f*f*(3.-2.*f);
    return mix(mix(hash(i),hash(i+vec2(1.,0.)),f.x),mix(hash(i+vec2(0.,1.)),hash(i+1.),f.x),f.y);
}
float cloud(vec2 p) {
    float sum=0.,power=.5;
    for (int i=0;i<5;i++) {
        sum+=noise(p)*power;
        p=mat2(1.62,1.18,-1.18,1.62)*p+7.3;
        power*=.5;
    }
    return sum;
}
mat2 turn(float a) { return mat2(cos(a),sin(a),-sin(a),cos(a)); }
/** A fire never burns evenly. */
float flicker(float own) { float t=seconds(); return .86+.09*sin(t*9.1+own*5.)+.05*sin(t*17.3+own*11.)+.05*sin(t*3.7+own*2.); }
vec3 bowl(int i) { float a=(float(i)*.25+.125)*TAU; return vec3(sin(a)*BOWL_R,BOWL_Y,cos(a)*BOWL_R); }
/** The light on something. The place and the normal are the ones of the picture, open is how much of the sky it sees. */
vec3 lit(vec3 n,vec3 p,float open,float sun) {
    vec3 way=normalize(arena_.ModelViewMat[3].xyz);
    float up=.5+.5*n.y;
    // The corona, the red sky, the lava far below on all sides, and a little light behind the camera.
    vec3 c=STARLIGHT*max(dot(n,way),0.)*sun;
#ifdef TEST
    // A bright day with a few clouds.
    c+=(vec3(.47,.52,.60)*(.40+.60*up)+vec3(.10,.095,.09)*max(-n.y,0.))*open;
#elif defined(STAGE)
    // The house light, the lamps at the edge of the stage from below, and what reaches the people in front of it.
    vec3 w=back(n),q=back(p);
    float hall=smoothstep(2.9,3.6,q.z);
    c+=vec3(.36,.335,.385)*(.42+.58*up)*mix(1.,.40,hall)*open;
    c+=vec3(.52,.34,.17)*(max(w.z,0.)*.80+max(-w.y,0.)*.45)*smoothstep(-16.,2.6,q.z)*(1.-hall)*open;
    c+=vec3(.95,.74,.58)*max(-w.z,0.)*hall*smoothstep(25.,3.,q.z)*open;
#elif defined(SHRINE)
    // The moon between the bamboo, the lanterns under the roof, and what comes back from the floor.
    vec3 w=back(n),q=back(p);
    float inside=smoothstep(-8.6,-5.6,q.z);
    c+=mix(vec3(.085,.150,.165)*(.45+.60*up),vec3(.225,.172,.140)*(.62+.38*up),inside)*open;
    c+=vec3(.26,.185,.125)*max(-w.y,0.)*inside*open;
    c+=vec3(.235,.215,.215)*max(w.z,0.)*inside*open;
#elif defined(LAKE)
    // The glowing sky behind everything, the violet one above, and a little light behind the camera.
    vec3 w=back(n);
    c+=(vec3(.235,.185,.310)*(.35+.65*up)+vec3(.44,.215,.130)*max(dot(n,normalize(vec3(way.x,.10,way.z))),0.)+vec3(.24,.120,.095)*max(-w.y,0.))*open;
    c+=vec3(.300,.245,.285)*max(w.z,0.)*open;
#elif defined(DOJO)
    // The night sky, the lanterns on all sides, and the pink of the trees.
    c+=(vec3(.135,.185,.330)*(.40+.60*up)+vec3(.12,.17,.30)*max(dot(n,normalize(vec3(way.x,.05,way.z))),0.)+vec3(.16,.075,.090)*(1.-abs(n.y)))*open;
    c+=vec3(.150,.155,.215)*max(n.z,0.)*open;
#else
    c+=(vec3(.265,.150,.160)*(.35+.65*up)+vec3(.30,.115,.055)*max(dot(n,normalize(vec3(way.x,.05,way.z))),0.))*open;
    vec2 out_=normalize(p.xz+1e-4);
    float rim=smoothstep(5.5,10.5,length(p.xz)),deep=exp(-max(p.y+6.6,0.)*.30);
    c+=vec3(1.25,.40,.10)*(max(-n.y,0.)*.50*mix(.35,1.,rim)+max(dot(n.xz,out_),0.)*(.10+.42*rim)+deep*.95);
    c+=vec3(.190,.185,.250)*max(n.z,0.)*open;
#endif
    // What the effect itself throws onto everything around it.
    if (arena_.TextureMat[1].w<=0.) return c;
    vec3 to=arena_.TextureMat[1].xyz-p;
    float far=dot(to,to);
    c+=arena_.ColorModulator.rgb*arena_.TextureMat[1].w*(max(dot(n,to)*inversesqrt(far+1e-3),0.)*.85+.15)/(.6+.55*far);
    return c;
}
/** The light of the fires for what moves. In the stones it is already there. */
vec3 bowls(vec3 n,vec3 p) {
    vec3 c=vec3(0.);
#if !defined(TEST) && !defined(STAGE) && !defined(HALL)
    for (int i=0;i<4;i++) {
        vec3 to=turned(bowl(i))-p;
        float far=dot(to,to);
        c+=BLAZE*max(dot(n,to)*inversesqrt(far),0.)*flicker(float(i))*7./(3.+far);
    }
#endif
    return c;
}
/** How much of the scene is left while something else is in front of it. */
#ifdef HALL
float seen_() { return 1.-arena_.TextureMat[0].x; }
#else
float seen_() { return 1.; }
#endif
/** Bright colors come softly to their end. */
vec3 calmed(vec3 c) { c=max(c,0.); return c*(1.+c*.12)/(1.02+c*.48)*seen_(); }
