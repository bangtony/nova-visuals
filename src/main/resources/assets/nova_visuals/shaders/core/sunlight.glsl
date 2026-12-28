// The shadows of a scene: a picture of how close everything is to the sun or the moon, painted every frame, see SceneLight. The three
// rows bring a place into it: across, up and how close, all from 0 to 1. Closer to the sun is larger. Whoever includes this needs
// #extension GL_ARB_gpu_shader5 at the top, for textureGather.
uniform sampler2D Shadow;
#ifndef SHADOW_TILES
// What scene_near.fsh knows about the shadows around every tile of them.
uniform sampler2D Most;
uniform sampler2D Least; // both from -1 to 1
#endif
const int TILE=8,TILES=512;
float grain(vec2 pixel) { return fract(52.9829189*fract(dot(floor(pixel),vec2(.06711056,.00583715)))); }
/**
 * How much a surface leans, from one point of the shadows to the next. One that is tilted to the sun is closer to it on one side:
 * without this it would throw a shadow on itself. SceneLight.lean has the same.
 */
vec2 leaning(vec4 across,vec4 upwards,vec4 closer,vec3 n,vec2 size) {
    vec2 block=vec2(length(across.xyz),length(upwards.xyz));
    float deep=length(closer.xyz),facing=dot(n,closer.xyz/deep);
    vec2 tilt=facing<=.02?vec2(0.):-vec2(dot(n,across.xyz)/block.x,dot(n,upwards.xyz)/block.y)/max(facing,.08)*deep;
    return tilt/(block*size);
}
/** The way that one of the three sides of a block faces which the sun can reach. The scene is turned around its height by this cosine and sine. */
vec3 faced(int side,vec2 turn,vec3 sun) {
    vec3 n=side==0?vec3(turn.x,0.,turn.y):side==1?vec3(0.,1.,0.):vec3(-turn.y,0.,turn.x);
    return dot(n,sun)<0.?-n:n;
}
/** How close to the sun a flat surface is at each of the four points around a place. It leans by so much from one point to the next. */
vec4 flat_(vec2 at,vec2 middle_,float z,vec2 lean) {
    vec2 k=floor(at-.5)+.5-middle_;
    float own=z+dot(k,lean);
    return own+vec4(lean.y,lean.x+lean.y,lean.x,0.);
}
/** How much of the four points around a place is free, without steps between them. All places here are counted in points of the shadows. */
float open(vec2 at,vec2 middle_,float z,vec2 lean,vec2 size) {
    vec2 from=floor(at-.5),k=at-.5-from;
    float own=z+dot(from+.5-middle_,lean);
    vec4 free=step(textureGather(Shadow,(from+1.)/size),own+vec4(lean.y,lean.x+lean.y,lean.x,0.));
    return mix(mix(free.w,free.z,k.x),mix(free.x,free.y,k.x),k.y);
}
/**
 * 1 in the sun, 0 in the shadow. Close to what throws it, a shadow is sharp, and further away it becomes soft. No pixel asks at random
 * places, that looks like grain on everything that has one color: four neighbours share the points, and each point is smooth on its own.
 * Most places have nothing in front of them for far around, or are in the middle of a shadow. The tiles know that, and then nothing else is asked.
 */
#ifndef SHADOW_TILES
float sunlight(vec4 across,vec4 upwards,vec4 closer,vec3 p,vec3 n,vec2 pixel,int around,int points) {
    vec3 sun=normalize(closer.xyz);
    vec4 at=vec4(p+n*.020+sun*.026,1.);
    vec3 q=vec3(dot(across,at),dot(upwards,at),dot(closer,at));
    vec2 rim=min(q.xy,1.-q.xy);
    float inside=smoothstep(0.,.05,min(rim.x,rim.y));
    if (inside<=0. || q.z>=1.) return 1.;
    vec2 block=vec2(length(across.xyz),length(upwards.xyz)),size=vec2(textureSize(Shadow,0));
    float deep=length(closer.xyz),high=0.,found=0.;
    vec2 wide=block*size,middle_=q.xy*size,lean;
    // The most and the least that anything around it is in front of a plane which leans like a side of a block.
    ivec2 tile=clamp(ivec2(middle_)/TILE,ivec2(0),ivec2(TILES-1));
    vec4 most=texelFetch(Most,tile,0)*2.-1.,least=texelFetch(Least,tile,0)*2.-1.;
    int side=-1;
    for (int i=0;i<3;i++) {
        // They lie exactly as they should. What is left of rounding would only disturb.
        vec3 f=faced(i,vec2(most.w,least.w),sun);
        if (dot(n,f)>.9999 && dot(f,sun)>.03) { side=i; n=f; }
    }
    lean=leaning(across,upwards,closer,n,size);
    if (side>=0) {
        float plane=q.z+dot(vec2(tile*TILE+TILE/2)-middle_,lean);
        if (most[side]-plane<.00019) return 1.;
        if (least[side]-plane>.00101) return 1.-inside;
    }
    // Each of the four neighbours begins a quarter further, and from one look to the next it turns by the same angle, 2.39996.
    ivec2 four=ivec2(pixel)&1;
    int own=four.x+2*four.y;
    float b=(float(own)+.5)*.25;
    vec2 first=own==0?vec2(1.,0.):own==1?vec2(0.,1.):own==2?vec2(-1.,0.):vec2(0.,-1.),way=first;
    const mat2 ON=mat2(-.7373666,.6754926,-.6754926,-.7373666);
    for (int i=0;i<around;i++) {
        // Things come in softly at the edge of the search and above the surface, otherwise the shadow is sharp here and soft beside it.
        float k=(float(i)+b)/float(around);
        vec2 to=middle_+way*sqrt(k)*.11*wide;
        way=ON*way;
        vec4 d=textureGather(Shadow,(floor(to-.5)+1.)/size)-flat_(to,middle_,q.z,lean),it=smoothstep(.0002,.0010,d)*(1.-k*k);
        high+=dot(d,it);
        found+=dot(it,vec4(1.));
    }
    if (found<.02) return 1.;
    float soft=clamp(high/found/deep*.0135,.007,.085),sum=0.;
    // A sharp edge is as wide as a few points of the shadows. More looks than that would only see the same ones again.
    points=min(points,8+int(soft*max(wide.x,wide.y)*2.5));
    way=first;
    wide*=soft/sqrt(float(points));
    for (int i=0;i<points;i++) {
        sum+=open(middle_+way*wide*sqrt(float(i)+b),middle_,q.z+.0003,lean,size);
        way=ON*way;
    }
    return mix(1.,sum/float(points),inside);
}
float sunlight(vec4 across,vec4 upwards,vec4 closer,vec3 p,vec3 n,vec2 pixel) { return sunlight(across,upwards,closer,p,n,pixel,8,24); }
#endif
