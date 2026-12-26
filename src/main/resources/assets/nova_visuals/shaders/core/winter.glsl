// Shared by the blocks and the sparks of the winter on the title screen, see WinterScene. It has the numbers of the picture, the
// programs of the lamps, and the ways of everything that travels.
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;   // [0] 1 when the sky has a show
    mat4 TextureMat;     // [0] seconds, 1 for the picture in the ice, the size of the picture in pixels, [1] 0, 0, the player, its light
    vec4 ColorModulator; // the own color, and which colors the lamps have
    vec3 ModelOffset;    // from the camera
};
const float TAU=6.28318530718;
const vec2 TREE_AT=vec2(5.5,-11.);
const float TREE_TOP=7.4,TREE_FOOT=.95,TRACK=5.;
float hash(float n) { return fract(sin(n*127.1+3.7)*43758.5453); }
float seconds() { return TextureMat[0].x; }

// ---- The lamps ----
vec3 palette(float n) {
    int i=int(mod(n,5.)),set=int(ColorModulator.a+.5);
    if (set==1) return i==0?vec3(1.,.62,.20):i==1?vec3(1.,.80,.42):i==2?vec3(1.,.90,.66):i==3?vec3(1.,.52,.14):vec3(1.,.72,.30);
    if (set==2) return i==0?vec3(.42,.76,1.):i==1?vec3(.82,.94,1.):i==2?vec3(.26,.52,1.):i==3?vec3(.62,.54,1.):vec3(.40,1.,.95);
    if (set==3) return mix(ColorModulator.rgb,vec3(1.),i==0?0.:i==1?.45:i==2?.12:i==3?.70:.25);
    return i==0?vec3(1.,.15,.20):i==1?vec3(.20,1.,.40):i==2?vec3(.20,.52,1.):i==3?vec3(1.,.70,.20):vec3(1.,.28,.85);
}
/** One of the five shows of a garland. */
vec3 program(float n,float which,float t) {
    // Every lamp glows for itself.
    if (which<.5) return palette(n)*(.60+.45*sin(t*(1.2+1.7*hash(n))+n*2.4));
    // Light runs along it and leaves a tail.
    if (which<1.5) return palette(n)*(.20+1.05*pow(fract(t*.60-n/14.),2.6));
    // The colors flow.
    if (which<2.5) {
        float k=n*.13-t*1.1,i=floor(k);
        return mix(palette(i),palette(i+1.),smoothstep(.25,.75,k-i))*.95;
    }
    // Every second one in turn.
    if (which<3.5) {
        float s=.5+.5*sin(t*3.4+mod(n,2.)*TAU*.5);
        return palette(n)*(.18+.92*s*s);
    }
    // All of them, with white flashes.
    return palette(n)*.70+vec3(.75)*step(.955,hash(n+floor(t*8.)*17.));
}
vec3 lamp(float n,float group) {
    float t=seconds();
    float part=t/9.+group*.41+.25,which=floor(part),over=smoothstep(.90,1.,part-which);
    vec3 c=program(n,mod(which,5.),t);
    return over>0.?mix(c,program(n,mod(which+1.,5.),t),over):c;
}
/** The light of the whole tree, which changes slowly. */
vec3 glowOfTree() {
    float k=seconds()*.45,i=floor(k);
    return mix(palette(i),palette(i+1.),smoothstep(.1,.9,k-i));
}

// ---- The tree ----
float cone(float y) { return .07+4.*pow(clamp((TREE_TOP-y)/(TREE_TOP-TREE_FOOT),0.,1.),.92); }

// ---- The ways ----
/** Where a car of the train is on its circle. It drives to the right in front of the tree. */
float driven(float t,float car) { return 2.2-t*.25+car*.194; }
/** Santa circles the tree, high behind it and lower in front. A place along his way, and which way is forward there. */
vec3 circled(float along,out vec3 on) {
    float t=seconds(),a=2.6-t*.40-along/7.6;
    on=normalize(vec3(9.*sin(a),1.75*cos(a),-6.2*cos(a)));
    return vec3(1.8+9.*cos(a),5.85-1.75*sin(a)+.22*sin(a*3.+t*.21)+.09*sin(t*1.7+along*.5)-60.*(1.-ModelViewMat[0].x),-11.+6.2*sin(a));
}
// ---- Fireworks ----
const int ROCKETS=4;
/** When it was lit, in seconds, and its number. Below 0 when there is none this time. */
vec2 rocket(int slot) {
    float every=7.3+1.9*float(slot),k=seconds()/every+hash(float(slot)+.5),n=floor(k);
    float own=n*7.+float(slot);
    return vec2(hash(own+5.)<.78 && ModelViewMat[0].x>.5?(k-n)*every:-1.,own);
}
const float RISE=1.15;
vec3 rocketAt(float own) {
    float x=hash(own+1.)*2.-1.;
    return vec3(x<0.?-5.-13.*abs(x):15.+6.*x,9.+4.3*hash(own+2.),-27.);
}
vec3 rocketColor(float own) {
    float h=hash(own+3.);
    return h<.2?vec3(1.,.35,.40):h<.4?vec3(.45,1.,.55):h<.6?vec3(.45,.70,1.):h<.8?vec3(1.,.78,.35):vec3(.95,.45,1.);
}
/** How bright they make the night right now. */
vec3 flashes() {
    vec3 sum=vec3(0.);
    for (int i=0;i<ROCKETS;i++) {
        vec2 r=rocket(i);
        float after=r.x-RISE;
        if (after>0. && after<2.) sum+=rocketColor(r.y)*exp(-after*3.2)*smoothstep(0.,.05,after);
    }
    return sum;
}