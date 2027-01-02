#!/usr/bin/env python3
"""Validasi shader sumber dengan konteks ES 3 nyata lewat Mesa EGL di Linux."""
from ctypes import (CDLL, c_int as I, c_uint as U, c_void_p as P, c_float as F,
                    c_char_p as Str, byref, POINTER, create_string_buffer, CFUNCTYPE)
from pathlib import Path
import os
os.environ.setdefault("EGL_PLATFORM", "surfaceless")
os.environ.setdefault("LIBGL_ALWAYS_SOFTWARE", "1")
egl = CDLL("libEGL.so.1")
gl = CDLL("libGLESv2.so.2")
src = Path(__file__).resolve().parents[1] / "app/src/main/res/raw"


def bind(lib, name, result, *params):
    impl = getattr(lib, name)
    impl.restype, impl.argtypes = result, params
    return impl


def setup(width, height):
    d = bind(egl, "eglGetDisplay", P, P)(None)
    assert bind(egl, "eglInitialize", I, P, P, P)(d, None, None)
    assert bind(egl, "eglBindAPI", I, U)(0x30A0)
    attrs = [0x3033, 1, 0x3040, 64, 0x3024, 8, 0x3023, 8, 0x3022, 8, 0x3021, 8, 0x3038]
    config, num = P(), I()
    assert bind(egl, "eglChooseConfig", I, P, P, P, I, P)(
        d, (I*len(attrs))(*attrs), byref(config), 1, byref(num)) and num.value
    ctx = bind(egl, "eglCreateContext", P, P, P, P, P)(
        d, config, None, (I*3)(0x3098, 3, 0x3038))
    surf = bind(egl, "eglCreatePbufferSurface", P, P, P, P)(
        d, config, (I*5)(0x3057, width, 0x3056, height, 0x3038))
    assert bind(egl, "eglMakeCurrent", I, P, P, P, P)(d, surf, surf, ctx)
    info = bind(gl, "glGetString", Str, U)
    print(info(0x1F02).decode(), "/", info(0x1F01).decode())
    return d, ctx


def program(frag, oes=False):
    pid = gl.glCreateProgram()
    for typ, name in [(0x8B31, "screen_vert"), (0x8B30, frag)]:
        shader = gl.glCreateShader(typ)
        code = (src / (name+".glsl")).read_bytes()
        if oes:
            code = code.replace(b"#version 300 es", b"#version 300 es\n#define CAMERA_OES 1")
        gl.glShaderSource(shader, 1, byref(Str(code)), None)
        gl.glCompileShader(shader)
        ok, log = I(), create_string_buffer(6000)
        gl.glGetShaderiv(shader, 0x8B81, byref(ok))
        gl.glGetShaderInfoLog(shader, len(log), None, log)
        assert ok.value, (name, log.value)
        gl.glAttachShader(pid, shader)
        gl.glDeleteShader(shader)
    gl.glLinkProgram(pid)
    gl.glGetProgramiv(pid, 0x8B82, byref(ok))
    gl.glGetProgramInfoLog(pid, len(log), None, log)
    assert ok.value, log.value
    print("LINK", frag, "OES" if oes else "2D", "OK")
    return pid


def uniform(pid, name, *values):
    loc = gl.glGetUniformLocation(pid, name.encode())
    assert loc >= 0, name
    if len(values) == 1 and isinstance(values[0], int):
        gl.glUniform1i(loc, values[0])
    else:
        getattr(gl, "glUniform%df" % len(values))(loc, *[F(v) for v in values])


def matrix(pid, name, m):
    slot=gl.glGetUniformLocation(pid,name.encode())
    assert slot >= 0, name
    gl.glUniformMatrix4fv(slot,1,0,(F*16)(*m))


def signed(a,b,c,d,sx=1.,sy=1.):
    return (a*sx,c*sy,0,0,b*sx,d*sy,0,0,0,0,1,0,
            .5-(a+b)*sx*.5,.5-(c+d)*sy*.5,0,1)


