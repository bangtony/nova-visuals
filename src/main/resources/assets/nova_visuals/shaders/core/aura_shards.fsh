#version 330
#extension GL_ARB_separate_shader_objects : require
layout(location=0) in vec3 bary;
layout(location=1) in vec3 point;
layout(location=2) flat in vec4 enamel;
layout(location=3) flat in vec4 rim;
layout(location=4) flat in vec2 tear;
layout(location=0) out vec4 fragColor;

// Look through the moving cut into a slower, independent field of stars.
vec3 beyond(vec2 ray,float t) {
    vec2 p=ray*146.+vec2(.45,-.84)*t;
    vec2 cell=floor(p);
    vec3 h=fract(cell.xyx*vec3(.1031,.1030,.0973));
    h+=dot(h,h.yzx+33.33);
    vec2 star=fract((h.xx+h.yz)*h.zy);
    float spark=1.-smoothstep(.008,.045+length(fwidth(p))*.32,length(fract(p)-.2-.6*star));
    return vec3(.012,.006,.036)+vec3(.6,.72,1.)*spark*(.5+.5*cos(t*2.+star.x*31.));
}
void main() {
    if(tear.x>0.) {
        if(bary.z<=.01) discard;
        float d=(1.-abs(bary.x))/max(.001,fwidth(bary.x));
        float vein=1.-smoothstep(.18,1.68,d);
        float pulse=pow(.5+.5*sin(tear.x+tear.y*4.-bary.y*9.),6.);
        vec2 ray=point.xy/max(.01,abs(point.z));
        ray.x+=.028*sign(bary.x)+.009*sin(tear.x+floor(bary.y*8.));
        vec3 voidColor=beyond(ray,tear.y);
        vec3 hot=mix(rim.rgb,enamel.rgb,.25+.65*pulse);
        vec3 edge=hot*(1.35*vein+.52*exp(-d*.54))+pulse*vein*.45;
        fragColor=vec4(voidColor+edge*rim.a,enamel.a*smoothstep(.01,.20,bary.z));
        return;
    }
    vec3 n=normalize(cross(dFdx(point),dFdy(point)));
    vec3 pixels=bary/max(fwidth(bary),vec3(.00001));
    float d=min(pixels.x,min(pixels.y,pixels.z));
    float lit=max(0.,dot(n,normalize(vec3(-.48,.81,.32))));
    float flash=pow(lit,12.);
    float line=1.-smoothstep(.06,1.05,d);
    vec3 stone=vec3(.042,.023,.052)+rim.rgb*(.022+.29*lit*lit);
    vec3 light=mix(rim.rgb,enamel.rgb,.18+.82*flash);
    vec3 color=stone+rim.a*(light*(line*(.26+lit)+.25*exp(-d*.52)+.92*flash)
                         +enamel.rgb*flash*line);
    fragColor=vec4(color,enamel.a);
}
