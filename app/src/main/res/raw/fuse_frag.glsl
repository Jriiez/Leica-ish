#version 300 es
precision highp float;
in vec2 uv;
layout(location=0) out vec4 color;
uniform highp sampler2D accumulated, candidate;
uniform vec2 shiftUV;
uniform float weight, gain;
uniform int bracket;

void main() {
    vec3 a=texture(accumulated,uv).rgb;
    vec2 pos=uv+shiftUV;
    color=vec4(a,1.);
    if (any(lessThan(pos,vec2(0.))) || any(greaterThan(pos,vec2(1.)))) return;
    vec3 raw=texture(candidate,pos).rgb;
    vec3 b=clamp(raw*gain,0.,1.);
    const vec3 Y=vec3(.2126,.7152,.0722);
    float lum=dot(a,Y);
    vec3 diff=abs(a-b);
    float distanceRGB=max(max(diff.r,diff.g),diff.b);
    if (bracket!=0) {
        // Use only verified shorter exposures. Preserve the accumulated midtones.
        float peak=max(a.r,max(a.g,a.b));
        float lights=smoothstep(.72,.985,peak);
        float match=1.-smoothstep(.095,.29,distanceRGB);
        // Compressive shoulder keeps differences between lights that clipped in the base.
        vec3 mapped=mix(b, .57*b+.43*raw, smoothstep(.58,.98,b));
        color.rgb=mix(a,mapped,.84*lights*match);
    } else {
        float motion=max(abs(dot(a-b,Y)),distanceRGB*.60);
        float floorNoise=mix(.047,.021,smoothstep(.03,.56,lum));
        float stable=1.-smoothstep(floorNoise,floorNoise+.076,motion);
        // Convex temporal mean in camera-rendered space, robust to motion.
        color.rgb=mix(a,b,weight*stable);
    }
}
