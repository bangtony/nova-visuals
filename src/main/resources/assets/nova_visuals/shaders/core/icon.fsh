#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D Sampler0;
layout(location=0) in vec2 place;
layout(location=1) flat in vec4 ink;
layout(location=2) flat in ivec2 pieces;
layout(location=3) flat in vec2 shown;
layout(location=4) flat in vec2 grow;
layout(location=0) out vec4 fragColor;

// The distance to the visible part of a piece. The line gets thinner where only a little of it is left.
float along(vec2 a,vec2 b,vec4 way,float from,float to,float thin) {
    float lo=max(way.x,from),hi=min(way.y,to);
    if(lo>=hi) return 1e3;
    vec2 d=b-a,p=place-a;
    float size=dot(d,d),s=size>0.?dot(p,d)/size:0.,span=1./(way.y-way.x);
    return length(p-d*clamp(s,(lo-way.x)*span,(hi-way.x)*span))-way.z*thin;
}

void main() {
    // One pixel in the units of the grid.
    float px=length(dFdx(place)),best=1e3;
    bool gap=shown.x>shown.y;
    float head=smoothstep(0.,.07,shown.y),tail=smoothstep(0.,.07,1.-shown.x);
    for(int i=0;i<pieces.y;i++) {
        // See Sketch.STRIDE.
        int at=(pieces.x+i)*2;
        vec4 ends=texelFetch(Sampler0,ivec2(at&255,at>>8),0),way=texelFetch(Sampler0,ivec2(at+1&255,at>>8),0);
        ends*=grow.xyxy;
        if(way.w<.5) {
            if(gap) best=min(best,min(along(ends.xy,ends.zw,way,0.,shown.y,head),along(ends.xy,ends.zw,way,shown.x,1.,tail)));
            else best=min(best,along(ends.xy,ends.zw,way,shown.x,shown.y,1.));
        } else if(way.w<1.5) {
            vec2 q=abs(place-ends.xy)-abs(ends.zw)+way.z;
            best=min(best,length(max(q,0.))+min(max(q.x,q.y),0.)-way.z);
        } else best=min(best,length(place-ends.xy)-way.z*abs(grow.x));
    }
    float cover=clamp(.5-best/px,0.,1.);
    if(cover<=0.) discard;
    fragColor=vec4(ink.rgb,ink.a*cover);
}
