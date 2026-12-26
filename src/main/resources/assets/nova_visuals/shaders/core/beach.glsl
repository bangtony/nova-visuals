// Shared by everything on the beach of the title screen, see BeachScene. It has the numbers of the picture, the shape of the coast,
// the waves, the wind and the light of the day, the evening and the night.
#ifndef BEACH
#define BEACH DynamicTransforms
#endif
layout(std140) uniform BEACH {
    mat4 ModelViewMat;   // [0] 1 when the sky has a show, how much it is evening, how much it is night, [1] to [3] see sunlight.glsl
    mat4 TextureMat;     // [0] seconds, 1 for the picture in the water, the size of the picture in pixels, [1] where the cursor pulls the camera, the player, its light
    vec4 ColorModulator; // the color of the player
    vec3 ModelOffset;    // from the camera
};
const float TAU=6.28318530718;
float seconds() { return TextureMat[0].x; }
float evening() { return ModelViewMat[0].y; }
float midnight() { return ModelViewMat[0].z; }
float daytime() { return max(0.,1.-evening()-midnight()); }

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

// ---- The coast ----
// The same numbers are in BeachScene.
#ifdef BAY
// The bay of the lobby, the same numbers are in LobbyBay: the sea lies behind the players, with a wooded cape on both sides of it.
float join_(float s,float r,float wide) {
    float k=clamp(.5+.5*(r-s)/wide,0.,1.);
    return mix(r,s,k)-wide*k*(1.-k);
}
/** Where the line of the water is. */
float coast(float x) { return -6.+.55*sin(x*.23+.6)+.25*sin(x*.61); }
/** How far it is to the sea, in blocks: above 0 in the water, below 0 on the sand. */
float shore(vec2 p) {
    float s=join_(coast(p.x)-p.y,(length((p-vec2(-25.,-24.))/vec2(13.5,16.))-1.)*13.5,5.);
    return join_(s,(length((p-vec2(27.,-35.))/vec2(13.,12.))-1.)*12.,4.);
}
float along(vec2 p) { return p.x; }
const float SEA=-.088;
/** Flat and at the height 0 where the players stand. */
float sand(vec2 p,float s) {
    if (s>0.) return SEA-.075*s-.0035*s*s;
    float side=max(0.,abs(p.x)-6.5),up=max(0.,-s-2.);
    return SEA+.088*smoothstep(0.,2.4,-s)+1.3*(1.-exp(-side*.14))*smoothstep(0.,4.,-s)+1.5*(1.-exp(-up*.2))*smoothstep(-9.,-13.,p.y)
        +.05*sin(p.x*1.1+p.y*.7)*smoothstep(1.5,4.,p.y);
}
#else
const vec2 ISLET=vec2(9.6,-10.5);
float coast(float z) { return 1.9+.62*z+21.*exp(-pow((z+43.)/8.5,2.))-70.*smoothstep(-51.,-63.,z); }
/** How far it is to the sea, in blocks: above 0 in the water, below 0 on the sand. The line where a calm sea would end is 0. */
float shore(vec2 p) {
    float s=(p.x-coast(p.y))*.85,r=length((p-ISLET)*vec2(.72,1.))-2.1;
    float k=clamp(.5+.5*(r-s)/2.4,0.,1.);
    return mix(r,s,k)-2.4*k*(1.-k);
}
/** How far along the coast. */
float along(vec2 p) { return p.x*.53-p.y*.85; }
const float SEA=-.088;
/** The height of the sand and of the ground of the sea. It is 0 where the player stands. */
float sand(vec2 p,float s) {
    float up=max(0.,-s-3.),islet=length((p-ISLET)*vec2(.72,1.));
    return s>0.?SEA-.075*s-.0035*s*s:SEA+.055*min(-s,3.)+1.5*(1.-exp(-up*.075))+.36*exp(-islet*islet*.55);
}
#endif

