#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location=3) flat in vec4 lowerBand;
layout(location=4) flat in vec4 middleBand;
layout(location=5) flat in vec4 upperBand;
layout(location=8) flat in vec4 optical;
layout(location=9) flat in vec4 geometryParams;
layout(location=10) flat in vec4 dynamics;
layout(location=0) out vec4 fragColor;

vec4 lattice(vec4 x) {
    x=fract(x*.1031);
    x*=x+33.33;
    return fract(x*(x+x));
}

float field(vec2 p) {
    vec2 f=fract(p);
    f=f*f*(3.0-2.0*f);
    vec4 h=lattice(dot(floor(p),vec2(1,71))+vec4(0,1,71,72));
    return mix(mix(h.x,h.y,f.x),mix(h.z,h.w,f.x),f.y);
}


bool wrapped=false;
// World-space section through the curtains, with the long axis unsheared.
vec4 curtain(vec2 p) {
    p.y-=.27*p.x;
    float t=lowerBand.w;
    float seed=upperBand.w;
    float drift=dynamics.x*t*.36;
    vec2 shift=vec2(.012,-.007)*dynamics.y*t;
    float folds=geometryParams.w;
    vec2 wind=vec2(.038*drift,.27*sin(.081*drift+seed));
    // A rolling bend in each sheet produces overlapping folds at oblique angles.
    vec2 eye=vec2(1.12*sin(.47*seed+.064*drift),1.96+.26*sin(.135*drift+seed));
    vec2 offset=p-eye;
    float angle=folds*2.35*exp2(-dot(offset,offset)*1.08);
    float c=cos(angle),s=sin(angle);
    vec2 sheet=eye+mat2(c,-s,s,c)*offset;
    vec2 q=sheet+vec2(seed*.64,seed*.137)+wind;
    q+=.29*folds*vec2(sin(.96*sheet.y+.75*sheet.x+seed+.085*drift),cos(1.22*sheet.x-.08*drift));
    vec2 warp=vec2(field(q*.83),field(q*.87+15.36))-.5;
    q+=warp*(1.05*folds);
    float ripple=field(q*1.71+shift);
    float curl=field(q*3.38-shift);
    float fine=field(q*6.6+shift*1.7);
    float bend=dot(warp,vec2(.58,1.36))+.54*(ripple-.5)+.17*(curl-.5)+.063*(fine-.5);
    // Carry the broad arc along with the fine folds, even in low-activity styles.
    float strand=sheet.y+.27*sheet.x+.39*sin(.94*sheet.x+.18*seed+.073*drift)
                +.45*sin(1.37*sheet.x+.08*drift)+folds*bend+wind.y;
    float distanceToAxis=sqrt(strand*strand+.014);
    float lane=clamp(floor((distanceToAxis-.705)/2.55),0.,middleBand.w-1.);
    float edge=distanceToAxis-(1.98+lane*2.55);
    float width=.044+.175*geometryParams.z;
    float diffuse=width*(1.44+optical.z*2.8);
    float breadth=width*(.48+.93*curl+.52*optical.z);
    float density=exp2(-1.72*edge*edge/(breadth*breadth));
    float bloom=exp2(-1.27*edge*edge/(diffuse*diffuse));
    float activity=smoothstep(.04,.87,field(q*.72+7.03)+.24*ripple);
    float fade=(.014+activity*activity*1.25)*(1.-smoothstep(.99,1.275,abs(edge)))/(1.+.48*lane);
    // Far from the sheet both channels round to zero, so its filaments are unused.
    // The wrapped border blends them with another copy and needs the exact value.
    if (!wrapped && bloom*fade<.0004) return vec4(density*fade*.75,bloom*fade*.75,.23+.47*ripple+.08*fine,.48);
    // Filaments are part of the same sheet. Their parallax and inclination
    // must follow the sampled position, even with the animation paused.
    vec2 flow=vec2(.014,-.008)*t*dynamics.z;
    vec2 uv=p+warp*.091+shift*.046;
    uv.y*=.57;
    float strands=field((uv+flow)*8.)+.64*field((uv+flow)*19.)+.28*field((uv+flow)*28.);
    return vec4(density*fade*.75,bloom*fade*.75,.23+.47*ripple+.08*fine,strands*.5);
}

// Blend opposite edges of the world tile. The repeat sampler then interpolates
// across the seam continuously, without re-centring the field on the player.
vec4 row(vec2 p,float weight) {
    vec4 a=curtain(p);
    if (weight>0.) a=mix(a,curtain(p-vec2(16.,0.)),weight);
    return a;
}
void main() {
    float period=6.51+5.10*(middleBand.w-1.);
    vec2 p=(gl_FragCoord.xy/1024.-.5)*vec2(16.,period);
    float wx=smoothstep(6.,8.,p.x);
    float wy=smoothstep(.5*period-1.25,.5*period,p.y);
    wrapped=wx>0. || wy>0.;
    fragColor=row(p,wx);
    if (wy>0.) fragColor=mix(fragColor,row(p-vec2(0.,period),wx),wy);
}
