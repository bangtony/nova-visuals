// The shadows of a scene: a picture of how close everything is to the sun or the moon, painted every frame, see SceneLight. The three
// rows bring a place into it: across, up and how close, all from 0 to 1. Closer to the sun is larger. Whoever includes this needs
// #extension GL_ARB_gpu_shader5 at the top, for textureGather.
uniform sampler2D Shadow;
float grain(vec2 pixel) { return fract(52.9829189*fract(dot(floor(pixel),vec2(.06711056,.00583715)))); }
/** How much of the four points around a place is closer to the sun than this, without steps between them. */
float open(vec2 at,float z,vec2 size) {
    vec2 k=fract(at*size-.5);
    vec4 free=step(textureGather(Shadow,at),vec4(z));
    return mix(mix(free.w,free.z,k.x),mix(free.x,free.y,k.x),k.y);
}
/**
 * 1 in the sun, 0 in the shadow. Close to what throws it, a shadow is sharp, and further away it becomes soft. No pixel asks at random
 * places, that looks like grain on everything that has one color: four neighbours share the points, and each point is smooth on its own.
 */
float sunlight(vec4 across,vec4 upwards,vec4 closer,vec3 p,vec3 n,vec2 pixel,int around,int points) {
    vec3 sun=normalize(closer.xyz);
    vec4 at=vec4(p+n*.020+sun*.026,1.);
    vec3 q=vec3(dot(across,at),dot(upwards,at),dot(closer,at));
    vec2 rim=min(q.xy,1.-q.xy);
    float inside=smoothstep(0.,.05,min(rim.x,rim.y));
    if (inside<=0. || q.z>=1.) return 1.;
    vec2 block=vec2(length(across.xyz),length(upwards.xyz)),size=vec2(textureSize(Shadow,0));
    float deep=length(closer.xyz),facing=dot(n,sun),high=0.,found=0.;
    // A surface that is tilted to the sun is closer to it on one side. Without this it would throw a shadow on itself.
    vec2 tilt=facing<=.02?vec2(0.):-vec2(dot(n,across.xyz)/block.x,dot(n,upwards.xyz)/block.y)/max(facing,.16)*deep;
    vec2 four=mod(floor(pixel),2.);
    float own=four.x+2.*four.y,a=own*1.5707963,b=(own+.5)*.25;
    for (int i=0;i<around;i++) {
        float r=sqrt((float(i)+b)/float(around))*.11,w=a+float(i)*2.39996;
        vec2 off=vec2(cos(w),sin(w))*r;
        vec4 d=textureGather(Shadow,q.xy+off*block)-(q.z+dot(tilt,off)),it=step(.0004,d);
        high+=dot(d,it);
        found+=dot(it,vec4(1.));
    }
    if (found<.5) return 1.;
    float soft=clamp(high/found/deep*.0135,.007,.085),sum=0.;
    for (int i=0;i<points;i++) {
        float r=sqrt((float(i)+b)/float(points))*soft,w=a+float(i)*2.39996;
        vec2 off=vec2(cos(w),sin(w))*r;
        sum+=open(q.xy+off*block,q.z+dot(tilt,off)+.0003,size);
    }
    return mix(1.,sum/float(points),inside);
}
float sunlight(vec4 across,vec4 upwards,vec4 closer,vec3 p,vec3 n,vec2 pixel) { return sunlight(across,upwards,closer,p,n,pixel,8,24); }