// ---- The waves ----
/** Every wave has a number. It comes from the sea, becomes higher, breaks, and runs up the sand when its time has come. */
const float EVERY=3.4,APART=5.2,BREAKS=.7;
float beat() { return seconds()/EVERY; }
float front(float n,float q) { return BREAKS+(n-beat())*APART+(.9*(noise(vec2(q*.16,n*3.7))-.5)+.35*(noise(vec2(q*.6,n*5.1))-.5))*clamp(n-beat(),0.,1.); }
float power(float n) { return .62+.62*hash(n*1.7+.3); }
/** How high the sea is above its calm level. */
float swell(float s,float q) {
    float n=floor((s-BREAKS)/APART+beat()),sum=0.;
    for (int i=0;i<2;i++) {
        float own=n+float(i),f=front(own,q),x=s-f;
        float high=(.035+.200*exp(-pow((f-3.6)/2.1,2.)))*power(own)*smoothstep(-.2,1.4,f)*(.70+.60*noise(vec2(q*.22,own*7.3)));
        sum+=high*(x<0.?exp(-x*x*3.6):exp(-x*x*.75));
    }
    return sum;
}
/** How far a wave has run up the sand, as a distance to the sea. Its peak is where it turns. */
float climb(float n,float q) {
    return .7+(1.0+2.2*hash(n*2.3+.7))+1.1*(noise(vec2(q*.30,n*5.3))-.5)+.60*(noise(vec2(q*.85,n*9.1))-.5)+.24*(noise(vec2(q*2.3,n*3.3))-.5);
}
/** Where the water of the wave ends, and how old the wave is, from 0 to 1. */
float reach(float n,float q,out float age) {
    age=clamp((beat()-n)*.5,0.,1.);
    return BREAKS-climb(n,q)*sin(3.14159*pow(age,.58));
}
/** The edge of the water. */
float edge(float q) {
    float n=floor(beat()),a,b;
    return min(reach(n,q,a),reach(n-1.,q,b));
}
/** The height of what one sees: the water, or the sand where no water is. */
float surface(vec2 p,float s,float q,float end) {
    float ground=sand(p,s);
    if (s<=end) return ground;
    return max(SEA+swell(s,q),ground+.030*(1.-exp(-(s-end)*3.)));
}

// ---- The wind ----
/** Mostly a light breeze. Now and then, never regularly, a gust comes from the sea and rolls over the beach. */
float gale(vec2 p,float t) {
    float roll=t*.21-p.x*.055+p.y*.035;
    return .30+.24*noise(vec2(t*.55-p.x*.12,p.y*.12+7.))+1.15*smoothstep(.52,.90,noise(vec2(roll,3.)))+.45*smoothstep(.55,.85,noise(vec2(roll*2.7,11.)));
}
float gust(vec2 p) { return gale(p,seconds()); }
/** How far the wind moves something that is so high above the ground: a stem gives way a little and swings back. */
vec2 lean(vec3 p) {
    float t=seconds(),k=clamp(p.y/7.,0.,1.3);
    float g=gust(p.xz);
    return k*k*vec2(g*(.21+.055*sin(t*1.27+p.x*.35)),g*.075*sin(t*1.03+p.z*.30+1.));
}

// ---- The light ----
// The directions are repeated in TitleStage, the third one is the light of the moon.
#ifdef BAY
const vec3 SUN=vec3(-.623,.744,.241),DUSK=vec3(-.300,.300,-.905);
const vec2 NOON=vec2(-.235,.262),LOW=vec2(-.150,.070),MOON=vec2(-.215,.235);
#else
const vec3 SUN=vec3(-.623,.744,.241),DUSK=vec3(.352,.302,-.886);
/** Where the evening sun and the moon stand in the picture of the sky. */
/** Where the sun stands by day: behind the ends of the leaves, so that it comes out when the camera moves. */
const vec2 NOON=vec2(-.235,.262);
const vec2 LOW=vec2(.225,.062),MOON=vec2(-.215,.235);
#endif
/** The light on a side: how free it is, how much sun reaches it, and what lamps bring. */
vec3 lit(vec3 n,float open,float sun,float lamp) {
    float up=.5+.5*n.y;
    vec3 day=vec3(1.26,1.10,.84)*max(dot(n,SUN),0.)*sun+(vec3(.60,.61,.68)*(.42+.58*up)+vec3(.36,.27,.16)*(1.-up))*open;
    vec3 low=vec3(1.30,.66,.27)*(pow(max(dot(n,DUSK),0.),.8)*mix(.06,1.,sun)+.14*max(n.x,0.))+(vec3(.58,.47,.52)*(.45+.55*up)+vec3(.20,.12,.10)*(1.-up))*open;
    vec3 dark=vec3(.26,.37,.58)*max(dot(n,normalize(vec3(-.40,.75,.20))),0.)*mix(.10,1.,sun)+vec3(.085,.125,.235)*(.45+.55*up)*open;
    float lamps=lamp*(evening()*.75+midnight()*1.35)*(.93+.07*sin(seconds()*9.+lamp*30.)*sin(seconds()*5.3));
    return day*daytime()+low*evening()+dark*midnight()+vec3(1.,.60,.26)*lamps;
}
/** The air in front of the horizon. */
vec3 haze() { return vec3(.60,.82,.95)*daytime()+vec3(.96,.70,.52)*evening()+vec3(.075,.125,.260)*midnight(); }
/** Bright light becomes white slowly. */
vec3 calmed(vec3 c) { return mix(c,.72+.30*(1.-exp(-(c-.72)/.30)),step(.72,c)); }