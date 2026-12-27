#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:shatter.glsl>
uniform sampler2D Frozen;
uniform sampler2D BodySkin;
uniform sampler2D Helmet;
uniform sampler2D Chest;
uniform sampler2D Legs;
uniform sampler2D Boots;
layout(location=4) in vec2 armorUV;
layout(location=5) flat in int equipment;
layout(location=3) in vec4 skin;
layout(location=0) in vec4 frozen;
layout(location=1) in vec3 eyeRay;
layout(location=2) in float pull;
layout(location=6) in vec4 rest;
layout(location=0) out vec4 fragColor;
/** The body goes pixel by pixel. Returns how hot a pixel is just before it is gone, below zero once it is gone. */
float ember(float gone,float spread) {
    // The faces of a box lie on whole numbers, so the cells are moved away from them.
    vec3 cell=floor(rest.xyz+.37);
    float when=mix(random3(dot(cell,vec3(1.,37.,71.))).x,clamp(rest.w/1.15,0.,1.),spread);
    float left=when*.86+.14-gone;
    return left<=0.?-1.:1.-smoothstep(0.,.17,left);
}
void main() {
    vec3 center=mat3(ModelViewMat)*(Offset.xyz+Middle.xyz);
    float depth=View.w>.5?1.:center.z/min(-.0001,eyeRay.z);
    vec2 local=eyeRay.xy*depth-center.xy;
    float r=length(local);
    float size=horizon(Offset.w/Burst.w);
    if(pull>=.995 || (Core.w<6. && r<size*1.03)) discard;
    vec2 uv=frozen.xy/max(frozen.w,.0001);
    bool known=frozen.w>0. && all(greaterThan(uv,vec2(0.))) && all(lessThan(uv,vec2(1.)));
    vec3 body=known?texture(Frozen,uv).rgb:Edge.rgb*.26;
    if(Core.w>=6.) {
        vec3 n=mat3(ModelViewMat)*riftNormal();
        float gap=dot(eyeRay-center-mat3(ModelViewMat)*riftOffset(),n);
        vec3 normal=normalize(cross(dFdx(eyeRay),dFdy(eyeRay)));
        vec3 V=View.w>.5?vec3(0.,0.,1.):normalize(-eyeRay);
        float side=1.-abs(dot(normal,V));
        float reveal=smoothstep(.05,.46,pull);
        bool mob=Burst.y>1.5;
        vec4 painted=skin.z>.5?texture(BodySkin,skin.xy):vec4(Edge.rgb*.20,1.);
        if(mob && skin.z>.5 && painted.a<.1) discard;
        vec3 material=painted.rgb;
        if(!mob && skin.z>.5) {
            // The second layer of the skin lies on the first one.
            vec2 over=skin.y<.25?vec2(.5,0.):skin.y<.5?vec2(0.,.25):skin.x<.5?vec2(-.25,0.):vec2(.25,0.);
            vec4 coat=texture(BodySkin,skin.xy+over);
            material=mix(material,coat.rgb,coat.a);
        }
        float visible=known?smoothstep(.035,.31,skin.w):0.;
        float ambient=View.w>.5?1.:clamp(State.z,.24,1.);
        body=mix(material*ambient,body,visible*(1.-max(0.,skin.z-1.)));
        float shade=.5+.5*max(0.,dot(normal,normalize(vec3(-.44,.78,.54))));
        if(equipment!=0) {
            vec4 texel=equipment==1?texture(Helmet,armorUV):equipment==2?texture(Chest,armorUV):
                       equipment==3?texture(Legs,armorUV):texture(Boots,armorUV);
            if(texel.a<.2) discard;
            body=texel.rgb*(.42+.58*ambient)*shade;
        } else if(mob) {
            // What was seen at the last moment has clothes and wool as well. The other sides come from the texture.
            float seen=known?smoothstep(.05,.20,skin.w):0.;
            body=mix(material*max(.35,ambient)*mix(.62,1.,shade),texture(Frozen,uv).rgb,seen);
        } else if(skin.z>.5) {
            body=material*max(.35,ambient);
        }
        if(Core.w==7.) {
            float age=Offset.w/Burst.w,since=(age-.512)*Burst.w;
            float hot=ember((age-.545)/.30,.62);
            if(hot<0.) discard;
            body*=equipment==0?shade:1.;
            // Light from the seal below, then the blow fills the body from inside.
            float low=smoothstep(.02,.25,age)*(.5-.5*normal.y)*.30+smoothstep(.02,.25,age)*.10*side;
            float blow=since>0.?exp(-since*3.2):0.;
            vec3 color=body*(1.-.55*hot)+Edge.w*(Edge.rgb*(low+.42*blow*(.35+side))+Core.rgb*.16*blow);
            color+=(Edge.rgb*hot*1.15+Core.rgb*hot*hot*hot*1.1)*(.45+.55*Edge.w);
            fragColor=vec4(color,1.);
            return;
        }
        float contact=exp(-abs(gap)*9.);
        float edgeLight=pow(side,2.)*.54+.13+max(0.,dot(normal,-n))*.39;
        vec3 color=body*mix(1.,shade,reveal)+Edge.w*(Edge.rgb*edgeLight*reveal+
                   mix(Edge.rgb,Core.rgb,contact)*contact*1.35);
        float sink=smoothstep(.44,.94,pull),burn=ember((pull-.52)/.42,0.);
        if(burn<0.) discard;
        color=mix(color,Edge.rgb*.30+body*.22,sink);
        color+=(Edge.rgb*burn+Core.rgb*burn*burn*burn)*(.4+.6*Edge.w);
        fragColor=vec4(color,1.);
        return;
    }
    float hot=smoothstep(.04,.77,pull);
    float burn=ember((pull-.30)/.62,.0);
    if(burn<0.) discard;
    vec3 color=mix(body,body*.60+mix(Edge.rgb,Core.rgb,hot)*.42*Edge.w,hot);
    color+=(Edge.rgb*burn+Core.rgb*burn*burn*burn)*(.4+.6*Edge.w);
    // Reveal the near side of the tilted disc as it crosses the silhouette.
    vec2 d=local/max(.0001,size);
    float across=dot(d,vec2(-sin(.29),cos(.29)));
    float band=(1.-smoothstep(.04,.31,abs(across+.14)))*(1.-smoothstep(2.4,3.8,length(d)));
    float alpha=smoothstep(1.25,2.1,length(d))*(1.-smoothstep(.48,.91,pull))*(1.-band);
    fragColor=vec4(color,alpha);
}
