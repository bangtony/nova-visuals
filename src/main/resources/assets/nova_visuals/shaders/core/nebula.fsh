#version 330
#extension GL_ARB_separate_shader_objects : require

layout(location=0) in vec3 direction;
layout(location=1) flat in vec4 skyParams;
layout(location=2) flat in vec3 starColor;
layout(location=3) flat in vec4 lowerBand;
layout(location=4) flat in vec4 middleBand;
layout(location=5) flat in vec4 upperBand;
layout(location=6) flat in vec4 zenith;
layout(location=7) flat in vec4 horizonTint;
layout(location=8) flat in vec4 optical;
layout(location=9) flat in vec4 geometryParams;
layout(location=10) flat in vec4 dynamics;
layout(location=11) flat in vec2 orientation;
layout(location=12) flat in vec3 observer;
layout(location=0) out vec4 fragColor;

// Seamless value noise sampled on the sky sphere. Four lattice corners per hash.
vec4 lattice(vec4 x) {
    x=fract(x*.1031);
    x*=x+33.33;
    return fract(x*(x+x));
}
float noise3(vec3 p) {
    vec3 f=fract(p);
    f=f*f*(3.0-2.0*f);
    float base=dot(floor(p),vec3(1,57,113));
    vec4 c=base+vec4(0,1,57,58);
    vec4 plane=mix(lattice(c),lattice(c+113.0),f.z);
    vec2 row=mix(plane.xz,plane.yw,f.x);
    return mix(row.x,row.y,f.y);
}
vec3 mist(vec3 ray,float t) {
    vec3 drift=vec3(sin(t*.011),cos(t*.009),sin(t*.007));
    vec3 p=ray*vec3(3.5,2.3,3.5)+drift*.5;
    float fold=noise3(p+8.2);
    p+=vec3(.8,.65,-.55)*fold;
    float a=noise3(p);
    float b=noise3(p*2.14+drift*.19);
    float c=noise3(p*4.6+3.2);
    float d=noise3(p*10.8-drift*.23);
    float haze=.56*a+.25*b+.13*c+.06*d;
    float veil=smoothstep(.27,.88,haze);
    vec3 charcoal=vec3(.060,.059,.063)+vec3(.102,.101,.103)*veil;
    return charcoal+vec3(.008,.002,.019)*fold*fold;
}

mat2 turn(float a) {
    float c=cos(a),s=sin(a);
    return mat2(c,-s,s,c);
}

#ifdef NOVA_AURORA
uniform sampler2D Curtain;
// Trace from the actual eye through the portion of the luminous layer in front
// of the camera. Distances are measured in units of 256 blocks relative to Y=64.
vec3 northernLights(vec3 direction,float jitter) {
    float seed=upperBand.w;
    vec3 ray=direction;
    ray.xz=turn(orientation.x)*ray.xz;
    float scale=.33+geometryParams.y*1.18;
    float altitude=.32+1.40*geometryParams.x;
    float thickness=altitude*scale;
    float bottom=altitude-.07*thickness;
    float top=bottom+thickness;
    float dy=abs(ray.y)<1e-6?(ray.y<0.?-1e-6:1e-6):ray.y;
    // Include the diffuse underside and the vertical relief of individual folds.
    vec2 planes=(vec2(bottom-.17*thickness,top)-observer.y)/dy;
    float entry=max(0.,min(planes.x,planes.y));
    float exitDistance=min(13.,max(planes.x,planes.y));
    vec3 emission=vec3(0.);
    if (exitDistance>entry) {
        vec2 tilt=vec2(tan(orientation.y),.09);
        vec2 stepXZ=ray.xz-tilt*(ray.y/altitude);
        float span=(exitDistance-entry)*length(stepXZ);
        float travel=min(exitDistance-entry,8./max(length(stepXZ),.001));
        float distant=smoothstep(2.4,7.,span);
        float dither=.08+.30*distant;
        float softness=optical.z;
        float period=6.51+5.10*(middleBand.w-1.);
        float halo=0.;
        // Increase sampling only for grazing rays crossing several distant sheets.
        int steps=span>5.?112:56;
        float invSteps=1./float(steps);
        for (int i=0;i<steps;i++) {
            float u=(float(i)+.5+dither*(fract(jitter+.618034*float(i))-.5))*invSteps;
            float d=entry+travel*u*(.4+.6*u);
            float h=(observer.y-bottom+d*ray.y)/thickness;
            vec2 p=d*ray.xz-tilt*((h-.07)*scale);
            p.y+=.27*p.x;
            vec2 uv=.5+(observer.xz+p)/vec2(16.,period);
            vec4 sheet=textureLod(Curtain,uv,0.);
            // Open sky between the sheets adds nothing to either sum.
            if (sheet.r+sheet.g==0.) continue;
            float ribs=max(.07,1.+(sheet.a-.48)*optical.w*mix(2.08,1.12,distant));
            float energy=sheet.r*ribs;
            float localHeight=h+(.5-sheet.b)*.22;
            float hNorm=max(0.,localHeight)/sheet.b;
            float weight=(.4+1.2*u)*(1.-smoothstep(7.,13.,d));
            float profile=smoothstep(-.02-.05*softness,.027+softness*.13,localHeight)*exp2(-hNorm*2.30)*(1.-smoothstep(.58,1.,h));
            vec3 band=mix(lowerBand.rgb,middleBand.rgb,smoothstep(.065,.38,hNorm));
            band=mix(band,upperBand.rgb,smoothstep(.47,1.79,hNorm));
            emission+=band*(energy+.125*sheet.g*optical.y)*profile*weight;
            halo+=sheet.g*exp2(-max(h,0.)*4.)*weight*smoothstep(-.105,.056,localHeight)*(1.-smoothstep(.64,1.,h));
        }
        float pathWeight=travel*max(.16,abs(ray.y))/thickness;
        emission=(emission+halo*middleBand.rgb*.085*optical.y)*(17.5*invSteps)*optical.x*pathWeight;
    }
    float scattering=dynamics.w;
    // One continuous celestial sphere. Only the palette favours the horizon.
    float air=exp2(-4.25*(sqrt(ray.y*ray.y+.0016)-.04));
    // Scatter high-altitude colour in a faint, uneven veil between the curtains.
    float haze=noise3(ray*3.9+seed);
    vec3 dust=ray*10.5+vec3(haze*2.9);
    float cloud=haze+.48*noise3(dust)+.23*noise3(dust*2.26)+.11*noise3(dust*5.8);
    float mist=smoothstep(.48,1.54,cloud);
    vec3 sky=mix(zenith.rgb,horizonTint.rgb,air);
    sky+=scattering*(.69*sky*(cloud-.7)+.09*upperBand.rgb*mist*(air+.34));
    emission*=1.+.18*scattering*(cloud-.91);
    float lum=dot(emission,vec3(.2126,.7152,.0722));
    emission=max(vec3(0.),mix(vec3(lum),emission,zenith.w));
    vec3 bright=emission*emission*.26;
    return sky+(1.-sky)*(1.-exp(-emission-.26*dot(bright,vec3(.24,.69,.07))));
}

