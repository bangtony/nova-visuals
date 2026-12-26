// Shared by everything around the small planet of the title screen, see SpaceScene: the numbers of the picture, where the galaxy, the sun
// and the other worlds are, and their light.
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;   // [0] 1 when the sky has a show, the last one is the lens, [1] to [3] see sunlight.glsl
    mat4 TextureMat;     // [0] seconds, 1 for a picture in the water, the size of the picture in pixels, [1] where the cursor pulls the camera
    vec4 ColorModulator;
    vec3 ModelOffset;    // from the camera
};
const float TAU=6.28318530718;
float seconds() { return TextureMat[0].x; }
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
mat2 turn(float a) { return mat2(cos(a),sin(a),-sin(a),cos(a)); }

#ifdef CAMP
// ---- The camp of the lobby, the same numbers are in LobbyCamp ----
/** The planet is larger, and flat where the players stand. */
const float ROUND=26.,PLAIN_R=4.5;
const vec2 STAR=vec2(.300,.215);
const vec3 SUN=vec3(.430,.520,-.738);
/** A world like the earth, and how its light comes. */
const vec3 GIANT=vec3(-30.5,10.8,-94.),GIANT_SUN=vec3(.8000,.4193,.4293),MOON_AT=vec3(11.,18.5,-95.);
const float GIANT_R=14.;
const float AWAY=1600.,WIDE=230.,SPIN=.0085;
const vec3 HEART=vec3(.050,.125,-1.)*AWAY;
const vec3 ALONG=vec3(.9160,.4010,0.),UPON=vec3(-.1953,.4461,-.8733),ABOVE=vec3(-.3500,.8000,.4870);
#elif defined(MIRAGE)
// ---- The mirror below a galaxy in the lobby, the same numbers are in LobbyMirage ----
const float ROUND=26.;
const vec2 STAR=vec2(.02,.15);
/** The heart of the galaxy gives the light. */
const vec3 SUN=vec3(.10,.42,-.90);
const vec3 GIANT=vec3(0.,-900.,-94.),GIANT_SUN=vec3(.8087,.5806,-.0933),MOON_AT=vec3(0.,-900.,0.);
const float GIANT_R=1.;
const float AWAY=1600.,WIDE=430.,SPIN=.0085;
const vec3 HEART=vec3(.000,.150,-1.)*AWAY;
const vec3 ALONG=vec3(.9603,-.2788,0.),UPON=vec3(.2127,.7327,-.6456),ABOVE=vec3(.1800,.6200,.7630);
#else
const vec3 MOON_AT=vec3(58.,5.5,-93.);
/** The planet: repeated in SpaceScene. Its top is where the player stands. */
const float ROUND=16.;
/** Where the sun is in the sky, and where its light comes from. The second one is repeated in TitleStage. */
const vec2 STAR=vec2(-.330,.205);
const vec3 SUN=vec3(-.460,.505,-.730);
/** The world with the ring, how large it is, and its light. */
const vec3 GIANT=vec3(-47.,11.,-94.),GIANT_SUN=vec3(.8087,.5806,-.0933);
const float GIANT_R=12.;

// ---- The galaxy: a disc very far away, one side of it is nearer than the other. Everything is counted from the camera. ----
const float AWAY=1600.,WIDE=370.,SPIN=.0085;
const vec3 HEART=vec3(.250,.158,-1.)*AWAY;
/** Its two directions and what is above it: it leans towards the camera and to the right. */
const vec3 ALONG=vec3(.9394,-.3429,0.),UPON=vec3(.2195,.6012,-.7684),ABOVE=vec3(.2634,.7215,.6403);
#endif
/** The moon drifts a little. */
vec3 moon() { return MOON_AT+vec3(2.5*sin(seconds()*.017),1.2*sin(seconds()*.023+1.),0.); }
/** The place on it that one sees in a direction: how far from its middle, 1 at its edge. */
vec2 onto(vec2 d) {
    vec3 way=vec3(d,-1.);
    float k=dot(way,ABOVE);
    if (k>-1e-4) return vec2(9.);
    vec3 q=way*(dot(HEART,ABOVE)/k)-HEART;
    return turn(-seconds()*SPIN)*vec2(dot(q,ALONG),dot(q,UPON))/WIDE;
}
/** The other way: a place on it, and how high above it. */
vec3 from(vec2 p,float high) {
    p=turn(seconds()*SPIN)*p*WIDE;
    return HEART+ALONG*p.x+UPON*p.y+ABOVE*(high*WIDE);
}
/** The way out of the shadow of the giant, for its ring: 0 in the dark. */
float freed(vec3 q) {
    float a=dot(q,GIANT_SUN);
    return a>0.?1.:smoothstep(GIANT_R*.93,GIANT_R*1.03,length(q-GIANT_SUN*a));
}
/** On the night side it is darker as well, not only in the shadow itself. */
float dusk(vec3 q) {
    // What counts is what one sees behind it: in front of the night side it is dark, and beside it as well.
    vec3 eye=-ModelOffset,way=normalize(q+GIANT-eye),o=eye+way*dot(GIANT-eye,way)-GIANT;
    float r=length(o)/GIANT_R;
    vec3 n=r<1.?o/GIANT_R-way*sqrt(1.-r*r):o/(r*GIANT_R);
    return mix(.035,1.,smoothstep(-.10,.50,dot(n,GIANT_SUN)))*mix(.16,1.,freed(q));
}
/** How dense the ring is, from its inner edge at 0 to the outer one at 1. Repeated in SpaceScene. */
float ringed(float k) {
    float wide=smoothstep(0.,.05,k)*smoothstep(1.,.96,k)*(1.-smoothstep(.012,.0,abs(k-.605)-.040))*(1.-.75*smoothstep(.006,.0,abs(k-.860)-.008));
    return wide*(k<.60?.55+.45*smoothstep(.05,.40,k):.62)*(.72+.28*sin(k*41.+2.*sin(k*17.)));
}
/** How the giant leans. Its ring lies in the plane that is flat before. */
vec3 lean(vec3 p) {
    p.yz=turn(.34)*p.yz;
    p.xy=turn(.30)*p.xy;
    return p;
}
vec3 upright(vec3 p) {
    p.xy=turn(-.30)*p.xy;
    p.yz=turn(-.34)*p.yz;
    return p;
}
/** Bright light becomes white slowly. */
vec3 calmed(vec3 c) { return mix(c,.72+.30*(1.-exp(-(c-.72)/.30)),step(.72,c)); }