// Everything about one Rasengan. Places are blocks from the feet of the player at the kill. See RasenganStage.write.
layout(std140) uniform Rasengan {
    mat4 ToClip;
    vec4 Eye;     // the camera, the depth range of the device
    vec4 Right;   // the axes of the picture, seconds
    vec4 Up;      // , how much wider than high it is
    vec4 Light;   // the light at this place, seconds since the ball has met the body, below 0 before that
    vec4 Ball;    // the middle of the ball, its radius, 0 for none
    vec4 Power;   // how strongly it shines, how deep it is in the body, seconds since the victim was thrown away, seconds since the ball is ready
    vec4 Way;     // the way of the blow, the height of the ground at the victim
    vec4 Shown;   // the one who does it, the clone, the victim, how much of everything is there
    vec4 Place;   // in the Studio which place it is, from 1, and where the light comes from there
    vec4 Contact; // where the ball goes into the body, a number of this scene
    vec4 Ground;  // the color of the ground, how much of the victim has gone
    vec4 Sun;     // where the light of the smoke comes from, how fast the picture runs
    vec4 Feet;    // the turn of the gathering power, a flash over the picture, 1 where the scene has shadows of its own
    vec4 Clouds[6];  // smoke and dust: the middle, how far it goes
    vec4 Ages[6];    // how old it is, how dense, 1 for dust, a number of its own
    vec4 Trail[20];  // where the ball was, the newest first, how much of it one still sees
    vec4 Flight[20]; // where the victim was, the newest first
    vec4 Rows[108];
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
// The light of the ball on something that looks that way.
vec3 ballLight(vec3 place,vec3 n) {
    if (Power.x<=0.0) return vec3(0.0);
    vec3 to=Ball.xyz-place;
    float far=dot(to,to);
    return vec3(0.30,0.66,1.25)*Power.x*(0.28+0.72*max(dot(n,to)*inversesqrt(far+1e-4),0.0))*0.62/(0.16+1.5*far);
}
