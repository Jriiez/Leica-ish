#version 300 es
#ifdef CAMERA_OES
#extension GL_OES_EGL_image_external_essl3 : require
#endif
precision highp float;
in vec2 uv;
layout(location=0) out vec4 color;
#ifdef CAMERA_OES
uniform highp samplerExternalOES source;
in highp vec2 sensorUV;
#else
uniform sampler2D source;
#endif
uniform int videoTone, detail, look, portrait, shadowLift, cinema, fakeLog, lutMode, nativeJpeg;
uniform float midCurve, cubeSize;
uniform highp sampler3D lutTexture;
uniform vec3 lowBound, highBound;

vec3 finishColor(vec3 c) {
    if (lutMode == 1) {
        float l = dot(c,vec3(.2126,.7152,.0722));
        c = mix(vec3(l),c,.88) * vec3(1.05,1.,.998) + vec3(-.012,.004,.028)*(1.-l);
    } else if (lutMode == 2) {
        c = c*vec3(1.075,1.012,.895)+vec3(.025,.004,.013);
    } else if (lutMode == 3 && cubeSize > 1.) {
        vec3 idx = clamp((c-lowBound)/(highBound-lowBound),0.,1.);
        c = texture(lutTexture,(idx*(cubeSize-1.)+.5)/cubeSize).rgb;
    }
    return clamp(c,0.,1.);
}
#ifndef CAMERA_OES
uniform mat4 frameToBuffer;
#endif
uniform float contrast, vignette, grain, warmth, tint;

vec3 fetchColor(vec2 p) {
#ifdef CAMERA_OES
    return texture(source,sensorUV).rgb;
#else
    return texture(source,(frameToBuffer*vec4(p,0.,1.)).xy).rgb;
#endif
}

float noiseAt(vec2 p) {
    // Koordinat dinormalisasi agar grain tidak mengikuti ukuran layar atau waktu.
    vec3 a = fract(vec3(floor(p * 1776.0), 27.0) * vec3(.1031,.1030,.0973));
    a += dot(a, a.yzx + 33.33);
    return fract((a.x + a.y) * a.z) - .5;
}

float curve(float y, float k) {
    float a = clamp(y, 0., 1.);
    float s = a*a*(3.0 - 2.0*a);
    float v = mix(a,s,k);
    // Shoulder halus dan monoton di atas 78%.
    float over = max(0., v - .78);
    return min(.78, v) + .24 * (1.0 - exp(-over/.24));
}

vec3 grade(vec3 c, vec2 p) {
    const vec3 Y = vec3(.2126,.7152,.0722);
    c *= 1.0 + warmth * vec3(.115,.014,-.13) + tint * vec3(.05,-.077,.05);
    // SDR creative flat curve, deliberately separate from native 10-bit LOG.
    if (fakeLog != 0) {
        c = max(c,vec3(0.));
        c = .102 + .758 * log(1.+3.*c)/log(4.);
        return mix(vec3(dot(c,Y)),c,.72);
    }
    // Luminance-preserving toe. Leave true black and speculars pinned.
    float luma = max(0.,dot(c,Y));
    if (shadowLift != 0) {
        float toe = (1.-smoothstep(.08,.60,luma))*.74/(1.+4.*luma);
        c *= 1.+toe;
    } else if (look==0) {
        c *= 1.+(videoTone==1 ? .125 : .10)*(1.-smoothstep(.03,.43,luma));
    }
    if (cinema != 0) {
        float l = dot(c,Y);
        c = c*mix(vec3(.91,1.,1.06),vec3(1.055,1.,.94),smoothstep(0.,1.,l));
    }
    c += midCurve*.76*c*(1.-c);
    float y = dot(c,Y);
    float mid = smoothstep(.10,.44,y) * (1.0-smoothstep(.65,.95,y));
    float skin = smoothstep(.005,.09,c.r-c.g) * smoothstep(.00,.07,c.g-c.b)
                 * (1.0-smoothstep(.28,.60,c.r-c.b));
    float k = look == 2 ? .74 : (look == 1 ? .29 : .36);
    if (look==0 && videoTone!=0) k=.14;
    if (shadowLift!=0 && look!=2) k*=.54;
    if (look == 2) {
        y = dot(c,vec3(.31,.60,.09));
        c = vec3(curve(y,k+.25*contrast));
    } else {
        float sat = videoTone!=0 ? .99 : .96;
        if (look == 1) {
            float warmMask = smoothstep(.01,.34,c.r-c.b);
            sat = 1.02 + mid * (.14 + .095 * warmMask) * (1.0 - .83*skin);
        }
        if (portrait != 0) sat *= 1.0-.05*skin;
        float lum = curve(y, k+.32*contrast - float(portrait)*.09);
        if (look==0 && videoTone!=0) {
            // Keep highlight transitions gradual, retain neutral greys and headroom.
            float d=max(0.,lum-.73);
            lum=min(.73,lum)+d/(1.+.68*d);
            sat*=1.-.09*smoothstep(.68,1.,y);
        }
        c = vec3(lum) + (c-y) * sat * min(1.0, (lum+.02)/(y+.02));
    }
    float d = length((p - .5) * vec2(1.18,1.0));
    c *= 1.0 - (vignette*.49 + float(portrait)*.12) * smoothstep(.23,.78,d);
    if (grain > 0.0) c += noiseAt(p) * grain * (.052 + mid*.05);
    return clamp(c,0.,1.);
}

void main() {
#ifdef CAMERA_OES
    vec2 p = vec2(uv.x,1.-uv.y);
#else
    // Baris pertama glReadPixels langsung menjadi baris atas Bitmap.
    vec2 p = uv;
#endif
    vec3 inputColor = fetchColor(p);
#ifndef CAMERA_OES
    if (detail!=0 && nativeJpeg==0) {
        const vec3 Y=vec3(.2126,.7152,.0722);
        vec2 q=(frameToBuffer*vec4(p,0.,1.)).xy;
        vec2 stepUV=1./vec2(textureSize(source,0));
        vec3 a=texture(source,q+vec2(stepUV.x,0.)).rgb;
        vec3 b=texture(source,q-vec2(stepUV.x,0.)).rgb;
        vec3 d=texture(source,q+vec2(0.,stepUV.y)).rgb;
        vec3 e=texture(source,q-vec2(0.,stepUV.y)).rgb;
        vec3 local=(a+b+d+e)*.25;
        float y=dot(inputColor,Y);
        float high=dot(inputColor-local,Y);
        float edge=max(abs(dot(a-b,Y)),abs(dot(d-e,Y)));
        float strength=smoothstep(.025,.11,edge)*(1.-smoothstep(.32,.76,edge));
        float dark=1.-smoothstep(.045,.35,y);
        float snr=1.-smoothstep(.018,.085,edge+abs(high));
        inputColor=mix(inputColor,local,snr*(.16+.32*dark));
        inputColor+=clamp(high*.34,-.022,.022)*strength*(1.-.8*dark)*(1.-smoothstep(.8,.97,y));
    }
#endif
    color = vec4(nativeJpeg != 0 ? inputColor : finishColor(grade(inputColor,p)),1.);
}
