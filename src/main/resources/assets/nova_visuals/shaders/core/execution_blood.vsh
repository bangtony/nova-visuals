#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:execution.glsl>
uniform sampler2D Flight;
layout(location=0) out vec2 uv;
layout(location=1) out vec3 place;
layout(location=2) flat out vec4 look; // 0 flies, 1 lies, 2 runs down a wall, 3 the puddle; seed, age, light
layout(location=3) flat out vec3 normal;
// Every drop flies on the way that ExecutionFlight has found, and leaves its stain where it lands.
void main() {
    int id=gl_VertexIndex/4,c=gl_VertexIndex%4;
    vec2 st=vec2(c==1||c==2?1.0:-1.0,c>=2?1.0:-1.0);
    uv=st;
    float t=Muzzle.w,seed=hash(float(id)+0.25);
    gl_Position=vec4(0.0,0.0,-1.0,1.0);
    place=vec3(0.0);
    look=vec4(0.0);
    normal=vec3(0.0,1.0,0.0);
    if (id==0) {
        if (Pool.w<=0.0) return;
        place=Pool.xyz+vec3(st.x,0.0,st.y)*Pool.w*1.25;
        look=vec4(3.0,0.37,0.0,0.0);
    } else {
        int row=id-1+323;
        vec4 start=texelFetch(Flight,ivec2(0,row),0),speed=texelFetch(Flight,ivec2(1,row),0),land=texelFetch(Flight,ivec2(2,row),0),wall=texelFetch(Flight,ivec2(3,row),0);
        if (t<start.w || start.w<0.0) return;
        if (t<land.w) {
            float dt=t-start.w;
            vec3 v=speed.xyz-vec3(0.0,Light.w*dt,0.0),p=start.xyz+speed.xyz*dt-vec3(0.0,0.5*Light.w*dt*dt,0.0);
            vec3 way=normalize(v+vec3(1e-4)),to=normalize(Eye.xyz-p),side=cross(way,to);
            side*=inversesqrt(max(dot(side,side),1e-4));
            // Right before the eye nothing covers the whole picture.
            float far=distance(p,Eye.xyz),size=min(speed.w,far*0.022),luck=fract(seed*57.0),kind=size<0.0065?0.0:luck<0.34?0.0:luck<0.66?1.0:2.0;
            if (kind<0.5) {
                float turn=seed*6.283+dt*(seed-0.5)*22.0,o=cos(turn),s=sin(turn);
                vec3 up=normalize(cross(to,side));
                place=p+(side*(o*st.x-s*st.y)+up*(s*st.x+o*st.y)*(1.0+0.05*length(v)))*size*1.25;
            } else place=p+way*st.y*size*(1.5+0.42*length(v)+1.8*luck)+side*st.x*size*(kind<1.5?1.05:1.35);
            normal=cross(side,way);
            look=vec4(0.0,seed,dt,kind);
        } else {
            if (wall.w<=0.0) return;
            float age=t-land.w,grown=wall.w*(0.35+0.65*smoothstep(0.0,0.14,age));
            normal=wall.xyz;
            vec3 a=abs(normal.y)>0.5?vec3(1.0,0.0,0.0):vec3(0.0,1.0,0.0),b=cross(normal,a);
            float lift=0.004+0.006*seed+0.0012*distance(land.xyz,Eye.xyz);
            if (abs(normal.y)>0.5) {
                // Drawn out along the way it came.
                vec3 hit=speed.xyz-vec3(0.0,Light.w*(land.w-start.w),0.0);
                vec2 flat1=hit.xz+0.6*vec2(cos(seed*6.283),sin(seed*6.283));
                b=normalize(vec3(flat1.x,0.0,flat1.y)+vec3(1e-4,0.0,0.0));
                a=cross(b,normal);
                place=land.xyz+(a*st.x*max(0.40,1.0/(1.0+0.55*length(hit.xz)/max(abs(hit.y),0.5)))+b*st.y)*grown+normal*lift;
                look=vec4(1.0,seed,age,0.0);
            } else {
                // It slowly runs down.
                float run=wall.w*(1.0+2.6*seed)*(1.0-exp(-age*0.55));
                place=land.xyz+b*st.x*grown+a*(st.y>0.0?grown:-grown-run)+normal*lift;
                uv.y=st.y>0.0?1.0:-1.0-run/grown;
                look=vec4(2.0,seed,age,run/grown);
            }
        }
    }
    gl_Position=ToClip*vec4(place,1.0);
}
