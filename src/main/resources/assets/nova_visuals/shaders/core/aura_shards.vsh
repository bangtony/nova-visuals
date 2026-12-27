#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(location=0) out vec3 bary;
layout(location=1) out vec3 point;
layout(location=2) flat out vec4 enamel;
layout(location=3) flat out vec4 rim;
layout(location=4) out vec2 tear; // number and time of a crescent, or -1 and the place along a crystal

vec3 seed(float i) {
    vec3 p=fract(i*vec3(.1031,.1030,.0973));
    p+=dot(p,p.yzx+33.33);
    return fract((p.xxy+p.yzz)*p.zyx);
}
const float TAU=6.28318531;
mat2 turn(float a) {
    float c=cos(a),s=sin(a);
    return mat2(c,s,-s,c);
}
const int faces[24]=int[24](0,1,4, 1,2,4, 2,3,4, 3,0,4,
                            1,0,5, 2,1,5, 3,2,5, 0,3,5);
// Crescents: strips that bend around the body like the way of a blade. Both ends close to a point.
void crescent(int id,float t,mat3 view,vec4 settings,vec3 lag) {
    float i=float(id/48);
    vec3 a=seed(i+61.),b=seed(i+113.);
    int v=id%6;
    float u=(float(id%48/6)+(v==2 || v>=4?1.:0.))*.125;
    float side=(v==1 || v==3 || v==5)?1.:-1.;
    // Each one grows, stays for a while and closes, then it opens somewhere else.
    float life=t*(.26+.12*a.x)+b.y,turn=floor(life),k=fract(life);
    vec3 c=seed(i*17.+mod(turn,53.)+7.);
    float open=smoothstep(0.,.18,k)*(1.-smoothstep(.40,.62,k));
    float span=(.85+.55*c.x)*(.35+.65*smoothstep(0.,.3,k));
    float way=mod(i,2.)<.5?1.:-1.;
    float angle=i*2.39996+TAU*c.y+way*t*(.55+.30*a.z)+(u-.5)*span*way;
    float radius=(.60+.24*a.y)*settings.x;
    float y=.22+1.02*fract(i*.618+c.z)+(u-.5)*(c.x<.5?-1.:1.)*(.45+.55*c.y)+.05*sin(t*1.7+i);
    vec3 at=vec3(cos(angle)*radius,y,sin(angle)*radius);
    float taper=sin(3.14159*u);
    float width=(.125+.060*b.z)*open*taper*sqrt(max(taper,.0001));
    // The blade leans a little out of the vertical, so that it is seen from above as well.
    vec3 lean=normalize(vec3(cos(angle)*.55,1.,sin(angle)*.55));
    point=view*(ModelOffset+at+lean*side*width+lag*(.77+.52*a.y));
    gl_Position=ProjMat*vec4(point,1.);
    bary=vec3(side,u,open*taper);
    enamel=vec4(ColorModulator.rgb,settings.y);
    rim=vec4(TextureMat[0].rgb,settings.z);
    tear=vec2(i+1.,t);
}
/** An upright crystal, or a small splinter: four sides, a point above and a longer one below. */
vec3 crystal(int v,float wide,float high) {
    return v<4?vec3((v==0 || v==3?-1.:1.)*wide,high*.24,(v<2?-1.:1.)*wide)*vec3(.7071,1.,.7071)
          :v==4?vec3(0.,high,0.):vec3(0.,-high*1.25,0.);
}
void main() {
    mat3 view=mat3(ModelViewMat);
    vec3 lag=TextureMat[2].xyz;
    vec4 settings=TextureMat[1];
    bool rift=TextureMat[0].w==8.;
    if(rift && gl_VertexIndex>=24*132) {
        crescent(gl_VertexIndex-24*132,ColorModulator.w,view,settings,lag);
        return;
    }
    int number=gl_VertexIndex/24,v=faces[gl_VertexIndex%24];
    float i=float(number),t=ColorModulator.w;
    vec3 a=seed(i+1.),b=seed(i+232.),c=seed(i+468.);
    const int GREAT=22;
    vec3 center,p;
    float shine,size=1.;
    if(!rift && number<GREAT) {
        // Two crowns of large crystals. They go around in opposite ways and rise and sink like one wave.
        bool upper=number<GREAT/2;
        float k=float(number%(GREAT/2))/float(GREAT/2),way=upper?1.:-1.;
        float angle=TAU*k+way*t*.62;
        float radius=(upper?.70:.60)*settings.x*(1.+.05*sin(t*1.3+TAU*k*2.));
        float tilt=upper?.17:-.13;
        float y=(upper?1.16:.42)+tilt*cos(angle-t*.23*way)+.055*sin(t*1.9+TAU*k*3.);
        center=vec3(cos(angle)*radius,y,sin(angle)*radius);
        float pulse=pow(.5+.5*cos(TAU*k-t*1.7*way),6.);
        p=crystal(v,.040+.012*b.x,.150+.070*b.y);
        p.xz=turn(t*(.7+.5*c.x)*way+TAU*c.y)*p.xz;
        // Lean outwards and into the way it flies.
        p.xy=turn(-.24)*p.xy;
        p.yz=turn(-.20*way)*p.yz;
        p.xz=turn(angle)*p.xz;
        p*=1.+.16*pulse;
        shine=.55+.75*pulse;
    } else {
        // Splinters rise around the body in two ribbons that cross.
        float k=fract(a.x+t*(.070+.030*b.x)),way=number%2==0?1.:-1.;
        float angle=way*(k*7.6+t*.35)+(number%4<2?0.:3.14159)+(b.y-.5)*.75;
        float radius=(.50+.20*a.z+.10*sin(k*6.2832))*settings.x;
        center=vec3(cos(angle)*radius,.04+1.86*k+(c.x-.5)*.10,sin(angle)*radius);
        float fade=smoothstep(0.,.10,k)*(1.-smoothstep(.84,1.,k));
        float large=b.z*b.z*b.z;
        p=crystal(v,.007+.013*large,.016+.050*large);
        p.yz=turn(TAU*c.y+t*(1.1+1.6*c.x))*p.yz;
        p.xy=turn(TAU*c.z+t*(1.8*c.z-.9))*p.xy;
        size=fade*(rift?.80:1.);
        shine=.35+.95*pow(.5+.5*sin(t*(2.+3.*c.x)+TAU*a.y),4.);
    }
    center+=lag*(1.45-.85*b.x);
    // Nothing flies in front of the eyes of the player.
    vec3 fromBody=view*center;
    size*=1.-.97*smoothstep(1.34,1.50,center.y)*smoothstep(0.,.2,fromBody.z)*(1.-smoothstep(.18,.38,abs(fromBody.x)));
    point=view*(ModelOffset+center+p*size);
    gl_Position=ProjMat*vec4(point,1.);
    bary=vec3(gl_VertexIndex%3==0,gl_VertexIndex%3==1,gl_VertexIndex%3==2);
    enamel=vec4(ColorModulator.rgb,settings.y);
    rim=vec4(TextureMat[0].rgb,settings.z*shine);
    tear=vec2(-1.,v<4?.24:v==4?1.:-1.);
}
