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
layout(location=4) flat out vec2 tear; // opening phase and time, negative phase for ordinary chips

vec3 seed(float i) {
    vec3 p=fract(i*vec3(.1031,.1030,.0973));
    p+=dot(p,p.yzx+33.33);
    return fract((p.xxy+p.yzz)*p.zyx);
}
mat2 turn(float a) {
    float c=cos(a),s=sin(a);
    return mat2(c,s,-s,c);
}
const int faces[24]=int[24](0,1,4, 1,2,4, 2,3,4, 3,0,4,
                            1,0,5, 2,1,5, 3,2,5, 0,3,5);
// Each tear is a folded strip. Both banks share the same kinks and meet at the tips.
void fissure(int id,float t,mat3 view,vec4 settings,vec3 lag) {
    float i=float(id/48)+1.;
    vec3 a=seed(i+61.),b=seed(i+113.);
    int v=id%6;
    float k=float(id%48/6)+(v==2 || v>=4?1.:0.);
    float side=(v==1 || v==3 || v==5)?1.:-1.;
    float u=k*.125;
    float phase=t*(1.7+a.x)+6.28*b.y;
    float open=.5+.5*cos(phase);
    float angle=i*2.39996+t*(.49+.26*b.z);
    float y=.29+1.31*fract(i*.618)+.095*sin(phase);
    vec2 orbit=turn(angle)*vec2((.56+.21*a.z)*settings.x,0.);
    vec3 center=view*(vec3(orbit.x,y,orbit.y)+lag*(.77+.52*a.y));
    float face=smoothstep(1.13,1.42,y)*smoothstep(0.,.25,center.z)
              *(1.-smoothstep(.2,.44,abs(center.x)));
    float span=(.34+.41*a.y)*(.4+.6*open)*(1.-.98*face);
    vec3 noise=seed(i*13.+k);
    float width=(.036+.059*noise.y)*(.25+.75*open)*min(1.,min(k,8.-k)*.68);
    float bend=(noise.x-.5)*.167+.052*sin(k*1.7+i);
    vec2 slit=turn((b.x-.5)*1.95+.13*sin(phase))*vec2(bend+side*width,u-.5);
    point=view*ModelOffset+center+span*vec3(slit,(noise.z-.5)*.095);
    gl_Position=ProjMat*vec4(point,1.);
    bary=vec3(side,u,open);
    enamel=vec4(ColorModulator.rgb,settings.y);
    rim=vec4(TextureMat[0].rgb,settings.z);
    tear=vec2(i,t);
}
void main() {
    mat3 view=mat3(ModelViewMat);
    vec3 lag=TextureMat[2].xyz;
    bool rift=TextureMat[0].w==8.;
    if(rift && gl_VertexIndex>=24*132) {
        fissure(gl_VertexIndex-24*132,ColorModulator.w,view,TextureMat[1],lag);
        return;
    }
    tear=vec2(-1.,0.);
    float i=float(gl_VertexIndex/24)+1.,t=ColorModulator.w;
    vec3 a=seed(i),b=seed(i+231.),c=seed(i+467.);
    vec4 settings=TextureMat[1];
    // Taper at the ankles and crown. A wave pushes nearby chips out together.
    float y=(i>172.?1.1+.62*a.x:.11+1.79*a.x)+.082*sin(1.65*t+6.28*c.z);
    float shoulder=smoothstep(.15,1.3,y)*(1.-smoothstep(1.38,1.87,y));
    float angle=6.28*a.y+t*(.56+.48*b.z)+.18*sin(t+y*4.);
    float wave=pow(.5+.5*cos(3.*t-4.*y+angle),5.);
    float radius=.29+.18*shoulder+.32*a.z*a.z+.20*wave;
    vec2 orbit=turn(angle)*vec2(radius*settings.x,0.);
    vec3 center=vec3(orbit.x,y,orbit.y);
    center+=lag*(1.45-.85*b.x);
    vec3 fromBody=view*center;
    float face=smoothstep(1.34,1.53,y)*smoothstep(0.,.2,fromBody.z)
              *(1.-smoothstep(.15,.36,abs(fromBody.x)));
    float size=(.034+.132*b.x*b.x)*(1.+.22*wave)*(1.-.96*face);
    if(rift) size*=.76;
    // Independent envelopes for breathing and for the shape of the triangular tip.
    float pulse=.5+.5*sin(t*(2.5+2.7*c.x)+6.28*b.y);
    float shape=.5+.5*cos(t*(1.9+1.6*b.z)+6.28*c.z);
    size*=.61+.81*pulse;
    // Cut some tips almost flat, leaving a mix of flakes and long splinters.
    int v=faces[gl_VertexIndex%24];
    float cut=.012+.48*shape*shape;
    float tip=mix(-.29,.49,.5+.5*sin(t*(1.6+b.x)+6.28*a.z));
    vec3 p=v==0?vec3(-.57,-.36,0.):v==1?vec3(.52,-.22,0.):
           v==2?vec3(tip+.5*cut,.89-.44*cut,0.):v==3?vec3(tip-.5*cut,.89-.15*cut,0.):
           v==4?vec3(.11,.06,.12+.31*c.y):vec3(-.05,.03,-.21);
    p.x*=(.42+.72*b.y)*(.74+.56*shape);
    p.y*=1.24-.48*shape;
    p.yz=turn(6.28*c.y+t*(.8+c.x))*p.yz;
    p.xy=turn(6.28*c.x+t*(2.*c.z-1.))*p.xy;
    p.xz=turn(angle)*p.xz;
    point=view*(ModelOffset+center+p*size);
    gl_Position=ProjMat*vec4(point,1.);
    bary=vec3(gl_VertexIndex%3==0,gl_VertexIndex%3==1,gl_VertexIndex%3==2);
    enamel=vec4(ColorModulator.rgb,settings.y);
    rim=vec4(TextureMat[0].rgb,settings.z*(.23+.62*c.z+.34*wave+.38*pulse));
}
