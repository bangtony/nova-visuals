#version 330
#extension GL_ARB_separate_shader_objects : require
// How little light reaches corners and gaps.
#include <nova_visuals:scene_light.glsl>
uniform sampler2D Far;
uniform sampler2D Depth;
layout(location=0) out vec4 fragColor;

Lens glass;
/** The place of a point that is in the picture. */
vec3 spot(ivec2 k) {
    float d=texelFetch(Far,k,0).r;
    return vec3(beside(glass,vec2(k))*d,-d);
}
void main() {
    vec2 size=light_.TextureMat[0].xy,at=gl_FragCoord.xy/size,one=1./size;
    glass=lens(size,vec2(textureSize(Depth,0)));
    ivec2 own=ivec2(gl_FragCoord.xy),last=ivec2(size)-1;
    vec3 p=spot(own);
    float d=-p.z,a=spread(gl_FragCoord.xy).x,ao=1.;
    if (d>75. || d>light_.TextureMat[0].w) {
        fragColor=vec4(1.);
        return;
    }
    vec3 l=p-spot(max(own-ivec2(1,0),0)),r=spot(min(own+ivec2(1,0),last))-p,u=p-spot(max(own-ivec2(0,1),0)),t=spot(min(own+ivec2(0,1),last))-p;
    // At the edge of the picture there is a neighbor on one side only, see scene_calm.fsh.
    bvec2 less=bvec2(at.x>one.x && (at.x>1.-one.x || abs(l.z)<abs(r.z)),at.y>one.y && (at.y>1.-one.y || abs(u.z)<abs(t.z)));
    vec3 n=normalize(cross(less.x?l:r,less.y?u:t));
    if (dot(n,p)>0.) n=-n;
    // As large is one point here. Gaps between boards that are finer than that would come and go in dashes.
    float point=2.*light_.ColorModulator.y*d*one.y,sum=0.,asked=0.;
    const int MANY=32;
    // From one direction to the next it turns by the same angle, 2.39996.
    vec2 to=vec2(cos(a*6.2831853),sin(a*6.2831853));
    const mat2 ON=mat2(-.7373666,.6754926,-.6754926,-.7373666);
    // Every second one looks close around, for the edges of blocks, the others look further: how far, one divided by that, from where on it counts, how much.
    vec4 how[2]=vec4[2](vec4(.24,1./.24,.10+.0005*d/.24,1.),vec4(1.15,1./1.15,.10+.0005*d/1.15,1.25));
    vec2 wide=.5/(d*light_.ColorModulator.xy),from=at*size,low=vec2(1.),high=size-1.;
    float above=dot(p,n)+1.5*point;
    for (int i=0;i<MANY;i++) {
        vec4 h=how[i&1];
        float go=(float(i>>1)+a)*(2./float(MANY));
        vec2 off=to*wide*(max(go*go,.02)*h.x);
        to=ON*to;
        // Close to the camera it looks less far, as a whole. Outside of the picture nothing is known, so nothing is asked there.
        float most=dot(off,off);
        if (most>.0256) off*=.16*inversesqrt(most);
        vec2 q=from+off*size;
        if (any(lessThan(q,low)) || any(greaterThan(q,high))) continue;
        asked+=1.;
        vec3 there=spot(ivec2(q)),v=there-p;
        float len=length(v)+1e-4;
        sum+=max((dot(there,n)-above)/len-h.z,0.)*clamp(1.35-len*h.y,0.,1.)*h.w;
    }
    ao=mix(clamp(1.-sum/max(asked,8.)*2.6,0.,1.),1.,smoothstep(28.,60.,d));
    fragColor=vec4(ao);
}
