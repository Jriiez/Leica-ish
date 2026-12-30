// Offscreen test: the actual SPIR-V, Rust packing and Vulkan graphics pipeline.
// Android AHB import and native fences require an Android device.
#include "../rust/renderer.c"
#include <assert.h>
extern Renderer *ish_vk_open(int,int,int*);
extern int ish_vk_frame(Renderer*,const float*);
extern void ish_vk_close(Renderer*);

int main(void) {
    int ids[2];
    assert(!ish_vk_open(-1,32,ids));
    for(int test=0;test<2;test++) {
        int w=test?96:54,h=test?54:96;
        Renderer *r=ish_vk_open(w,h,ids);
        if(!r) return 1;
        VkPhysicalDeviceProperties info;
        vkGetPhysicalDeviceProperties(r->gpu,&info);
        printf("%s %u.%u %dx%d\n",info.deviceName,VK_VERSION_MAJOR(info.apiVersion),VK_VERSION_MINOR(info.apiVersion),w,h);
        uint8_t *src=r->images[0].mapped,*dst=r->images[1].mapped;
        for(int i=0;i<w*h;i++) {
            src[i*4]=i%w*220/w+20;src[i*4+1]=i/w*200/h+40;
            src[i*4+2]=i/w<h/2?49:196;src[i*4+3]=255;
        }
        float p[11]={3,0,0,0,1,0,0,0,0,0,0};
        assert(ish_vk_frame(r,p));
        for(int i=0;i<w*h*4;i++) assert(abs(src[i]-dst[i])<=1);
        int sum[4]={0};
        for(int profile=0;profile<=3;profile++){
            p[0]=profile;
            assert(ish_vk_frame(r,p));
            for(int i=0;i<w*h*4;i+=4) {
                if(profile==2) assert(dst[i]==dst[i+1] && dst[i+1]==dst[i+2]);
                assert(dst[i+3]==255);
                sum[profile]+=dst[i]+dst[i+1]+dst[i+2];
            }
            for(int j=0;j<profile;j++) assert(sum[j]!=sum[profile]);
        }
        for(int j=0;j<40;j++) {
            p[0]=j%3; p[1]=j%3;p[2]=j%2?5:64;p[5]=.032f*j-.5f;
            assert(ish_vk_frame(r,p));
        }
        p[1]=3;
        assert(!ish_vk_frame(r,p));
        ish_vk_close(r);
        puts("45 renders OK: original row order, 4 profiles, 3 built-in LUT modes, film and ultra");
    }
    return 0;
}
