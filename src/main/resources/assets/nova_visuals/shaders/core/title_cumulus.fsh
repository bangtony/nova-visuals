#version 330
#extension GL_ARB_separate_shader_objects : require
// Paints the clouds of the beach once, strip by strip: towers with flat feet above the sea. The picture repeats from left to right.
// Red is how much of the sun behind the camera reaches a place, green the same for the low sun behind the clouds, blue how free it is.
layout(location=0) in vec2 texCoord;
layout(location=0) out vec4 fragColor;

const float ROUND=16.; // the picture is so many units wide
float hash(vec3 p) {
    p=fract(p*vec3(.1031,.1030,.0973));
    p+=dot(p,p.yxz+33.33);
    return fract((p.x+p.y)*p.z);
}
float noise(vec3 p,float turns) {
    vec3 i=floor(p),f=p-i;
    f=f*f*(3.-2.*f);
    float x0=mod(i.x,turns),x1=mod(i.x+1.,turns);
    return mix(mix(mix(hash(vec3(x0,i.yz)),hash(vec3(x1,i.yz)),f.x),mix(hash(vec3(x0,i.y+1.,i.z)),hash(vec3(x1,i.y+1.,i.z)),f.x),f.y),
            mix(mix(hash(vec3(x0,i.y,i.z+1.)),hash(vec3(x1,i.y,i.z+1.)),f.x),mix(hash(vec3(x0,i.yz+1.)),hash(vec3(x1,i.yz+1.)),f.x),f.y),f.z);
}
/** Round heads, as cauliflower has them. */
float heads(vec3 p,int fine) {
    float sum=0.,a=.5,k=1.5;
    for (int i=0;i<fine;i++) {
        float n=noise(p*k+float(i)*vec3(0.,7.3,3.1),ROUND*k);
        sum+=a*(1.-abs(2.*n-1.));
        a*=.5;
        k*=2.;
    }
    return sum;
}
float dense(vec3 p,int fine) {
    // Where a tower stands and how high it is.
    float where=noise(vec3(p.x*.5,3.,p.z*.6),ROUND*.5)*.62+noise(vec3(p.x,9.,p.z*1.1+4.),ROUND)*.38;
    float tall=.30+2.3*smoothstep(.44,.80,where),foot=.42+.16*noise(vec3(p.x*.5,17.,1.),ROUND*.5);
    float h=(p.y-foot)/tall;
    if (h<-.12 || h>1.25) return 0.;
    float body=smoothstep(.45,.66,where)*1.05-.55*h*h-.10*h-.40;
    return clamp((body+1.05*(heads(p,fine)-.50))*smoothstep(-.10,.06,h)*3.6,0.,1.);
}
float sunlight(vec3 p,vec3 way) {
    float sum=0.,go=.09;
    for (int i=0;i<6;i++) {
        p+=way*go;
        sum+=dense(p,3)*go;
        go*=1.45;
    }
    return exp(-sum*3.3);
}
void main() {
    vec3 p=vec3(texCoord.x*ROUND,texCoord.y*3.4,0.);
    float clear=1.,start=fract(sin(dot(gl_FragCoord.xy,vec2(12.9898,78.233)))*43758.5453);
    vec3 sum=vec3(0.);
    const float STEP=.055;
    for (int i=0;i<52 && clear>.02;i++) {
        p.z=(float(i)+start)*STEP;
        float d=dense(p,5);
        if (d<.01) continue;
        float a=1.-exp(-d*STEP*17.);
        float day=sunlight(p,normalize(vec3(-.45,.75,-.50))),low=sunlight(p,normalize(vec3(.25,-.10,.90)));
        float free=exp(-dense(p+vec3(0.,.22,-.05),3)*.9-dense(p+vec3(0.,.55,0.),2)*.7);
        sum+=clear*a*vec3(day*(.72+.28*free)*(1.-.45*exp(-d*2.5)*.6),low,free);
        clear*=1.-a;
    }
    float all=1.-clear;
    // Thin veils high above.
    float veil=noise(vec3(texCoord.x*ROUND*.5,texCoord.y*9.,2.),ROUND*.5)*.55+noise(vec3(texCoord.x*ROUND*2.,texCoord.y*22.,5.),ROUND*2.)*.30+noise(vec3(texCoord.x*ROUND*5.,texCoord.y*40.,8.),ROUND*5.)*.15;
    float thin=smoothstep(.56,.86,veil)*.34*smoothstep(.45,.70,texCoord.y)*smoothstep(1.,.86,texCoord.y)*clear;
    sum+=thin*vec3(.95,.75,1.);
    all+=thin;
    // Nothing is cut off at the upper end.
    float top=smoothstep(1.,.93,texCoord.y);
    fragColor=vec4(sum,all)*top;
}