// Everything about one Chidori. Places are blocks from the feet of the player at the kill. See ChidoriStage.prepare.
layout(std140) uniform Chidori {
    mat4 ToClip;
    vec4 Eye;     // the camera, the depth range of the device
    vec4 Right;   // the axes of the picture, seconds
    vec4 Up;      // , how much wider than high it is
    vec4 Light;   // the light at this place, seconds since the hand has gone into the body, below 0 before that
    vec4 Ball;    // the heart of the lightning in the hand, its radius, 0 for none
    vec4 Power;   // how strongly it shines, how much of the current is in the victim, seconds since the discharge, seconds since it was lit
    vec4 Way;     // the way of the blow, the height of the ground at the victim
    vec4 Shown;   // the one who does it, seconds since the arm was pulled out, the victim, how much of everything is there
    vec4 Place;   // in the Studio which place it is, from 1, and where the light comes from there
    vec4 Contact; // where the hand goes into the body, a number of this scene
    vec4 Ground;  // the color of the ground, how much of the victim has gone
    vec4 Sight;   // seconds since the eyes have opened, how far they are open, the turn of the pupils, how strongly they shine
    vec4 Film;    // how dark the world is, how white the picture, how fast it runs, how far the own lids are closed
    vec4 Feet;    // the height of the ground at the one who does it, 1 for a look out of their eyes, 1 where the scene has shadows of its own, seconds since the run began
    vec4 EyeR;    // the red eyes, how much of each one sees
    vec4 EyeL;
    vec4 Trail[20]; // where the lightning was, the newest first
    vec4 Rows[72];
};
float hash(vec3 p) {
    p=fract(p*0.1031);
    p+=dot(p,p.zyx+31.32);
    return fract((p.x+p.y)*p.z);
}
float hash(float n) { return hash(vec3(n,n*0.37+3.1,n*1.71+7.7)); }
float noise(vec2 p) {
    vec2 i=floor(p),f=p-i;
    f=f*f*(3.0-2.0*f);
    return mix(mix(hash(vec3(i,1.0)),hash(vec3(i+vec2(1.0,0.0),1.0)),f.x),mix(hash(vec3(i+vec2(0.0,1.0),1.0)),hash(vec3(i+1.0,1.0)),f.x),f.y);
}
// The light of the hand on something that looks that way.
vec3 boltLight(vec3 place,vec3 n) {
    if (Power.x<=0.0) return vec3(0.0);
    vec3 to=Ball.xyz-place;
    float far=dot(to,to);
    float s=Power.x*(0.22+0.78*max(dot(n,to)*inversesqrt(far+1e-4),0.0))*0.85/(0.22+1.25*far);
    // Even the hand itself keeps its color.
    return vec3(0.26,0.62,1.45)*1.5*s/(1.0+s);
}
