#version 330
#extension GL_ARB_separate_shader_objects : require
layout(location=0) in vec3 bary;
layout(location=1) in vec3 point;
layout(location=2) flat in vec4 enamel;
layout(location=3) flat in vec4 rim;
layout(location=4) in vec2 tear;
layout(location=0) out vec4 fragColor;

vec3 hash3(vec2 cell) {
    vec3 h=fract(cell.xyx*vec3(.1031,.1030,.0973));
    h+=dot(h,h.yzx+33.33);
    return fract((h.xxy+h.yzz)*h.zyx);
}
// Through the cut one looks at a sky that is far away: it does not move with the cut.
vec3 beyond(vec2 ray,float t) {
    vec3 sky=vec3(.010,.005,.030);
    for(int i=0;i<2;i++) {
        vec2 p=ray*(i==0?70.:128.)+vec2(.10,-.16)*t*float(i+1);
        vec3 h=hash3(floor(p)+float(i)*19.);
        vec2 q=fract(p)-.25-.5*h.xy;
        float wide=length(fwidth(p));
        sky+=mix(enamel.rgb,vec3(1.),.6)*step(.45,h.z)*(1.-smoothstep(.05,.10+wide*.6,length(q)))*(.55+.45*cos(t*2.+h.x*31.));
    }
    float cloud=.5+.5*sin(ray.x*21.+2.*sin(ray.y*13.+t*.4))*sin(ray.y*17.-t*.3);
    return sky+rim.rgb*.16*cloud*cloud;
}
void main() {
    if(tear.x>0.) {
        if(bary.z<=.004) discard;
        // The outer third of the strip is glow, the bright line lies where the cut begins.
        float x=abs(bary.x),aa=max(fwidth(x),.001);
        const float LIP=.60;
        float cut=clamp((LIP-x)/aa+.5,0.,1.);
        float line=clamp((.085-abs(x-LIP))/aa+.5,0.,1.)*min(1.,.40/aa);
        float flow=pow(.5+.5*sin(bary.y*9.-tear.y*4.2+tear.x*2.4),5.);
        float ends=smoothstep(0.,.25,bary.z);
        vec2 ray=point.xy/max(.01,abs(point.z));
        vec3 inside=beyond(ray,tear.y)+rim.rgb*.65*rim.a*smoothstep(.10,LIP,x)*smoothstep(.10,LIP,x);
        vec3 hot=mix(rim.rgb,mix(enamel.rgb,vec3(1.),.45),.45+.55*flow);
        float halo=pow(clamp((1.-x)/(1.-LIP),0.,1.),2.2);
        vec3 color=mix(rim.rgb*(.45+.75*rim.a),inside,cut);
        color=mix(color,hot*(.55+.75*rim.a),line);
        float alpha=max(max(cut*.94,line),halo*(.30+.25*flow)*min(1.,rim.a))*ends;
        if(alpha*enamel.a<.01) discard;
        fragColor=vec4(color,alpha*enamel.a);
        return;
    }
    // Cut glass: a dark deep body, light that gathers in the points and sharp bright edges.
    vec3 n=normalize(cross(dFdx(point),dFdy(point))),V=normalize(-point);
    if(dot(n,V)<0.) n=-n;
    vec3 pixels=bary/max(fwidth(bary),vec3(.00001));
    float d=min(pixels.x,min(pixels.y,pixels.z));
    float lit=max(0.,dot(n,normalize(vec3(-.48,.81,.42)))),fresnel=pow(1.-max(0.,dot(n,V)),2.);
    float flash=pow(max(0.,dot(reflect(-V,n),normalize(vec3(-.35,.75,.55)))),18.);
    float line=1.-smoothstep(.15,1.25,d),tip=abs(tear.y);
    vec3 deep=rim.rgb*(.10+.34*lit)+enamel.rgb*.05;
    vec3 gather=mix(rim.rgb,enamel.rgb,tip*tip)*(.18+.62*tip*tip+.45*fresnel);
    vec3 color=deep+rim.a*(gather+enamel.rgb*.85*flash+mix(rim.rgb,enamel.rgb,.6)*line*(.45+.35*lit));
    fragColor=vec4(color,enamel.a);
}
