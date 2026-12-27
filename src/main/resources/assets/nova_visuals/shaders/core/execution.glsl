// Everything about one scene. Places are blocks from the feet of the victim. See ExecutionStage.write.
layout(std140) uniform Execution {
    mat4 ToClip;
    vec4 Eye;     // the camera, the depth range of the device
    vec4 Right;   // the axes of the picture, how strong the flash is
    vec4 Up;      // , how thick the smoke is
    vec4 Light;   // the light at this place, the gravity
    vec4 Muzzle;  // the end of the barrel, seconds since the shot, below 0 before it
    vec4 Aim;     // the way of the bullet, how much of the blood is left
    vec4 Shown;   // the killer, the victim, how far the blood ran down, the gun
    vec4 Look;    // the gun: 0 steel, 1 flames, 2 gold, blood or none, the turn of the head at the shot, seconds since the arrival
    vec4 Pool;    // the middle of the puddle, its size
    vec4 Feet;    // where the killer stands, how strong its shadow is
    vec4 Lying;   // the middle of the body on the ground, how strong its shadow is
    vec4 Tilt;    // how far the head was tilted aside at the shot, a number of this scene, the blood on the screen, the width of the screen, below 0 when it is upside down
    vec4 Rows[60];
    vec4 Pack;    // how much of the light measured under a shader pack is new in this picture, in the Studio which place it is, from 1, and where the light comes from there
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
// The depth of a stain, below 0 outside. Its place is from -1 to 1 and below that where it runs down. Ahead is how much of it was thrown up.
float splat(vec2 p,float seed,float run,float ahead) {
    float kind=fract(seed*0.731);
    vec2 q=p+0.34*(vec2(noise(p*1.7+seed),noise(p*1.7+seed+41.0))-0.5)+0.13*(vec2(noise(p*5.3+seed),noise(p*5.3+seed+17.0))-0.5);
    float r=length(q),turn=atan(q.y,q.x);
    vec2 c=vec2(cos(turn),sin(turn));
    float ray=noise(c*3.3+seed*1.9);
    // Some are a blot, some only a handful of specks.
    float d=mix(0.30,0.56,kind)*(kind<0.22?0.35:1.0)+0.20*(noise(c*1.3+seed)-0.5)+(0.42+0.5*ahead*max(c.y,0.0))*ray*ray*ray*ray-r;
    for (int k=0;k<2;k++) {
        vec2 g=p*(k==0?2.7:6.1)+seed*(1.3+float(k)),i=floor(g),f=fract(g)-0.5;
        float h=hash(vec3(i,3.0+float(k))),from=length((i+0.5-seed*(1.3+float(k)))/(k==0?2.7:6.1));
        if (from<0.86 && h>0.40+0.30*from) {
            vec2 o=f-0.5*(vec2(hash(vec3(i,5.0)),hash(vec3(i,8.0)))-0.5),w=normalize(p+1e-3);
            // Specks are drawn out away from the middle.
            float along=dot(o,w),across=dot(o,vec2(-w.y,w.x)),big=(0.05+0.20*fract(h*13.0)*fract(h*13.0));
            d=max(d,(big-length(vec2(along*0.62,across)))*(k==0?0.9:0.45));
        }
    }
    if (run>0.0 && p.y<0.15) {
        // One or two threads, thin above and heavy at the end.
        for (int k=0;k<2;k++) {
            float share=k==0?1.0:0.25+0.5*fract(seed*3.17),end=-0.25-run*share;
            float x=p.x-(k==0?0.10:-0.24)*(kind<0.5?1.0:-1.0)-0.09*(noise(vec2(p.y*1.6+seed,float(k)*7.0))-0.5)*2.0;
            float wide=(k==0?0.085:0.055)*(0.65+0.6*noise(vec2(p.y*2.7+seed,3.0)))*(1.0+0.9*smoothstep(0.5,0.0,p.y-end));
            d=max(d,wide-length(vec2(x,min(p.y-end,0.0)+max(p.y,0.0))));
        }
    }
    return d;
}
// The two lights of the game, and the flash of the shot.
vec3 lightAt(vec3 n,vec3 p) {
    float lit=min(1.0,0.46+0.56*(max(dot(n,normalize(vec3(0.2,1.0,-0.7))),0.0)+max(dot(n,normalize(vec3(-0.2,1.0,0.7))),0.0)));
    vec3 to=Muzzle.xyz-p,room=lit*Light.rgb;
    float far=dot(to,to);
    if (dot(Pack.yzw,Pack.yzw)>0.5) {
        // The places of the Studio, see lit in arena.glsl: the eclipse, the red sky, the lava below and the blue fires.
        vec3 c=vec3(2.15,1.22,0.66)*max(dot(n,Pack.yzw),0.0)+vec3(0.265,0.150,0.160)*(0.65+0.35*n.y)+vec3(0.34,0.32,0.38)*max(dot(n,normalize(vec3(Eye.x,0.35*length(Eye.xz),Eye.z))),0.0)
            +vec3(0.62,0.20,0.05)*max(-n.y,0.0)+vec3(0.05,0.16,0.23);
        float sun=max(dot(n,Pack.yzw),0.0),front=max(dot(n,normalize(vec3(Eye.x,0.35*length(Eye.xz),Eye.z))),0.0);
        // The grey room, and the courtyard at night with its lanterns.
        if (Pack.x>2.5) c=0.72*(vec3(0.62,0.86,1.36)*sun+vec3(0.135,0.185,0.330)*(0.70+0.30*n.y)+vec3(0.24,0.25,0.30)*front+vec3(0.22,0.12,0.06));
        else if (Pack.x>1.5) c=0.80*(vec3(1.62,1.52,1.38)*sun+vec3(0.47,0.52,0.60)*(0.70+0.30*n.y)+vec3(0.06)*front);
        room=c*(1.0+c*0.12)/(1.0+c*0.40);
    }
    return room+vec3(1.0,0.66,0.32)*Right.w*(max(dot(n,to*inversesqrt(far+1e-4)),0.0)*0.85+0.15)/(0.35+1.6*far);
}
