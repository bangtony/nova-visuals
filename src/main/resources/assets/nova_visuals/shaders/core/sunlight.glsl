// The shadows of a scene: a picture of how close everything is to the sun or the moon, painted every frame, see SceneLight. The three
// rows bring a place into it: across, up and how close, all from 0 to 1. Closer to the sun is larger. Whoever includes this needs
// #extension GL_ARB_gpu_shader5 at the top, for textureGather.
uniform sampler2D Shadow;
float grain(vec2 pixel) { return fract(52.9829189*fract(dot(floor(pixel),vec2(.06711056,.00583715)))); }
/** How close to the sun a flat surface is at each of the four points around a place. It leans by so much from one point to the next. */
vec4 flat_(vec2 at,vec2 middle_,float z,vec2 lean) {
    vec2 k=floor(at-.5)+.5-middle_;
    float own=z+dot(k,lean);
    return own+vec4(lean.y,lean.x+lean.y,lean.x,0.);
}
/** How much of the four points around a place is free, without steps between them. All places here are counted in points of the shadows. */
float open(vec2 at,vec2 middle_,float z,vec2 lean,vec2 size) {
    vec2 k=fract(at-.5);
    vec4 free=step(textureGather(Shadow,(floor(at-.5)+1.)/size),flat_(at,middle_,z,lean));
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
    vec2 tilt=facing<=.02?vec2(0.):-vec2(dot(n,across.xyz)/block.x,dot(n,upwards.xyz)/block.y)/max(facing,.08)*deep;
    vec2 wide=block*size,middle_=q.xy*size,lean=tilt/wide;
    vec2 four=mod(floor(pixel),2.);
    float own=four.x+2.*four.y,a=own*1.5707963,b=(own+.5)*.25;
    for (int i=0;i<around;i++) {
        // Things come in softly at the edge of the search and above the surface, otherwise the shadow is sharp here and soft beside it.
        float k=(float(i)+b)/float(around),r=sqrt(k)*.11,w=a+float(i)*2.39996;
        vec2 to=middle_+vec2(cos(w),sin(w))*r*wide;
        vec4 d=textureGather(Shadow,(floor(to-.5)+1.)/size)-flat_(to,middle_,q.z,lean),it=smoothstep(.0002,.0010,d)*(1.-k*k);
        high+=dot(d,it);
        found+=dot(it,vec4(1.));
    }
    if (found<.02) return 1.;
    float soft=clamp(high/found/deep*.0135,.007,.085),sum=0.;
    for (int i=0;i<points;i++) {
        float r=sqrt((float(i)+b)/float(points))*soft,w=a+float(i)*2.39996;
        vec2 off=vec2(cos(w),sin(w))*r;
        sum+=open(middle_+off*wide,middle_,q.z+.0003,lean,size);
    }
    return mix(1.,sum/float(points),inside);
}
float sunlight(vec4 across,vec4 upwards,vec4 closer,vec3 p,vec3 n,vec2 pixel) { return sunlight(across,upwards,closer,p,n,pixel,8,24); }
