#version 330
#extension GL_ARB_separate_shader_objects : require
uniform sampler2D WorldDepth;
uniform sampler2D Relief;
layout(location=0) in vec4 farPoint;
layout(location=1) flat in vec4 depthStep;
layout(location=2) flat in vec4 haze;
layout(location=3) flat in vec4 horizon;
layout(location=4) flat in vec4 sun;
layout(location=5) flat in vec4 light;
layout(location=6) flat in vec3 eye;
layout(location=7) flat in vec3 air;
layout(location=8) flat in vec3 observer;
layout(location=0) out vec4 fragColor;

// The relief is stationary. Wind only moves the suspended water.
vec4 mediumAt(vec3 offset,vec2 scale) {
    vec2 uv=(observer.xz+offset.xz)*scale;
    vec4 map=textureLod(Relief,uv,0.0);
    float border=max(abs(uv.x-.5),abs(uv.y-.5));
    float valid=smoothstep(.25,.50,map.a)*(1.0-smoothstep(.34,.49,border));
    float y=observer.y+offset.y;
    float ground=(map.r+map.g)*255.0-64.0;
    float shade=ground+map.b*127.5-y;
    float shadow=valid*smoothstep(-4.0,5.0,shade);
    float clearance=max(0.0,y-ground);

    vec3 p=eye+offset;
    vec2 q=p.xz*(6.2831853/512.0);
    float bend=sin(dot(q,vec2(2,3))+air.z);
    float broad=sin(dot(q,vec2(4,-2))+bend*1.5);
    float detail=sin(dot(q,vec2(4,9))-bend+air.z);
    float billow=.62*broad+.27*detail+.11*sin(dot(q,vec2(13,-6))+detail);
    float h=max(-.25,p.y/air.x-air.y*(.22*billow+.09*bend));
    float suspended=exp2(-h*1.05)*(1.0-smoothstep(1.05,2.2,h));
    float low=1.0-smoothstep(-.15,1.12,h);
    float groundMist=valid*exp2(-clearance*.15);
    float wet=valid*smoothstep(.502,1.0,map.a)*exp2(-clearance*.23)*low;
    float density=1.56*suspended+low*(.48+.40*groundMist);
    density*=1.0+air.y*billow*.35;
    // Light filtering through thinner, vertically stretched patches of mist.
    float wisps=sin(dot(q,vec2(19,11))+2.5*detail+1.9*bend+p.y*.034);
    return vec4(density,shadow,wet,billow+.34*wisps);
}

void main() {
    float z=texelFetch(WorldDepth,ivec2(gl_FragCoord.xy),0).r;
    vec4 point=farPoint+z*depthStep;
    vec3 ray=normalize(point.xyz);
    float slope=max(ray.y,0.0)/light.z;
    // The low fog has a soft ceiling. Leave the upper sky and the cloud pass alone.
    float ceiling=1.0-smoothstep(.46,1.04,slope);
    if (ceiling<=0.0) discard;

    // Stop at the geometry or the far side of the bank, whichever comes first.
    // A ray through a gap in a ridge crosses the same mist as its neighbours.
    float dist=length(point.xyz)/max(point.w,1e-7);
    if (dist<=sun.w) discard;
    // When flying, enter the volume at its upper boundary rather than
    // spending all the samples on empty air above it.
    float above=eye.y-2.55*air.x;
    if (above>0.0 && ray.y>=0.0) discard;
    float entry=max(sun.w,above/max(-ray.y,.0001));
    float approach=clamp(-ray.y,0.0,1.0);
    float reach=132.0+min(max(eye.y,0.0),2.55*air.x)*approach;
    float span=min(dist-entry,reach);
    if (span<=0.0) discard;
    float range=span*horizon.a/49.0;
    float rate=range*pow(min(range,2.5),1.65*light.w)*smoothstep(0.0,32.0,span);
    // Keep the low bank dense. Higher sight lines pass through a thinner
    // layer in front of the near slopes, then pick up haze over distant ridges.
    float rise=smoothstep(0.0,.39,slope);
    float farHaze=smoothstep(55.0,125.0,span);
    rate*=1.0+rise*mix(-.22,.38,farHaze);
    vec2 scale=.5/vec2(textureSize(Relief,0));
    float transmittance=1.0;
    vec3 weighted=vec3(0.0);
    float shafts=0.0;
    for (int i=0;i<8;i++) {
        float t=(float(i)+.5)/8.0;
        vec4 medium=mediumAt(ray*(entry+t*span),scale);
        float wetDepth=medium.z*span*horizon.a*.075;
        float through=exp2(-(medium.x*rate*mix(1.0,2.0*t,light.w)+wetDepth)/8.0);
        float scatter=transmittance*(1.0-through);
        weighted+=scatter*medium.yzw;
        shafts+=scatter*(1.0-medium.y)*medium.w*t;
        transmittance*=through;
    }
    float extinction=1.0-transmittance;
    weighted/=max(.0001,extinction);
    float shadow=weighted.x;
    float wet=smoothstep(0.0,.68,weighted.y);
    float plume=weighted.z*air.y;
    float incidence=dot(ray,vec3(light.xy,0.0));
    float forwardLight=smoothstep(-.6,.76,incidence);
    float alignment=clamp(incidence,0.0,1.0);
    float a2=alignment*alignment;
    float belt=exp2(-(3.15+9.0*a2*a2)*slope*slope);
    float altitude=max(0.0,eye.y+ray.y*(entry+span*.55))/air.x;
    float low=exp2(-.52*altitude*altitude);
    float warm=belt*low*mix(.35,1.04,forwardLight);
    warm*=mix(smoothstep(6.0,60.0,span),1.0,wet);
    warm*=1.0-.18*shadow+.16*plume;
    // Diffuse skylight cools the upper fog, especially away from the sun.
    float skyLight=rise*(1.0-smoothstep(-.36,.42,incidence));
    warm*=1.0-.58*skyLight;
    vec3 tint=mix(haze.rgb,horizon.rgb,clamp(warm,0.0,1.0));
    // Warm light diffuses over open water. In the lee of a ridge the
    // scattering column is shorter and receives less direct light.
    float fill=mix(smoothstep(9.0,121.0,span),1.0,wet);
    float lee=(1.0-fill)*(1.0-.64*forwardLight);
    tint*=mix(.64,1.0,fill)*(1.0-.39*shadow+.12*plume);
    tint*=1.0-vec3(.02,.27,.37)*lee;
    float sunDisk=pow(alignment,170.0)*smoothstep(46.0,117.0,span);
    float sunlight=.037+.10*a2*a2*alignment+.48*sunDisk;
    tint+=(1.0-tint)*sun.rgb*sunlight*warm;
    tint=mix(tint,haze.rgb,skyLight*(.27+.33*farHaze));
    float scattering=rise*fill*warm*(1.0-shadow);
    tint+=(1.0-tint)*sun.rgb*scattering*(vec3(.12,.11,.21)+.35*air.y*shafts);
    float alpha=haze.a*extinction*ceiling;
    alpha*=1.0-.38*sunDisk*max(max(sun.r,sun.g),sun.b);
    // Sub-LSB dither keeps the long, shallow gradients smooth on 8-bit targets.
    float noise=fract(52.982 * fract(dot(gl_FragCoord.xy,vec2(.06711056,.00583715))));
    fragColor=vec4(tint+(noise-.5)/255.0,clamp(alpha,0.0,1.0));
}
