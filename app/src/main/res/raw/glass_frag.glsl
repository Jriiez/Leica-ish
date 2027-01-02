#version 300 es
precision highp float;
in vec2 uv;
layout(location=0) out vec4 color;
uniform sampler2D frame, prior, frosted;
uniform vec2 sizePx, tilt, cameraPx, sheetOrigin;
uniform vec4 topBox, zoomBox, arcBox; // pusat dan ukuran dalam piksel layar, kiri atas
uniform float glassTint;
uniform float drift, density, blur, bend, rim, fade, scale, panelDp;
uniform int finish, edge, zebra, peaking, sheet;

float lum(vec3 c) { return dot(c,vec3(.2126,.7152,.0722)); }
vec3 scene(vec2 p) {
    vec3 c = texture(frame,p).rgb;
    if (fade < 1.) {
        float t=smoothstep(0.,1.,fade);
        vec2 q=(p-.5)*mix(1.-.024*drift,min(1.,scale),t)+.5;
        vec2 r=(p-.5)*mix(min(1.,1./max(scale,.01)),1.,t)+.5;
        c=mix(texture(prior,q).rgb,texture(frame,r).rgb,t);
    }
    return c;
}

// Compose reports screen coordinates from the top left. Convert once to the
// camera FBO's bottom-left convention. Never reflect the lower edge into a
// second upside-down copy when the sheet extends below the viewfinder.
// Preserve coverage separately. Outside the camera the backdrop is the
// dark UI, never a stretched row of pixels from the edge of the sensor.
vec3 cameraAt(vec2 px) {
    vec2 local=px+(sheet!=0 ? sheetOrigin : vec2(0.));
    vec2 edgePx=min(local,cameraPx-local);
    float coverage=smoothstep(0.,max(1.,3.*density),min(edgePx.x,edgePx.y));
    vec2 st=local/max(cameraPx,vec2(1.));
    vec2 guard=.5/vec2(min(textureSize(frame,0),textureSize(frosted,0)));
    return vec3(clamp(vec2(st.x,1.-st.y),guard,1.-guard),coverage);
}
vec3 focusAt(vec3 point) {return scene(point.xy)*point.z;}
vec3 diffuse(vec3 point) {
    vec2 s=point.xy;
    if(point.z<=0.) return vec3(0.);
    if (blur <= .001) return scene(s)*point.z;
    vec3 c = texture(frosted,s).rgb;
    float weight = smoothstep(0.,.24,blur);
    if (weight < 1.) c = mix(scene(s),c,weight);
    if (fade < 1.) c = mix(scene(s),c,smoothstep(.0,1.,fade));
    return c*point.z;
}

// Applied to the backdrop only. The panel is composed into an opaque
// TextureView, so tint must be mixed here exactly once, before Compose text.
vec3 softGlass(vec3 haze) {
    float vibrancy=finish==1 ? 1.15 : 1.22;
    vec3 vivid=mix(vec3(lum(haze)),haze,vibrancy);
    float alpha=mix(.32,.45,glassTint);
    return mix(clamp(vivid,0.,1.),vec3(20.,20.,22.)/255.,alpha);
}