def texture(w,h,data=None,target=0x0DE1):
    tex=U()
    gl.glGenTextures(1,byref(tex))
    gl.glBindTexture(target,tex)
    for key in [0x2801,0x2800]:
        gl.glTexParameteri(target,key,0x2601)
    for key in [0x2802,0x2803]:
        gl.glTexParameteri(target,key,0x812F)
    if target==0x0DE1:
        gl.glTexImage2D(target,0,0x1908,w,h,0,0x1908,0x1401,data)
    return tex.value


def extension(name,result,*args):
    addr=bind(egl,'eglGetProcAddress',P,Str)(name.encode())
    assert addr, name
    return CFUNCTYPE(result,*args)(addr)


def render(w=144,h=192):
    out=create_string_buffer(4*w*h)
    gl.glViewport(0,0,w,h)
    gl.glDrawArrays(4,0,3)
    gl.glReadPixels(0,0,w,h,0x1908,0x1401,out)
    assert not gl.glGetError()
    return out.raw


W,H=144,192
d,ctx=setup(192,192)
tone=program("grade_frag")
external=program("grade_frag",True)
program("ingress_frag",True)
glass=program("glass_frag")
kernel=program("frost_frag")
copy=program("blit_frag")
for programId in (tone,external):
    gl.glUseProgram(programId)
    uniform(programId,"lutTexture",3)
    uniform(programId,"leicaMix",1.)
