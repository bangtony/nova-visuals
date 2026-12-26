// The shadows of a scene: a picture of how close everything is to the sun or the moon, painted every frame, see SceneLight. The three
// rows bring a place into it: across, up and how close, all from 0 to 1. Closer to the sun is larger.
uniform sampler2D Shadow;
float grain(vec2 pixel) { return fract(52.9829189*fract(dot(floor(pixel),vec2(.06711056,.00583715)))); }
/** 1 in the sun, 0 in the shadow. Close to what throws it, a shadow is sharp, and further away it becomes soft. */
float sunlight(vec4 across,vec4 upwards,vec4 closer,vec3 p,vec3 n,vec2 pixel,int around,int points) {
    vec3 sun=normalize(closer.xyz);
    vec4 at=vec4(p+n*.020+sun*.026,1.);
    vec3 q=vec3(dot(across,at),dot(upwards,at),dot(closer,at));
    vec2 rim=min(q.xy,1.-q.xy);
    float inside=smoothstep(0.,.05,min(rim.x,rim.y));
    if (inside<=0. || q.z>=1.) return 1.;
    vec2 block=vec2(length(across.xyz),length(upwards.xyz));
    float deep=length(closer.xyz),a=grain(pixel)*6.2831853,high=0.,found=0.;
    for (int i=0;i<around;i++) {
        float r=sqrt((float(i)+.5)/float(around))*.11,w=a+float(i)*2.39996;
        float d=textureLod(Shadow,q.xy+vec2(cos(w),sin(w))*r*block,0.).r;
        if (d>q.z+.0003) { high+=d-q.z; found+=1.; }
    }
    if (found<.5) return 1.;
    float soft=clamp(high/found/deep*.0135,.007,.085),sum=0.;
    for (int i=0;i<points;i++) {
        float r=sqrt((float(i)+.5)/float(points))*soft,w=a+float(i)*2.39996;
        sum+=step(textureLod(Shadow,q.xy+vec2(cos(w),sin(w))*r*block,0.).r,q.z+.0003);
    }
    return mix(1.,sum/float(points),inside);
}
float sunlight(vec4 across,vec4 upwards,vec4 closer,vec3 p,vec3 n,vec2 pixel) { return sunlight(across,upwards,closer,p,n,pixel,12,32); }