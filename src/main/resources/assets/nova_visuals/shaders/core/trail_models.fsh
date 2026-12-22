#version 330
#extension GL_ARB_separate_shader_objects : require
layout(location=0) in vec3 eyePosition;
layout(location=1) in vec3 eyeNormal;
layout(location=2) in vec4 tint;
layout(location=3) in vec2 uv;
layout(location=4) flat in vec3 material;
layout(location=0) out vec4 fragColor;

float line(float distanceToLine,float width) {
    float px=max(.0001,fwidth(distanceToLine));
    return clamp(.5+(width-distanceToLine)/px,0.,1.);
}

// Reflections of rectangular studio lights in direction space. Widen
// the penumbra on small features to avoid flashing as the model spins.
float softbox(vec3 ray,vec3 axis,vec3 up,vec2 extent,float rough) {
    vec3 across=normalize(cross(up,axis));
    vec2 plane=vec2(dot(ray,across),dot(ray,cross(axis,across)));
    float front=dot(ray,axis);
    vec2 d=abs(plane)-extent*max(0.,front);
    float dist=max(d.x,d.y);
    float w=rough+min(.42,.55*fwidth(dist));
    return smoothstep(0.,.26,front)*(1.-smoothstep(-w,w,dist));
}

void main() {
    float style=material.x,part=material.y,glow=material.z;
    if (part<0.) {
        float r2=dot(uv,uv);
        float falloff=(.74*exp2(-5.8*r2)+.26*exp2(-19.*r2))*(1.-smoothstep(.55,1.,r2));
        fragColor=vec4(mix(tint.rgb,vec3(1.),.13),tint.a*min(.85,-part*glow*falloff));
        return;
    }
    vec3 n=normalize(eyeNormal),v=normalize(-eyePosition);
    float facing=dot(v,n);
    // Closed shapes are translucent but show only their outward surfaces.
    // Paper is folded from a single sheet and visible from both sides.
    if (style==13. && facing<0.) { n=-n; facing=-facing; }
    // Broad panels have a subtle crown, so a highlight travels across a
    // face rather than switching the entire face to white at once.
    if (style==9. || style==13.) {
        vec3 dx=dFdx(eyePosition),dy=dFdy(eyePosition);
        vec2 slope=style==9.?(uv-.5)*.18:vec2(uv.x*.20,uv.y*.33-.09);
        vec3 along=dx*dFdy(uv.y)-dy*dFdx(uv.y);
        vec3 across=dy*dFdx(uv.x)-dx*dFdy(uv.x);
        float orient=sign(dot(cross(along,across),n));
        vec3 bend=along*(slope.x/max(1.e-8,length(along)))+
                  across*(slope.y/max(1.e-8,length(across)));
        n=normalize(n+orient*bend);
    }
    vec3 key=normalize(vec3(-.54,.84,.53));
    vec3 ray=reflect(-v,n);
    float rough=style==13.?.24:style==11.?.16:.09;
    float top=softbox(ray,key,vec3(.28,1.,0.),vec2(.95,.22),rough);
    float strip=softbox(ray,normalize(vec3(.88,.19,.4)),vec3(-.28,1.,.15),vec2(.10,.98),rough);
    float rear=softbox(ray,normalize(vec3(-.54,.31,-.91)),vec3(.05,1.,0.),vec2(.22,1.2),rough);
    float diffuse=.52+.39*dot(n,key);
    float rim=pow(1.-clamp(facing,0.,1.),3.);
    float sky=smoothstep(-.24,.45,ray.y);
    float ground=1.-smoothstep(-.68,-.13,ray.y);
    float metal=.63;
    float emission=.0;
    if (style==9.) {
        vec2 p=abs(uv-.5);
        float edge=.5-max(p.x,p.y);
        float inset=abs(p.x+p.y-.21);
        emission=.52*line(abs(edge-.13),.02)+.48*line(inset,.019);
        metal=.5;
    } else if (style==10.) {
        metal=.87;
        emission=.09;
    } else if (style==11.) {
        emission=part==1.?.38:part==2.?.52:.12+.31*rim;
        metal=part==1.?.32:.57;
        diffuse+=part==1.?.27:.07;
    } else if (style==12.) {
        emission=part==1.?.05:.73*line(uv.x,.075)+.60*line(1.-uv.x,.075);
        diffuse*=part==1.?.51:1.-.32*uv.x;
        metal=.76;
    } else {
        float stripe=line(abs(uv.x+.36-.49*uv.y),.045);
        emission=part==0.?.04:part==2.?.40:.09+.76*stripe;
        diffuse=part==0.?.32:.39+.58*diffuse;
        metal=.37;
    }
    vec3 base=tint.rgb*mix(diffuse,.21+.58*sky+.28*ground,metal);
    vec3 spec=vec3(1.,.98,.96)*top+vec3(.82,.9,1.)*strip+.76*rear;
    float gloss=mix(.48,.91,metal);
    vec3 color=mix(base,vec3(.87,.95,1.),(.30+.2*metal)*rim);
    color+=min(vec3(1.),spec)*gloss*(1.-.80*color);
    color=mix(color,vec3(1.),clamp(.73*glow*emission,0.,.9));
    float alpha=style==13.?1.:smoothstep(0.,max(.001,.62*fwidth(facing)),facing);
    if (style==11. && part==1.) {
        // On a round wire sin(view angle) measures projected distance
        // to its axis. Fade the outermost pixel even at oblique angles.
        float radial=length(cross(v,n));
        float aa=max(.001,length(vec2(dFdx(radial),dFdy(radial))));
        alpha*=clamp((1.-radial)/aa,0.,1.);
    }
    fragColor=vec4(color,tint.a*alpha);
}