pixels=bytes(v for y in range(144) for x in range(192)
             for v in (int(255*x/191),int(255*y/143),255*((x//3+y//5)%2),255))
source=texture(192,144,pixels)
gl.glUseProgram(copy)
assert render(192,144)==pixels
gl.glUseProgram(tone)
portrait=signed(0,1,-1,0)
matrix(tone,"frameToBuffer",portrait)
looks=[]
for i in range(3):
    uniform(tone,"look",i)
    uniform(tone,"grain",.04)
    out=render()
    assert out==render()
    looks.append(out)
assert len(set(looks))==3
assert looks[2][0::4]==looks[2][1::4]==looks[2][2::4]
assert looks[0][1] > looks[0][0] and looks[0][-4] > looks[0][-3]
uniform(tone,"look",0)
uniform(tone,"grain",0.)
print("PIXEL profil, monokrom, orientasi dan grain OK")

baseLook=render()
uniform(tone,"leicaMix",0.)
neutral=render()
uniform(tone,"nativeJpeg",1)
assert render()==neutral and neutral!=baseLook
uniform(tone,"nativeJpeg",0)
uniform(tone,"leicaMix",.50)
middle=render()
assert max(abs(a+b-2*c) for a,b,c in zip(neutral,baseLook,middle))<=2
uniform(tone,"leicaMix",1.)
for parameter in ["toneBias","warmth","vignette"]:
    uniform(tone,parameter,.58)
    assert render()!=baseLook
    uniform(tone,parameter,0.)
print("Leica Mix 0 / 50 / 100, TONA, vignette and warmth OK")
for key in ("shadowLift","cinema","fakeLog"):
    uniform(tone,key,1)
    assert render()!=baseLook
    uniform(tone,key,0)
for m in (1,2):
    uniform(tone,"lutMode",m)
    assert render()!=baseLook
gl.glActiveTexture(0x84C3)
cube=texture(0,0,target=0x806F)
gl.glPixelStorei(0x0CF5,1)
gl.glTexImage3D(0x806F,0,0x8051,2,2,2,0,0x1907,0x1401,bytes([16,73,131]*8))
gl.glPixelStorei(0x0CF5,4)
gl.glActiveTexture(0x84C0)
uniform(tone,"lutMode",3)
uniform(tone,"cubeSize",2.)
uniform(tone,"highBound",1.,1.,1.)
assert render()==bytes([16,73,131,255])*(144*192)
uniform(tone,"lutMode",0)
print("LOG SDR, night, cinema, LUT preset dan LUT RGB 3D OK")
# EGLImage yang sama diikat ke GL_TEXTURE_2D dan EXTERNAL_OES.
# Verifikasi terhadap semua signed permutation BufferQueue, kedua kamera dan crop.
create=extension("eglCreateImageKHR",P,P,P,U,P,P)
destroy=extension("eglDestroyImageKHR",I,P,P)
image=create(d,ctx,0x30B1,source,(I*3)(0x30D2,1,0x3038))
assert image
oes=texture(0,0,target=0x8D65)
extension("glEGLImageTargetTexture2DOES",None,U,P)(0x8D65,image)
assert not gl.glGetError()
count=0
for profile in (0,1):
    for shader in (tone,external):
        gl.glUseProgram(shader)
        uniform(shader,"look",profile)
    for facing in [1,-1]:
        for w,h in [(144,192),(108,192),(86,192),(144,144)]:
            a=w/h
            xspan=min(1.,a/.75)
            yspan=min(1.,.75/a)
            orient=signed(0,1,-1,0,yspan,xspan) if facing==1 else signed(0,-1,-1,0,yspan,xspan)
            gl.glUseProgram(tone)
            matrix(tone,"frameToBuffer",orient)
            photo=render(w,h)
            gl.glUseProgram(external)
            matrix(external,"frameToBuffer",orient)
            for swap in (False,True):
                for sx in (-1,1):
                    for sy in (-1,1):
                        l,m,n,o=(0,sx,sy,0) if swap else (sx,0,0,sy)
                        matrix(external,"producer",signed(l,m,n,o))
                        matrix(external,"queueInverse",signed(l,n,m,o))
                        screen=render(w,h)
                        rows=[screen[i:i+4*w] for i in range(0,len(screen),4*w)]
                        # Baris GL berawal dari bawah, sedangkan Bitmap dibaca dari atas.
                        actual=b''.join(rows[::-1])
                        assert max(abs(a-b) for a,b in zip(actual,photo)) <= 1,(facing,w,h,swap,sx,sy)
                        count+=1
for shader in (tone,external):
    gl.glUseProgram(shader)
    uniform(shader,"look",0)
assert destroy(d,image)
print("OES ↔ JPEG 2D",count,"kombinasi rotasi/mirror/crop lulus, toleransi 1/255")
# Blur dua FBO 1/4 dan tiga pass aktual
a,b=texture(W//4,H//4),texture(W//4,H//4)
fb=U()
gl.glGenFramebuffers(1,byref(fb))
gl.glBindFramebuffer(0x8D40,fb)
gl.glUseProgram(kernel)
for i,(tex,target,x,y) in enumerate([(source,a,1/192,1/144),(a,b,3/W,0.),(b,a,0.,3/H)]):
    gl.glFramebufferTexture2D(0x8D40,0x8CE0,0x0DE1,target,0)
    assert gl.glCheckFramebufferStatus(0x8D40)==0x8CD5
    gl.glBindTexture(0x0DE1,tex)
    uniform(kernel,"stepUV",x,y)
    uniform(kernel,"downsample",1 if i==0 else 0)
    blurred=render(W//4,H//4)
assert max(blurred[2::4])-min(blurred[2::4])<170
gl.glBindFramebuffer(0x8D40,0)
gl.glBindTexture(0x0DE1,source)
gl.glActiveTexture(0x84C1)
gl.glBindTexture(0x0DE1,a)
gl.glActiveTexture(0x84C0)
gl.glUseProgram(copy)
plain=render()
gl.glUseProgram(glass)
uniform(glass,"frosted",1)
uniform(glass,"sizePx",float(W),float(H))
uniform(glass,"cameraPx",float(W),float(H))
uniform(glass,"topBox",72.,46.,120.,68.)
uniform(glass,"zoomBox",72.,151.,100.,54.)
uniform(glass,"density",1.)
uniform(glass,"fade",1.)
uniform(glass,"scale",1.)
uniform(glass,"blur",.74)
uniform(glass,"rim",.86)
results=[]
for i in range(3):
    uniform(glass,"finish",i)
    result=render()
    assert result[4*90*W:4*91*W]==plain[4*90*W:4*91*W]
    results.append(result)
assert len(set(results))==3
uniform(glass,"bend",1.)
warped=render()
assert warped != results[2]
def pixel(data,x,y):
    index=4*((H-1-y)*W+x)
    return data[index:index+4]
# Distorsi dibatasi pada 16% radius terluar.
for y in range(19,73):
    for x in range(50,95):
        assert pixel(warped,x,y)==pixel(results[2],x,y)
uniform(glass,"bend",0.)
assert render()==results[2]
uniform(glass,"tilt",.8,.2)
right=render()
uniform(glass,"tilt",-.8,-.2)
assert render()!=right
uniform(glass,"sheet",1)
uniform(glass,"sheetOrigin",0.,50.)
panel=render()
assert panel != right
for i in [0,1]:
    uniform(glass,"sheet",0)
    uniform(glass,"finish",i)
    uniform(glass,"bend",1.)
    assert render()==results[i]
print("FBO, blur, 3 material, batas tepi 16%, tilt dan panel OK")

uniform(glass,"finish",2)
before=render()
uniform(glass,"arcBox",72.,212.,112.,192.)
after=render()
assert pixel(after,72,130)!=pixel(before,72,130)
assert pixel(after,72,36)==pixel(before,72,36)
gl.glUseProgram(copy)
gl.glActiveTexture(0x84C0)
gl.glBindTexture(0x0DE1,source)
uniform(copy,"turn",1)
turned=render(144,192)
for x,y in [(0,0),(143,191),(64,120)]:
    i=(y*144+x)*4
    j=((143-x)*192+y)*4
    assert turned[i:i+4]==pixels[j:j+4]
print("Arc lens dan rotasi MP4 OK")

# A controlled input for temporal denoising. Each exposure sees independent noise,
# plus a moving object that must not overwrite the reference.
import random
import statistics
rng=random.Random(1224)
fusion=program("fuse_frag")
gl.glUseProgram(fusion)
W,H=144,192

def gray(values):
    return bytes(channel for value in values for channel in (value,value,value,255))

def fuse(a,b,weight=0.5,bracket=0,gain=1.,dx=0):
    gl.glActiveTexture(0x84C0)
    texture(W,H,a)
    gl.glActiveTexture(0x84C1)
    texture(W,H,b)
    uniform(fusion,"accumulated",0)
    uniform(fusion,"candidate",1)
    uniform(fusion,"weight",float(weight))
    uniform(fusion,"gain",float(gain))
    uniform(fusion,"shiftUV",dx/W,0.)
    uniform(fusion,"bracket",bracket)
    return render()

ref=gray(rng.randint(77,95) for i in range(W*H))
result=ref
for n in range(2,5):
    candidate=gray(231 if 32<=i%W<80 else rng.randint(77,95) for i in range(W*H))
    result=fuse(result,candidate,1/n)
outside=lambda stream: [v for i,v in enumerate(stream[0::4]) if i%W<32 or i%W>=80]
before=statistics.pstdev(outside(ref))
after=statistics.pstdev(outside(result))
assert after < before*.63,(before,after)
assert all(a==b for i,(a,b) in enumerate(zip(ref[0::4],result[0::4])) if 32<=i%W<80)
print(f"4 frame sintetis, simpangan baku area statis {before:.3f} -> {after:.3f}, objek bergerak terlindungi")
flat=gray([250,250,72,63]*(W*H//4))
short=gray([139,208,40,0]*(W*H//4))
masked=fuse(flat,short,bracket=1,gain=1.85)
assert 185<masked[0]<masked[4]<250 and masked[8:16]==flat[8:16]
moved=fuse(ref,gray([86]*(W*H)),dx=4)
assert all(moved[4*(y*W+W-4):4*(y+1)*W]==ref[4*(y*W+W-4):4*(y+1)*W] for y in range(H))
print("Braket sorotan, bayangan dan batas di luar frame OK")
gl.glUseProgram(tone)
gl.glActiveTexture(0x84C0)
# Synthetic reference patches in sRGB, same inputs as the v0.8.0 checks.
patches=[(50,50,50),(132,132,132),(96,154,209),(86,145,89),(197,80,46),
         (206,151,118),(112,77,57),(180,180,180)]
texture(W,H,bytes(k for y in range(H) for x in range(W) for k in (*patches[x//18],255)))
matrix(tone,"frameToBuffer",signed(1,0,0,1))
uniform(tone,"look",1)
result=render()
chips=[result[4*x:4*x+3] for x in range(9,W,18)]
assert 40<=chips[0][0]<46 and chips[0][0]==chips[0][1]==chips[0][2]
for idx,previous in ((2,141),(3,78),(4,202)):
    assert max(chips[idx])-min(chips[idx])>previous
for chip,old in zip(chips[5:7],[(233,171,133),(118,80,58)]):
    assert max(abs(x-y) for x,y in zip(chip,old))<=2
texture(W,H,gray(125 if x<W//2 else 165 for y in range(H) for x in range(W)))
edge=render()[::4]
assert 0 < edge[W//2]+edge[W//2-5]-edge[W//2+4]-edge[W//2-1] <= 9
print("Vibrant: shadow and chroma targets, skin patches and local contrast OK")
uniform(tone,"look",0)
texture(W,H,gray(x*255//(W-1) for y in range(H) for x in range(W)))
matrix(tone,"frameToBuffer",signed(1,0,0,1))
uniform(tone,"vignette",0.)
uniform(tone,"videoTone",1)
ramp=render()
assert all(ramp[i]==ramp[i+1]==ramp[i+2] for i in range(0,W*4,4))
assert all(ramp[i]<=ramp[i+4] for i in range(0,(W-1)*4,4))
uniform(tone,"videoTone",0)
assert render()!=ramp
texture(W,H,ref)
plain=render()
uniform(tone,"detail",1)
detail=render()
assert statistics.pstdev(detail[::4])<statistics.pstdev(plain[::4])
print("Kurva video monoton dan netral, reduksi bintik spasial OK")

# Regression: noisy cyan shadows on wide sensors, with a sharp luminance edge.
uniform(tone,"detail",0)
uniform(tone,"leicaMix",0.)
uniform(tone,"ultraClean",0)
noisy=bytes(v for y in range(H) for x in range(W) for v in
    [*((37 if x<W//2 else 200)+rng.randint(-25,25) for _ in range(3)),255])
texture(W,H,noisy)
orig=render()
uniform(tone,"ultraClean",1)
clean=render()
def chroma_std(buf):
    return statistics.pstdev(buf[i]-buf[i+2] for i in range(0,len(buf),4) if i//4%W<W//2-3)
assert chroma_std(clean)<chroma_std(orig)*.68
assert min(clean[4*(y*W+W//2)]-clean[4*(y*W+W//2-1)] for y in range(H))>85
print(f"Ultra-wide synthesized chroma sigma {chroma_std(orig):.3f} -> {chroma_std(clean):.3f}, edge retained")
gl.glUseProgram(copy)
uniform(copy,"turn",0)
uniform(copy,"transition",1)
uniform(copy,"prior",1)
uniform(copy,"scale",1.)
gl.glActiveTexture(0x84C0)
texture(W,H,gray([205]*(W*H)))
gl.glActiveTexture(0x84C1)
texture(W,H,gray([45]*(W*H)))
vals=[]
for f in [0.,.25,.50,.75,1.]:
    uniform(copy,"fade",f)
    vals.append(render()[0])
assert vals==[45,70,125,180,205],vals
print("Clean encoder transition OK",vals)

# The bottom half of a floating panel can sit outside the preview.
# In screen coordinates intensity must increase monotonically, then stay put.
gl.glUseProgram(glass)
gl.glActiveTexture(0x84C0)
ramp=gray([int(240*(1-y/(H-1))) for y in range(H) for x in range(W)])
texture(W,H,ramp)
gl.glActiveTexture(0x84C1)
texture(W,H,ramp)
uniform(glass,"sheet",1)
uniform(glass,"sheetOrigin",0.,96.)
uniform(glass,"sizePx",float(W),float(H))
uniform(glass,"cameraPx",float(W),float(H))
uniform(glass,"rim",0.)
uniform(glass,"bend",0.)
uniform(glass,"blur",.9)
for material in [1,2]:
    uniform(glass,"finish",material)
    result=render()
    levels=[pixel(result,72,y)[0] for y in [16,50,84,108,142,170]]
    assert levels[0]<levels[1]<levels[2],levels
    assert abs(levels[3]-levels[5])<=2,levels
    assert max(levels[-3:])<30,levels
    # Prove that extending the panel below a strongly striped camera image
    # does not propagate the final texel row into the dark controls.
    stripe=gray([225 if (x//11)%2 else 15 for y in range(H) for x in range(W)])
    gl.glActiveTexture(0x84C0)
    texture(W,H,stripe)
    gl.glActiveTexture(0x84C1)
    texture(W,H,stripe)
    uniform(glass,"glassTint",.35)
    striped=render()
    assert abs(pixel(striped,60,60)[0]-pixel(striped,72,60)[0])>12
    for y in (112,140,171):
        assert abs(pixel(striped,60,y)[0]-pixel(striped,72,y)[0])<4
    texture(W,H,ramp)
    uniform(glass,"glassTint",0.)
    gl.glActiveTexture(0x84C0)
    texture(W,H,ramp)
    print("Bottom sheet UV, tint and offscreen stripe rejection OK",levels)
gl.glUseProgram(copy)
uniform(copy,"transition",0)
uniform(copy,"drift",0.)
gl.glActiveTexture(0x84C0)
texture(W,H,gray([220 if (x//4)%2 else 25 for y in range(H) for x in range(W)]))
clear=render()
uniform(copy,"drift",1.)
hold=render()
assert hold!=clear and statistics.pstdev(hold[::4])<statistics.pstdev(clear[::4])
print("Held frame optical blur + crop OK")

# Compare a scissored bottom-right control with a full-frame Gaussian. Clear
# scratch pixels to a sentinel to catch taps leaking outside the padded area.
gl.glUseProgram(kernel)
gl.glActiveTexture(0x84C0)
src_id=texture(W,H,bytes(ch for y in range(H) for x in range(W)
    for ch in (x*255//(W-1),y*255//(H-1),255*((x//9+y//7)%2),255)))
gl.glBindFramebuffer(0x8D40,fb)
def blur_crop(box=None):
    a,b=texture(W//4,H//4),texture(W//4,H//4)
    for i,(tex,target,x,y) in enumerate([(src_id,a,1/W,1/H),(a,b,3/W,0.),(b,a,0.,3/H)]):
        gl.glFramebufferTexture2D(0x8D40,0x8CE0,0x0DE1,target,0)
        gl.glClearColor(F(1.),F(0.),F(.5),F(1.))
        gl.glClear(0x4000)
        gl.glBindTexture(0x0DE1,tex)
        uniform(kernel,"stepUV",x,y)
        uniform(kernel,"downsample",1 if i==0 else 0)
        if box:
            gl.glEnable(0x0C11)
            gl.glScissor(*box)
        pixels=render(W//4,H//4)
        gl.glDisable(0x0C11)
    return pixels
whole=blur_crop()
for left,top,right,bottom in [(96,135,136,175),(6,8,46,48),(0,120,144,192)]:
    x,y=int((left-40)/4)-2,int((H-bottom-40)/4)-2
    box=x,y,int((right+40)/4)+3-x,int((H-top+40)/4)+3-y
    roi=blur_crop(box)
    assert roi!=whole
    for j in range((H-bottom)//4,(H-top)//4):
        start=j*W+(left//4)*4
        end=j*W+(right//4)*4
        assert roi[start:end]==whole[start:end]
gl.glBindFramebuffer(0x8D40,0)
print("Scissor vs full Gaussian: 2 circular control bounds and bottom sheet OK")

