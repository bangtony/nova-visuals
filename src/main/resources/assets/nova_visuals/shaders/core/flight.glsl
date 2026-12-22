vec3 seed(float i) {
    vec3 p=fract(i*vec3(.1031,.1030,.0973));
    p+=dot(p,p.yzx+33.33);
    return fract((p.xxy+p.yzz)*p.zyx);
}
// Where a bat of the Nocturne aura flies. Needs TAU.
struct Flight { vec4 course; vec3 sway; float time; float size; };
Flight flight(float i,float t) {
    float span=2.6+1.2*seed(i+7.).x,u=t/span+fract(i*.618034);
    float life=fract(u),cycle=mod(floor(u),64.);
    // Every life has another way around the player.
    vec3 a=seed(i*3.17+cycle*29.+1.),b=seed(i*5.31+cycle*17.+211.);
    float side=mod(i+cycle,2.)<.5?1.:-1.;
    Flight f;
    f.course=vec4(TAU*fract(i*.754878+cycle*.5698),side*(5.4+2.*a.x),.72+.43*a.y,.20+2.15*fract(i*.618034+cycle*.381966));
    f.sway=vec3(.50*a.z-.25,TAU*b.x,TAU*b.y);
    f.time=life*span;
    f.size=smoothstep(0.,.2,life)*(1.-smoothstep(.8,1.,life))*(.88+.24*b.z);
    return f;
}
vec3 place(Flight f,float time) {
    float a=f.course.x+f.course.y*time,r=f.course.z*(1.+.15*sin(time*2.3+f.sway.z));
    return vec3(cos(a)*r,f.course.w+f.sway.x*r*sin(a+f.sway.y)+.10*sin(time*3.1+f.sway.z*2.),sin(a)*r);
}