vec3 surface(vec3 base, vec2 px, vec4 box, float radius) {
    if (box.w <= 1. || radius <= 0.) return base;
    vec2 p = px - box.xy;
    vec2 halfBox = box.zw*.5;
    vec2 cap = max(vec2(0.),halfBox-radius);
    vec2 v = p-clamp(p,-cap,cap);
    vec2 q = abs(p)-cap;
    float d = length(max(q,vec2(0.))) + min(max(q.x,q.y),0.) - radius;
    if (d > density*6.) return base;
    if (d > 0.) return base*(1.-.24*exp(-d/(1.65*density)));
    float inward = -d;
    float border = 1.-smoothstep(.4,1.+density*.54,inward);
    if (finish == 0) return mix(vec3(10.,10.,12.)/255.,vec3(.35),border*.76);
    vec3 pos = cameraAt(px);
    vec3 haze = diffuse(pos);
    bool panel = sheet != 0;
    if (finish == 1) {
        vec3 plain=softGlass(haze);
        if (panel) return plain;
        return mix(plain,vec3(.85),border*.30);
    }

    // Hanya 16% radius di tepi dalam. Bagian tengah selalu datar.
    float t = clamp(inward/max(1.,.16*min(42.*density,radius)),0.,1.);
    float band = 1.-smoothstep(0.,1.,t);
    vec2 n = v/max(length(v),.001);
    if (band > .0 && bend > .001) {
        float curved = band*(.34+.66*sqrt(max(0.,1.-t*t)));
        float displacement = bend*curved*min(radius*.56,3.6);
        vec2 refracted = px-n*displacement;
        vec3 lensUV = cameraAt(refracted);
        vec3 focused = focusAt(lensUV);
        // Pergeseran total merah–biru 1 hingga 2 piksel hanya di tepi.
        if (bend > .05) {
            float split = min(density*.64,1.85)*bend*band;
            focused.r = focusAt(cameraAt(refracted+n*split)).r;
            focused.b = focusAt(cameraAt(refracted-n*split)).b;
        }
        vec3 lens = mix(diffuse(lensUV),focused,panel ? .14 : .55);
        haze = mix(haze,lens,band*bend);
    }

    vec2 local = p/max(halfBox,vec2(1.));
    vec2 light = normalize(vec2(-.78,-1.) + tilt*vec2(.88,.62));
    float incident = dot(n,light);
    float diagonal = dot(local,light)*.7071068;
    float lobes = pow(abs(incident),5.)*(.40+.60*smoothstep(.05,.85,abs(diagonal)));
    float sweep = 1.-smoothstep(.06,.44,abs(diagonal-.30-.42*tilt.x));
    float intensity = clamp(.10 + .89*lobes + .23*pow(abs(diagonal),3.) + .12*sweep,0.,1.);
    vec3 accent = edge == 2 ? vec3(1.,.46,.38) :
                  edge == 1 ? vec3(1.,.87,.71) : vec3(.87,.95,1.);
    vec3 lightColor = mix(accent,vec3(1.),smoothstep(.35,.87,intensity));
    vec3 c=softGlass(haze);
    // Compose owns sheet borders and the static sheen, including on API 30.
    if (panel) return clamp(c+lightColor*rim*band*.105*intensity,0.,1.);
    float topLight=smoothstep(.08,.96,-n.y);
    float crown=pow(max(0.,dot(n,light)),8.);
    float ribbon=exp(-pow(abs(inward/density-1.65)/1.35,2.));
    float x=local.x-.42*tilt.x;
    float curve=exp(-abs(inward/density-(2.0+5.5*x*x))*.32);
    float glint=(.36*crown+.12*topLight)*ribbon +
        .115*curve*topLight*(1.-smoothstep(.05,1.,abs(x)));
    c+=lightColor*glint*rim;
    float shadow = exp(-inward/(2.35*density))*(1.-border);
    c *= 1.-shadow*(.27-.13*incident);
    float glow = exp(-inward/(3.8*density));
    float sheen = .040+.044*(.5-.5*local.y)+.061*sweep;
    vec3 spec = lightColor*(border*(.115+.89*intensity)+glow*(.055+.14*lobes));
    spec += accent*sheen;
    return clamp(c+spec*rim,0.,1.);
}
void main() {
    vec2 px = vec2(uv.x,1.-uv.y)*sizePx;
    if (sheet != 0) {
        float r = min((panelDp>0.? panelDp:28.)*density,min(sizePx.x,sizePx.y)*.50);
        vec4 panel = vec4(sizePx*.5,sizePx);
        color = vec4(surface(vec3(.035),px,panel,r),1.);
        return;
    }
    vec3 c = scene(uv);
    float y = lum(c);
    if (peaking != 0) {
        vec2 h = 1./vec2(textureSize(frame,0));
        vec2 gradient = vec2(lum(scene(uv+vec2(h.x,0.)))-y,lum(scene(uv+vec2(0.,h.y)))-y);
        c = mix(c, vec3(.1,1.,.74),smoothstep(.10,.20,length(gradient))*.9);
    }
    if (zebra != 0 && max(max(c.r,c.g),c.b)>.915 && mod((px.x+px.y)/density,8.)<4.)
        c = mix(c,vec3(1.,.57,0.),.72);
    if (all(lessThanEqual(abs(px-topBox.xy),topBox.zw*.5+6.*density)))
        c = surface(c,px,topBox,topBox.w*.5);
    if (all(lessThanEqual(abs(px-zoomBox.xy),zoomBox.zw*.5+6.*density)))
        c = surface(c,px,zoomBox,zoomBox.w*.5);
    // Circular segment under the Compose scale. Opaque matte skips all sampling.
    if (arcBox.z > 0. && px.y < arcBox.w && px.y > arcBox.y-arcBox.z-6.*density) {
        float d = length(px-arcBox.xy)-arcBox.z;
        if (d < density*5.) {
            vec3 lens = surface(c,px,vec4(arcBox.xy,vec2(arcBox.z*2.)),arcBox.z);
            if (finish != 0 && d < 0.) lens *= mix(1.,.41,smoothstep(0.,density*8.,-d));
            c = lens;
        }
    }
    color = vec4(c,1.);
}
