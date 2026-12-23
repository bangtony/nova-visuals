#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;      // [0] time, size of the room, size of a design pixel across and down in clip space,
                          // [1] way of the player over the floor, middle of the round room towards the camera and its radius,
                          // [2] size of the stars, color of the background, [3] turn of the room, its middle to the side
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(location=0) out vec2 place;
layout(location=1) flat out vec4 look; // color and brightness
layout(location=2) flat out float core; // how much smaller the star is than its glow

const float TURN=6.2831853;
const vec2 FIELD=vec2(13.);

vec3 hash3(float x) {
    vec3 p=fract(x*vec3(.1031,.1030,.0973));
    p+=dot(p,p.yzx+33.33);
    return fract((p.xxy+p.yzz)*p.zyx);
}

// Every star is born at a random place, drifts, flickers softly, goes out and comes back somewhere else.
void main() {
    float id=float(gl_VertexIndex/4),time=TextureMat[0].x;
    int c=gl_VertexIndex%4;
    vec3 a=hash3(id+.37),b=hash3(id*1.31+917.2);
    float age=time/mix(8.,21.,a.x)+a.y*31.,life=fract(age);
    vec3 at=hash3(id*.73+mod(floor(age),89.)*41.9+3.1);
    vec3 p=vec3(at.x*FIELD.x,.10+3.9*pow(at.y,1.2),at.z*FIELD.y);
    p+=.20*sin(time*(.10+.12*b)+TURN*b.zxy);
    p.xz=mod(p.xz-TextureMat[1].xy,FIELD)-.5*FIELD;
    float turn=TextureMat[3].x,edge=smoothstep(0.,1.2,.5*FIELD.x-max(abs(p.x),abs(p.z)));
    // The stars belong to the room and turn with it.
    p.xz=vec2(p.x*cos(turn)+p.z*sin(turn),p.z*cos(turn)-p.x*sin(turn));
    p.y=max(p.y,.04);
    p*=TextureMat[0].y;

    float big=pow(a.z,5.);
    float shine=sin(3.14159265*life);
    shine*=shine*(.64+.36*sin(time*(.7+1.8*b.y)+TURN*b.z)*cos(time*(.31+.6*b.x)+TURN*a.x))*(.62+.38*a.z);
    // Only between the player and the wall, never inside of either.
    float before=TextureMat[1].w-length(p.xz-vec2(TextureMat[3].y,TextureMat[1].z)),room=TextureMat[0].y;
    shine*=edge*smoothstep(.12,.60,before)*smoothstep(.15,.60,-p.z)*(1.-smoothstep(5.6,6.4,abs(p.x)/room))
           *smoothstep(.8,1.3,length(p.xz)+max(0.,p.y-2.2)*2.);
    vec3 v=mat3(ModelViewMat)*(ModelOffset+p);
    if (shine<.006) { gl_Position=vec4(2.,2.,0.,1.); place=vec2(0.); look=vec4(0.); core=1.; return; }

    vec3 tint=mix(ColorModulator.rgb,TextureMat[2].yzw,smoothstep(.45,.85,b.x));
    look=vec4(mix(vec3(1.),tint,.50+.40*a.y),shine);
    float size=TextureMat[2].x,radius=(11.+15.*big)*size*clamp(9.*room/-v.z,.55,1.15);
    core=radius/((.95+.75*big)*size);
    place=vec2(c==1||c==2?1.:-1.,c>=2?1.:-1.);
    gl_Position=ProjMat*vec4(v,1.);
    gl_Position.xy+=place*radius*TextureMat[0].zw*gl_Position.w;
}
