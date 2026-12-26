// What the ground of every scene in the lobby shows, see LobbyStage: the light with which the first two come, and the way between
// them while one of them goes to the world of the other. The winter has its own, see lobby_scene.fsh.
vec3 joined(vec3 c,vec2 at) {
    vec3 A=ColorModulator.rgb,light_=mix(A,vec3(1.),.40);
    vec2 a=TextureMat[3].xy,b=TextureMat[3].zw,u=at-a,v=at-b;
    if (TextureMat[1].z>.006) c+=light_*exp(-dot(u,u)*1.9)*TextureMat[1].z*.42;
    if (TextureMat[1].w>.006) c+=light_*exp(-dot(v,v)*1.9)*TextureMat[1].w*.42;
    float way=ColorModulator.a;
    if (way>0.) {
        vec2 d=b-a,q=at-.5*(a+b);
        float wide=max(length(d),1e-3);
        d/=wide;
        float off=dot(q,vec2(-d.y,d.x)),along_=1.-abs(dot(q,d))/max(.5*wide-.55,1e-3);
        if (abs(off)<.09 && along_>0.) c=mix(c,light_,way*smoothstep(0.,.35,along_)*exp(-off*off*900.)*(.35+.65*pow(.5+.5*sin(dot(at,d)*14.-TextureMat[0].x*5.),3.)));
    }
    return c;
}