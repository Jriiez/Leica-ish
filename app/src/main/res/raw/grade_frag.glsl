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
uniform int ultraClean, videoTone, detail, look, portrait, shadowLift, cinema, fakeLog, lutMode, nativeJpeg;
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
uniform float leicaMix, toneBias, contrast, vignette, grain, warmth, tint;

vec3 fetchColor(vec2 p) {
#ifdef CAMERA_OES
    return texture(source,sensorUV).rgb;
#else
    return texture(source,(frameToBuffer*vec4(p,0.,1.)).xy).rgb;
#endif
}

// Four bilinear taps cover the neighbourhood in source coordinates, so
// zoom, producer crop, Y inversion and 90° rotations preserve the footprint.
vec3 cleanUltra(vec3 center,vec2 p) {
#ifdef CAMERA_OES
    vec2 st=sensorUV;
#else
    vec2 st=(frameToBuffer*vec4(p,0.,1.)).xy;
#endif
    vec2 dx=.86*dFdx(st), dy=.86*dFdy(st);
    vec3 a=texture(source,st+dx+dy).rgb, b=texture(source,st-dx-dy).rgb;
    vec3 c=texture(source,st+dx-dy).rgb, d=texture(source,st-dx+dy).rgb;
    const vec3 Y=vec3(.2126,.7152,.0722);
    vec3 local=(a+b+c+d)*.25;
    float l=dot(local,Y);
    float edge=max(abs(dot(a-b,Y)),abs(dot(c-d,Y)));
    float flatArea=1.-smoothstep(.06,.235,edge);
    float dark=1.-smoothstep(.18,.74,l);
    float diff=dot(center-local,Y);
    float conf=flatArea*(1.-smoothstep(.17,.36,abs(diff)));
    // Suppress chroma speckles more strongly than luminance texture.
    vec3 chroma=center-local-vec3(diff);
    return clamp(center-chroma*conf*(.56+.32*dark)-diff*conf*(.28+.45*dark),0.,1.);
}

float noiseAt(vec2 p) {
    // Koordinat dinormalisasi agar grain tidak mengikuti ukuran layar atau waktu.
    vec3 a = fract(vec3(floor(p * 1776.0), 27.0) * vec3(.1031,.1030,.0973));
    a += dot(a, a.yzx + 33.33);
    return fract((a.x + a.y) * a.z) - .5;
}

// All three destinations (OES, still and recorder) use the same SDR transfer.
// Smooth cubic toe, a middle-grey lift and a rational shoulder with unit slope.
float film(float l, float k) {
    float x=clamp(l,0.,1.);
    float y=mix(x,x*x*(3.-2.*x),clamp(k,0.,.90));
    float excess=max(y-.76,0.);
    return min(.76,y)+excess/(1.+.96*excess);
}

float clarity(vec3 rgb) {
    const vec3 bw=vec3(.30,.62,.08);
#ifdef CAMERA_OES
    vec2 q=sensorUV;
#else
    vec2 q=(frameToBuffer*vec4(uv,0.,1.)).xy;
#endif
    float footprint=look==1 ? 2.35 : 1.55;
    vec2 dx=dFdx(q)*footprint, dy=dFdy(q)*footprint;
    vec3 mean=.25*(texture(source,q+dx).rgb+texture(source,q-dx).rgb+
                    texture(source,q+dy).rgb+texture(source,q-dy).rgb);
    float diff=dot(rgb-mean,bw);
    return clamp(diff,-.045,.045)*smoothstep(.004,.035,abs(diff));
}

