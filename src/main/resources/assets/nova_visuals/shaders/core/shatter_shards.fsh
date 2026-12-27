#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:shatter.glsl>
uniform sampler2D Scene;
uniform sampler2D Frozen;
layout(location=0) in vec3 ray;
layout(location=1) in vec3 normal;
layout(location=2) in vec3 rest;
layout(location=3) in vec2 cut;
layout(location=4) flat in float shard;
layout(location=5) in vec4 frozen;
layout(location=6) flat in vec3 phase;
layout(location=0) out vec4 fragColor;

void main() {
    vec3 V=View.w>.5?View.xyz:normalize(-ray);
    vec3 N=normalize(normal);
    float facing=dot(N,V);
    if(facing<0.) { N=-N; facing=-facing; }
    float age=phase.x,kind=phase.y,flash=phase.z;
    vec3 r=random3(shard);
    bool splinter=kind>2.5;

    // The colors of the enemy stay in the glass and slowly drain out of it.
    vec2 still=frozen.xy/max(frozen.w,.0001);
    bool known=frozen.w>0. && all(greaterThan(still,vec2(.002))) && all(lessThan(still,vec2(.998)));
    vec4 seen=known?texture(Frozen,still):vec4(0.);
    vec3 body=known?seen.rgb:Core.rgb*.35*State.z;
    float moved=smoothstep(0.,.10,age);
    float clear=splinter?.8:smoothstep(.02,.55,age);

    vec2 uv=gl_FragCoord.xy*Screen.xy;
    vec2 bend=(mat3(ModelViewMat)*N).xy*(.020+.016*r.x)*moved;
    vec3 R=reflect(-V,N);
    vec3 core=Core.rgb,edge=Edge.rgb;
    vec4 plain=texture(Scene,uv),behind=texture(Scene,uv-bend);
    if(Core.w>.5 && Core.w<1.5) {
        // A prism bends every color differently.
        behind.r=texture(Scene,uv-bend*.55).r;
        behind.b=texture(Scene,uv-bend*1.6).b;
        vec3 hue=spectrum(dot(R,vec3(.55,.8,.35))+r.y+cut.x*.05);
        core=mix(core,hue,.5);
        edge=mix(edge,hue*1.15,.75);
    }

    float rim=pow(1.-facing,2.5);
    vec3 sky=mix(vec3(.30,.34,.40),vec3(.86,.95,1.05),smoothstep(-.35,.75,R.y))*State.z;
    // One wide and one tiny reflection of the sun. The tiny one flashes as the shard turns.
    float sun=(pow(max(dot(R,Sun.xyz),0.),220.)*5.+pow(max(dot(R,Sun.xyz),0.),20.)*.35)*Sun.w;
    float lamp=pow(max(dot(R,normalize(vec3(.35,.62,-.7))),0.),60.)+pow(max(dot(R,normalize(vec3(-.6,.45,.66))),0.),60.);

    vec3 glass=behind.rgb*mix(vec3(.90),core,.18)+sky*(.03+.30*rim)*(.55+.45*core);
    float own=clamp(.06+.30*rim+sun,0.,1.);
    // Painted glass: the side of a shard that carries the picture stays readable while it flies.
    float paint=(1.-clear)*(kind>1.5?.25:kind>.5?.75:1.);
    vec3 color=mix(glass,body*(1.+.22*(facing-.6)*moved),paint);
    own=mix(own,max(seen.a,known?0.:.6),paint);

    float fade=1.-smoothstep(.62,.98,age);
    float aa=max(fwidth(cut.x),1e-3);
    float broken=splinter?0.:step(cut.y,1.5);
    float line=clamp((.11-cut.x)/aa+.5,0.,1.)*min(1.,.24/aa)*broken;
    float halo=exp(-cut.x*cut.x*7.)*broken;
    if(kind>1.5 && !splinter) { line=.16; halo=.42; }
    float glow=Edge.w;
    vec3 light=(core*line*.42+edge*halo*.20)*(.35+.65*fade)*glow;
    light+=(core*.65+.35)*(sun*.8+lamp*(.16+.16*glow))*moved;
    if(splinter) light+=(edge*.30+core*.35*lamp)*glow;
    if(Core.w>3.5) {
        float field=.55+.45*sin(Offset.w*29.+r.x*6.28);
        float charge=smoothstep(0.,.12,Offset.w)*exp(-age*6.);
        color=mix(color,body*.55+edge*.065,.78*charge);
        light+=(core*line*(.55+.47*field)+edge*(.23*halo+.14*rim+.055*field))*charge*glow;
        own=max(own,charge);
    } else if(Core.w>2.5) {
        // Cauchy's n(lambda) = A + B/lambda^2, wavelengths in micrometres.
        // Project the three refracted directions separately. Violet bends the most.
        const vec3 wave=vec3(.650,.530,.435);
        vec3 eta=1./(1.48+.014/(wave*wave));
        vec3 red=refract(-V,N,eta.r),green=refract(-V,N,eta.g),blue=refract(-V,N,eta.b);
        mat3 view=mat3(ModelViewMat);
        float path=(.14+.15*r.y)*smoothstep(0.,.045,age);
        vec2 pivot=uv+path*(view*(green+V)).xy*.32;
        vec2 lo=vec2(0.),hi=vec2(1.);
        if(View.w>.5) { lo=vec2(Core.w*Burst.x+.001,.002); hi=vec2((Core.w+1.)*Burst.x-.001,.498); }
        vec3 split=vec3(texture(Scene,clamp(pivot+path*(view*(red-green)).xy,lo,hi)).r,
                        texture(Scene,clamp(pivot,lo,hi)).g,
                        texture(Scene,clamp(pivot+path*(view*(blue-green)).xy,lo,hi)).b);
        // A narrow white source fans out into separate colored caustics along each cut.
        vec3 spread=path*length(cross(N,V))*(eta.r-eta)*142.;
        vec3 stripe=(cut.x-.08-spread)/max(.075,aa*.64);
        vec3 caustic=exp(-stripe*stripe)*broken;
        float metal=smoothstep(.0,.035,age);
        float heat=exp(-age*3.1);
        vec3 obsidian=vec3(.024,.012,.024)+body*(.10+.17*r.z)+edge*(.025+.15*r.x*r.x);
        color=mix(body*.49,obsidian+split*(.065+.23*rim),metal);
        own=1.;
        light=(core*line*.46+edge*(halo*.21+rim*.14))*heat*(.34+.66*r.y);
        light+=caustic*(.17+.95*smoothstep(.55,.95,r.x))*metal*heat+split*(lamp+sun)*.74;
        if(kind>1.5) light+=edge*(splinter?.085:.13)*heat;
        if(splinter) color=obsidian;
        light*=glow;
        flash*=.095;
    } else if(Core.w>1.5) {
        // Molten glass: white-hot when it breaks, dark and heavy once it has cooled down.
        float heat=exp(-age*(2.6+2.*r.z));
        color=mix(color,body*.30+plain.rgb*.18,.75*moved*(splinter?0.:1.));
        own=max(own,.75*moved);
        light+=(edge*(.55+.5*halo)+core*heat*.6)*heat*moved*glow;
    }
    light+=(core*(.10+.75*line+.30*halo)+edge*.45*halo)*flash*glow;
    color+=light;
    own=max(own,min(1.,dot(light,vec3(.4))));

    // Melting: the last of the glass has the color of what is behind it.
    float melt=Core.w==3.?smoothstep(.36,.76,age):smoothstep(.70,1.,age);
    color=mix(color,plain.rgb,melt);
    fragColor=vec4(color,mix(clamp(plain.a+own*(1.-plain.a),0.,1.),plain.a,melt));
}
