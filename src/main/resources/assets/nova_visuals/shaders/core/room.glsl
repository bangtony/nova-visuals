// The light on somebody in a scene: the two lights of the game in a light of this color, or in the Studio the lights of its place,
// which is its number from 1 and where the light comes from.
vec3 roomLight(vec3 n,vec3 light,vec3 eye,vec4 place) {
    if (dot(place.yzw,place.yzw)>0.5) {
        // See lit in arena.glsl: the eclipse, the red sky, the lava below and the blue fires.
        float sun=max(dot(n,place.yzw),0.0),front=max(dot(n,normalize(vec3(eye.x,0.35*length(eye.xz),eye.z))),0.0);
        vec3 c=vec3(2.15,1.22,0.66)*sun+vec3(0.265,0.150,0.160)*(0.65+0.35*n.y)+vec3(0.34,0.32,0.38)*front+vec3(0.62,0.20,0.05)*max(-n.y,0.0)+vec3(0.05,0.16,0.23);
        // The grey room, and the courtyard at night with its lanterns.
        if (place.x>2.5) c=0.72*(vec3(0.62,0.86,1.36)*sun+vec3(0.135,0.185,0.330)*(0.70+0.30*n.y)+vec3(0.24,0.25,0.30)*front+vec3(0.22,0.12,0.06));
        else if (place.x>1.5) c=0.80*(vec3(1.62,1.52,1.38)*sun+vec3(0.47,0.52,0.60)*(0.70+0.30*n.y)+vec3(0.06)*front);
        return c*(1.0+c*0.12)/(1.0+c*0.40);
    }
    return light*min(1.0,0.46+0.56*(max(dot(n,normalize(vec3(0.2,1.0,-0.7))),0.0)+max(dot(n,normalize(vec3(-0.2,1.0,0.7))),0.0)));
}
