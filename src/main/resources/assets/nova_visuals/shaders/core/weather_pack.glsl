// The part between a shader pack and the weather, see Seasons.
bool nova_on=false,nova_known=false;
void nova_season() {
    over=vec4(0.0);
    tinge=vec4(0.0);
    if (Amount.x+Amount.y+Autumn.x+Autumn.y<=0.0) return;
    nova_on=true;
    Spot=nova_At;
    vec3 n=cross(dFdx(nova_At),dFdy(nova_At));
    n*=inversesqrt(max(dot(n,n),1e-20));
    Face=dot(n,Spot)>0.0?-n:n;
    // The biome colors the leaves and the grass, and the pack will do that after this.
    float most=max(max(nova_Own.r,nova_Own.g),max(nova_Own.b,0.004));
    Tint=max(nova_Own/most,vec3(0.04));
}
vec4 nova_painted(vec4 c) {
    // Nothing lies in the holes between the leaves.
    if (!nova_on || c.a<0.05) return c;
    if (!nova_known) {
        nova_known=true;
        if (Autumn.x+Autumn.y>0.0) nova_autumn();
        if (Amount.x+Amount.y>0.0) nova_snow();
    }
    vec3 own=c.rgb*Tint;
    float share=tinge.a>0.0?tinge.a*greenness(own):0.0;
    own=mix(own,tinge.rgb*dot(own,vec3(0.30,0.59,0.11)),share);
    // The colors of the biomes are not quite bright.
    float dim=min(min(Tint.r,Tint.g),Tint.b)<0.94?1.24:1.0;
    own=own*(1.0-over.a)+over.rgb*dim;
    return vec4(own/Tint,c.a);
}