#endif

vec3 atmosphere(vec3 ray,float t) {
    if (skyParams.z<.5) return mist(ray,t);
    float radial=length(ray.xz);
    ray.xz=turn(5.6*radial+t*.024)*ray.xz;
    float arm=exp(-abs(ray.x)*10.0)*(1.0-smoothstep(.1,1.0,radial));
    return mist(ray,t)+starColor*arm*(.07+.27*noise3(ray*12.0+t*.04));
}

vec3 random3(vec3 p) {
    p=fract(p*vec3(.1031,.1030,.0973));
    p+=dot(p,p.yxz+33.33);
    return fract((p.xxy+p.yxx)*p.zyx);
}

// A sphere cuts through a jittered 3D lattice. No poles or panorama seam.
float stars(vec3 ray,float t,float pixel,float grid) {
    vec3 p=ray*grid+12.75;
    vec3 cell=floor(p);
    vec3 r=random3(cell);
    vec3 v=fract(p)-.5-(r-.5)*.42;
    float radial=dot(ray,v);
    float depth=1.0-smoothstep(.035,.115,abs(radial));
    if (depth<=0.0 || dot(v,v)>.075) return 0.0;
    float dist=length(v-ray*radial);
    float aa=max(.009,pixel*grid*.72);
    float power=(.78+.22*sin(t*(.4+.8*r.y)+r.z*6.2831853))*(.22+.78*r.z*r.z)*depth;
    float radius=.007+.018*r.x*r.x;
    float core=1.0-smoothstep(radius*.42,radius+aa,dist);
    float glow=exp2(-dist*dist*mix(220.0,600.0,r.y));
    return power*(core+.34*glow);
}

void main() {
    vec3 ray=normalize(direction);
    float pixel=length(dFdy(ray));
    float t=skyParams.x;
    float grain=fract(52.982*fract(dot(gl_FragCoord.xy,vec2(.06711,.00584))))-.5;
#ifdef NOVA_AURORA
    const bool polar=true;
#else
    const bool polar=false;
#endif
    float horizon=polar?1.:smoothstep(-.015,.094,ray.y);
    vec3 color=vec3(.025,.022,.036);
    if (horizon>0.) {
#ifdef NOVA_AURORA
        vec3 sky=northernLights(ray,random3(vec3(gl_FragCoord.xy,17.)).x);
#else
        vec3 sky=atmosphere(ray,t);
#endif
        if (skyParams.w>.5) {
            ray.xz=turn(t*.0012)*ray.xz;
            if (polar) {
                float sparkle=stars(ray,t,pixel,32.);
                float fine=stars(ray.yzx,t*.72,pixel,82.);
                sky+=mix(starColor,vec3(1.),.47)*(1.16*sparkle+.43*fine)
                    *horizonTint.w*(1.-min(.9,sky.g))*mix(.4,1.,skyParams.y);
            } else sky+=starColor*stars(ray,t,pixel,23.)*mix(.4,1.0,skyParams.y);
        }
        color=mix(color,sky,horizon);
    }
    fragColor=vec4(color+grain/255.0,1.0);
}
