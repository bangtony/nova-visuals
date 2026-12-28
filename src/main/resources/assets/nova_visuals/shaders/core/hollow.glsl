// Everything about one Hollow Purple. Places are blocks from the feet of the player at the kill. See HollowStage.prepare.
layout(std140) uniform Hollow {
    mat4 ToClip;
    vec4 Eye;    // the camera, the depth range of the device
    vec4 Right;  // the axes of the picture, seconds
    vec4 Up;     // , how much wider than high it is
    vec4 Light;  // the light at this place, seconds since the shot, below 0 before it
    vec4 Blue;   // the three balls: the place and the radius, 0 for none
    vec4 Red;
    vec4 Core;
    vec4 Burst;  // where the purple one bursts, seconds since then
    vec4 Power;  // how much it has gathered, seconds since the blue and the red one have touched, since the purple one was born, how large it is in flight
    vec4 Way;    // the way of the shot, the height of the ground at the victim
    vec4 Shown;  // the one who does it, seconds since the ball has met the victim, the victim, how much of everything is there
    vec4 Place;  // in the Studio which place it is, from 1, and where the light comes from there
    vec4 From;   // where the flight begins, a number of this scene
    vec4 Fly;    // how high it flies, how far it has gone, how much of the furrow is there, how large the end is
    vec4 Ground; // the color of the ground, how much of the victim has gone by itself
    vec4 Film;   // how dark the world is, how white the picture, 1 for a film, 1 where the picture may flash
    vec4 Feet;   // the height of the ground at the one who does it, 1 for a look out of their eyes, 1 where the scene has shadows of its own, how far the eyes burn
    vec4 Merge;  // where both balls meet, seconds until the purple one is born
    vec4 EyeR;   // the eyes, how much of each one sees
    vec4 EyeL;
    vec4 Drop;   // the clock of the film while both balls are one drop, below 0 for none, the way of the camera around it as sine and cosine, where the red sky ends
    vec4 Bite;   // how far beside the victim the ball flies, how far away the victim stands, 1 for blood, how much the picture shakes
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
/** The same as noise(vec2(x,row)) for a whole row, for half the price. */
float noise(float x,float row) {
    float i=floor(x),f=x-i;
    return mix(hash(vec3(i,row,1.0)),hash(vec3(i+1.0,row,1.0)),f*f*(3.0-2.0*f));
}
float noise(vec3 p) {
    vec3 i=floor(p),f=p-i;
    f=f*f*(3.0-2.0*f);
    return mix(mix(mix(hash(i),hash(i+vec3(1,0,0)),f.x),mix(hash(i+vec3(0,1,0)),hash(i+vec3(1,1,0)),f.x),f.y),
               mix(mix(hash(i+vec3(0,0,1)),hash(i+vec3(1,0,1)),f.x),mix(hash(i+vec3(0,1,1)),hash(i+vec3(1,1,1)),f.x),f.y),f.z);
}
float shine(vec4 ball,vec3 place,vec3 n,float near,float strong) {
    if (ball.w<=0.0) return 0.0;
    vec3 to=ball.xyz-place;
    // Behind its skin a ball gives no more light than on it.
    float far=max(dot(to,to)-ball.w*ball.w*0.8,0.0);
    return strong*(0.25+0.75*max(dot(n,to)*inversesqrt(dot(to,to)+1e-4),0.0))/(near+far);
}
/** Where that is in the picture. */
vec2 on(vec3 p,out float big) {
    vec4 q=ToClip*vec4(p,1.0);
    // How large a block is there, in halves of the height of the picture.
    big=q.w>0.05?length(vec3(ToClip[0].y,ToClip[1].y,ToClip[2].y))/q.w:0.0;
    return q.w>0.05?q.xy/q.w*vec2(Up.w,1.0):vec2(0.0);
}
/** How many blocks away something of this depth is, out of the matrix. Not above 0 for nothing at all. */
float away(float depth) {
    vec4 z=vec4(ToClip[0].z,ToClip[1].z,ToClip[2].z,ToClip[3].z),w=vec4(ToClip[0].w,ToClip[1].w,ToClip[2].w,ToClip[3].w);
    float a=dot(z.xyz,w.xyz)/dot(w.xyz,w.xyz);
    return (z.w-a*w.w)/(1.0-Eye.w+depth*Eye.w-a);
}
/** While the star waits in a film, violet smoke hides the world behind the one who holds it: how much of what has this depth. */
float smoked(float depth) {
    if (Film.z<0.5 || Core.w<=0.0 || Light.w>=0.0) return 0.0;
    float far1=away(depth),there=distance(Eye.xyz,Core.xyz);
    return (far1<=0.0?1.0:smoothstep(there+1.6,there+2.4,far1))*smoothstep(0.0,0.10,Power.z);
}
/** Before the shot there is no ball in the hand, only a star. A ring leaves it every so many seconds. */
const float RING=0.64;
/** How strong the star is: it flares up with each ring and sinks back to a spark. Shortly before the shot it is at its largest, then nearly gone. */
float star() {
    float age=mod(Power.z,RING),s=0.24+0.76*smoothstep(0.0,0.05,age)*(1.0-smoothstep(0.28,0.52,age));
    s+=1.0*exp(-Power.z*5.0);
    s=mix(s,2.1,smoothstep(-0.62,-0.55,Light.w)*(1.0-smoothstep(-0.46,-0.36,Light.w)));
    s=mix(s,0.20,smoothstep(-0.38,-0.31,Light.w));
    return s*(0.92+0.08*hash(floor(Right.w*24.0)));
}
/** What the balls throw on something that looks that way. */
vec3 ballLight(vec3 place,vec3 n) {
    float big=Core.w*Core.w;
    vec3 c=vec3(0.10,0.34,1.30)*shine(Blue,place,n,0.16,0.20)+vec3(1.30,0.16,0.12)*shine(Red,place,n,0.16,0.20)
          +vec3(0.95,0.26,1.45)*shine(Core,place,n,0.16+0.5*big,(0.16+0.42*Power.x)*(1.0+2.4*big)*(Light.w<0.0?0.30:1.0))
          +(Burst.w>0.0?vec3(0.95,0.30,1.50)*exp(-Burst.w*1.5)*22.0*Fly.w/(6.0+dot(Burst.xyz-place,Burst.xyz-place)*0.35):vec3(0.0));
    if (Core.w>0.0 && Light.w<0.0) c+=vec3(1.00,0.93,1.15)*shine(Core,place,n,0.030,0.075*(0.30+0.70*min(star(),1.5)));
    return c/(1.0+0.45*max(c.r,c.b));
}
/** The ball does not fly into the middle of the victim but past its side, and takes that side with it. So far beside the straight way it is there. */
vec3 aside(float along) { return vec3(-Way.z,0.0,Way.x)*Bite.x*smoothstep(0.4,max(Bite.y-0.5,0.6),along); }
/** How near this place is to the way of the ball, 1 on its skin. The ball goes down to its height first. */
float furrow(vec3 p,out float along) {
    along=clamp(dot(p-From.xyz,Way.xyz),0.0,max(Fly.y,0.0));
    vec3 mid=From.xyz+Way.xyz*along+aside(along);
    mid.y+=(Fly.x-From.y)*smoothstep(0.0,Power.w*1.6,along);
    float wide=Power.w*smoothstep(-Power.w*0.9,Power.w*1.3,along);
    return distance(p,mid)/max(wide,1e-3);
}