vec3 grade(vec3 rgb, vec2 p) {
    const vec3 Y=vec3(.2126,.7152,.0722);
    vec3 c=rgb*(1.+warmth*vec3(.153,.016,-.162)+tint*vec3(.05,-.077,.05));
    // TONA changes shadow density most and leaves the white point fixed.
    c+=.84*toneBias*c*(1.-c)*(1.-.42*c);
    if(fakeLog!=0) {
        c=.102+.758*log(1.+3.*max(c,vec3(0.)))/log(4.);
        return mix(vec3(dot(c,Y)),c,.72);
    }
    if(shadowLift!=0) {
        float l=dot(c,Y);
        c*=1.+(1.-smoothstep(.08,.60,l))*.79/(1.+4.*l);
    }
    if(cinema!=0) c*=mix(vec3(.91,1.,1.06),vec3(1.055,1.,.94),smoothstep(0.,1.,dot(c,Y)));
    c=clamp(c+.76*midCurve*c*(1.-c),0.,1.);
    float y=dot(c,Y);
    float mid=smoothstep(.06,.40,y)*(1.-smoothstep(.65,1.,y));
    float skin=smoothstep(.005,.09,c.r-c.g)*smoothstep(.005,.09,c.g-c.b)
               *(1.-smoothstep(.25,.54,c.r-c.b));
    if(look==3) return c;
    float k=look==2 ? .82 : (look==1 ? .545 : .57);
    if(shadowLift!=0) k*=.61;
    if(videoTone!=0) k-=.035;
    k+=contrast*.34-float(portrait)*.07;
    vec3 outputRGB;
    if(look==2) {
        float l=dot(c,vec3(.30,.62,.08))+.41*clarity(rgb);
        outputRGB=vec3(film(l+.06*l*(1.-l),k));
    } else {
        float red=smoothstep(.035,.4,c.r-max(c.g,c.b));
        float gold=smoothstep(.025,.40,min(c.r,c.g)-c.b);
        float leaf=smoothstep(.015,.26,c.g-max(c.r,c.b));
        float hue=max(red,max(gold,leaf));
        float sat=look==1 ? 1.045+mid*(.21+.08*hue)*(1.-.86*skin)
                          : .915+.11*hue*(1.-skin)+.045*skin;
        sat*=1.-.09*smoothstep(.72,1.,y)-.045*float(portrait)*skin;
        float lift=look==1 ? .148 : .092;
        float relief=0.;
        if(look==1) {
            // More density in blue and cyan skies, neutral highlights stay neutral.
            float blue=smoothstep(.025,.27,min(c.b-c.r,(c.b-c.g)*1.8));
            float protect=smoothstep(.008,.07,c.r-c.g)*smoothstep(.004,.055,c.g-c.b)
                          *(1.-smoothstep(.32,.57,c.r-c.b));
            float accent=max(.062*leaf,.047*max(red,gold));
            sat+=(.103*blue+accent)*(1.-.95*protect)*(1.-smoothstep(.78,.98,y));
            lift+=.05*protect-.043*blue;
            k-=.065*protect;
            // Luma-only, bounded to ~3 code values. Avoid noise in dark skies,
            // sharpening skin and drawing halos on backlit silhouettes.
            relief=.265*clarity(rgb)*mid*(1.-.82*protect);
        }
        float lum=clamp(film(y+lift*y*(1.-y),k)+relief,0.,1.);
        vec3 chroma=(c-y)*sat*min(1.,(lum+.035)/(y+.035));
        // Compress chroma together at the gamut boundary instead of clipping channels.
        float upper=max(chroma.r,max(chroma.g,chroma.b));
        float lower=-min(chroma.r,min(chroma.g,chroma.b));
        float gain=min(1.,min((1.-lum)/max(.0001,upper),lum/max(.0001,lower)));
        outputRGB=vec3(lum)+gain*chroma;
    }
    vec2 d=(p-.5)*vec2(1.08,1.);
    float fall=smoothstep(.05,.55,dot(d,d));
    outputRGB*=1.-vignette*.69*fall;
    if(grain>0.) outputRGB+=noiseAt(p)*grain*(.045+mid*.052);
    if (leicaMix>=1.) return clamp(outputRGB,0.,1.);
    return clamp(mix(c,outputRGB,leicaMix),0.,1.);
}
void main() {
#ifdef CAMERA_OES
    vec2 p = vec2(uv.x,1.-uv.y);
#else
    // Baris pertama glReadPixels langsung menjadi baris atas Bitmap.
    vec2 p = uv;
#endif
    vec3 inputColor = fetchColor(p);
    if (ultraClean!=0 && nativeJpeg==0) inputColor=cleanUltra(inputColor,p);
#ifndef CAMERA_OES
    if (detail!=0 && nativeJpeg==0 && ultraClean==0) {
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
