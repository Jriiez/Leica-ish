// Vulkan 1.3 SDR renderer. OES ingress and the MediaRecorder EGL destination
// share two RGBA hardware buffers with Vulkan. There is no CPU pixel copy.
// A Linux fixture uses transfers in place of AHBs to exercise the same pipeline.
#ifdef __ANDROID__
#define VK_USE_PLATFORM_ANDROID_KHR
#include <android/hardware_buffer.h>
#include <android/log.h>
#include <EGL/egl.h>
#include <EGL/eglext.h>
#include <GLES3/gl3.h>
#include <GLES2/gl2ext.h>
#include <unistd.h>
#define WARN(...) __android_log_print(ANDROID_LOG_WARN,"LeicaVk",__VA_ARGS__)
#else
#include <stdio.h>
#define WARN(...) fprintf(stderr,__VA_ARGS__)
#endif
#include <vulkan/vulkan.h>
#include <stdlib.h>
#include <string.h>
#include <stdint.h>
#define REQUIRE(cond) do { if (!(cond)) {WARN("Vulkan check %d: %s\n",__LINE__,#cond);return 0;} } while(0)
#define VK(call) do {VkResult res_=(call); if(res_!=VK_SUCCESS){WARN("Vulkan %d (%d)\n",__LINE__,res_);return 0;}}while(0)
#define INFO(name) .sType=VK_STRUCTURE_TYPE_##name
#define FORMAT VK_FORMAT_R8G8B8A8_UNORM
#define SLOTS 3
#define PUSH_BYTES 68
static const VkImageSubresourceRange plane={VK_IMAGE_ASPECT_COLOR_BIT,0,1,0,1};
typedef struct {
    VkImage image;
    VkDeviceMemory memory;
    VkImageView view;
#ifdef __ANDROID__
    AHardwareBuffer *ahb;
    EGLImageKHR egl;
    GLuint tex;
#else
    VkBuffer buf;
    VkDeviceMemory host;
    uint8_t *mapped;
#endif
} SharedImage;
typedef struct {
    VkCommandBuffer cmd;
    VkFence fence;
    VkSemaphore acquire,done;
} Flight;
typedef struct {
    VkInstance instance;
    VkPhysicalDevice gpu;
    VkDevice dev;
    VkQueue queue;
    uint32_t family,next,w,h;
    SharedImage images[2];
    VkSampler sampler;
    VkDescriptorSetLayout layout;
    VkDescriptorPool pool;
    VkDescriptorSet set;
    VkPipelineLayout pipelineLayout;
    VkPipeline pipeline;
    VkRenderPass pass;
    VkFramebuffer framebuffer;
    VkShaderModule vs,fs;
    VkCommandPool commands;
    Flight slots[SLOTS];
#ifdef __ANDROID__
    EGLDisplay display;
    PFNEGLGETNATIVECLIENTBUFFERANDROIDPROC client;
    PFNEGLCREATEIMAGEKHRPROC makeImage;
    PFNEGLDESTROYIMAGEKHRPROC freeImage;
    PFNGLEGLIMAGETARGETTEXTURE2DOESPROC bind;
    PFNEGLCREATESYNCKHRPROC makeSync;
    PFNEGLDESTROYSYNCKHRPROC freeSync;
    PFNEGLDUPNATIVEFENCEFDANDROIDPROC dupFD;
    PFNEGLWAITSYNCKHRPROC waitSync;
    PFN_vkGetAndroidHardwareBufferPropertiesANDROID props;
    PFN_vkImportSemaphoreFdKHR importFd;
    PFN_vkGetSemaphoreFdKHR exportFd;
#endif
} Renderer;

static int device(Renderer *r) {
    VkApplicationInfo app={INFO(APPLICATION_INFO),.pApplicationName="Leica-ish",.apiVersion=VK_API_VERSION_1_3};
    VkInstanceCreateInfo ci={INFO(INSTANCE_CREATE_INFO),.pApplicationInfo=&app};
    VK(vkCreateInstance(&ci,NULL,&r->instance));
    VkPhysicalDevice gpus[8];
    uint32_t count=8;
    VK(vkEnumeratePhysicalDevices(r->instance,&count,gpus));
    for(uint32_t i=0;i<count&&!r->gpu;i++) {
        VkPhysicalDeviceProperties p;
        vkGetPhysicalDeviceProperties(gpus[i],&p);
        if(p.apiVersion<VK_API_VERSION_1_3 || p.limits.maxImageDimension2D<r->w ||
            p.limits.maxImageDimension2D<r->h) continue;
        VkQueueFamilyProperties queues[32];
        uint32_t n=32;
        vkGetPhysicalDeviceQueueFamilyProperties(gpus[i],&n,queues);
        for(uint32_t j=0;j<n;j++) if(queues[j].queueFlags&VK_QUEUE_GRAPHICS_BIT) {
            r->family=j; r->gpu=gpus[i]; break;
        }
    }
    REQUIRE(r->gpu);
    float priority=1.f;
    VkDeviceQueueCreateInfo q={INFO(DEVICE_QUEUE_CREATE_INFO),.queueFamilyIndex=r->family,
        .queueCount=1,.pQueuePriorities=&priority};
    VkDeviceCreateInfo d={INFO(DEVICE_CREATE_INFO),.queueCreateInfoCount=1,.pQueueCreateInfos=&q};
#ifdef __ANDROID__
    const char *extensions[]={VK_ANDROID_EXTERNAL_MEMORY_ANDROID_HARDWARE_BUFFER_EXTENSION_NAME,
        VK_EXT_QUEUE_FAMILY_FOREIGN_EXTENSION_NAME,VK_KHR_EXTERNAL_SEMAPHORE_FD_EXTENSION_NAME};
    d.enabledExtensionCount=3;d.ppEnabledExtensionNames=extensions;
    VkPhysicalDeviceExternalSemaphoreInfo si={INFO(PHYSICAL_DEVICE_EXTERNAL_SEMAPHORE_INFO),
        .handleType=VK_EXTERNAL_SEMAPHORE_HANDLE_TYPE_SYNC_FD_BIT};
    VkExternalSemaphoreProperties sp={INFO(EXTERNAL_SEMAPHORE_PROPERTIES)};
    vkGetPhysicalDeviceExternalSemaphoreProperties(r->gpu,&si,&sp);
    REQUIRE((sp.externalSemaphoreFeatures&VK_EXTERNAL_SEMAPHORE_FEATURE_IMPORTABLE_BIT) &&
            (sp.externalSemaphoreFeatures&VK_EXTERNAL_SEMAPHORE_FEATURE_EXPORTABLE_BIT));
    r->display=eglGetCurrentDisplay();
    REQUIRE(r->display!=EGL_NO_DISPLAY);
    const char *ext=eglQueryString(r->display,EGL_EXTENSIONS);
    REQUIRE(ext && strstr(ext,"EGL_ANDROID_native_fence_sync") && strstr(ext,"EGL_KHR_wait_sync"));
#define EGL_FN(field,func) r->field=(__typeof__(r->field))eglGetProcAddress(#func); REQUIRE(r->field)
    EGL_FN(client,eglGetNativeClientBufferANDROID);
    EGL_FN(makeImage,eglCreateImageKHR);
    EGL_FN(freeImage,eglDestroyImageKHR);
    EGL_FN(bind,glEGLImageTargetTexture2DOES);
    EGL_FN(makeSync,eglCreateSyncKHR);
    EGL_FN(freeSync,eglDestroySyncKHR);
    EGL_FN(dupFD,eglDupNativeFenceFDANDROID);
    EGL_FN(waitSync,eglWaitSyncKHR);
#endif
    VK(vkCreateDevice(r->gpu,&d,NULL,&r->dev));
    vkGetDeviceQueue(r->dev,r->family,0,&r->queue);
#ifdef __ANDROID__
#define VK_FN(field,func) r->field=(PFN_##func)vkGetDeviceProcAddr(r->dev,#func); REQUIRE(r->field)
    VK_FN(props,vkGetAndroidHardwareBufferPropertiesANDROID);
    VK_FN(importFd,vkImportSemaphoreFdKHR);
    VK_FN(exportFd,vkGetSemaphoreFdKHR);
#endif
    return 1;
}

static uint32_t memoryType(Renderer *r,uint32_t bits,VkMemoryPropertyFlags mask) {
    VkPhysicalDeviceMemoryProperties prop;
    vkGetPhysicalDeviceMemoryProperties(r->gpu,&prop);
    for(uint32_t i=0;i<prop.memoryTypeCount;i++)
        if((bits&(1u<<i)) && (prop.memoryTypes[i].propertyFlags&mask)==mask) return i;
    return UINT32_MAX;
}

static int image(Renderer *r,SharedImage *s) {
    VkImageCreateInfo ic={INFO(IMAGE_CREATE_INFO),.imageType=VK_IMAGE_TYPE_2D,.format=FORMAT,
        .extent={r->w,r->h,1},.mipLevels=1,.arrayLayers=1,.samples=VK_SAMPLE_COUNT_1_BIT,
        .tiling=VK_IMAGE_TILING_OPTIMAL,.usage=VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT|VK_IMAGE_USAGE_SAMPLED_BIT,
        .sharingMode=VK_SHARING_MODE_EXCLUSIVE,.initialLayout=VK_IMAGE_LAYOUT_UNDEFINED};
    VkMemoryAllocateInfo alloc={INFO(MEMORY_ALLOCATE_INFO)};
#ifdef __ANDROID__
    AHardwareBuffer_Desc desc={.width=r->w,.height=r->h,.layers=1,.format=AHARDWAREBUFFER_FORMAT_R8G8B8A8_UNORM,
        .usage=AHARDWAREBUFFER_USAGE_GPU_FRAMEBUFFER|AHARDWAREBUFFER_USAGE_GPU_SAMPLED_IMAGE};
    REQUIRE(AHardwareBuffer_allocate(&desc,&s->ahb)==0);
    EGLClientBuffer client=r->client(s->ahb);
    REQUIRE(client);
    s->egl=r->makeImage(r->display,EGL_NO_CONTEXT,EGL_NATIVE_BUFFER_ANDROID,client,NULL);
    REQUIRE(s->egl!=EGL_NO_IMAGE_KHR);
    glActiveTexture(GL_TEXTURE0);
    glGenTextures(1,&s->tex);
    glBindTexture(GL_TEXTURE_2D,s->tex);
    r->bind(GL_TEXTURE_2D,s->egl);
    glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
    glBindTexture(GL_TEXTURE_2D,0);
    REQUIRE(glGetError()==GL_NO_ERROR);
    VkAndroidHardwareBufferFormatPropertiesANDROID fmt={INFO(ANDROID_HARDWARE_BUFFER_FORMAT_PROPERTIES_ANDROID)};
    VkAndroidHardwareBufferPropertiesANDROID props={INFO(ANDROID_HARDWARE_BUFFER_PROPERTIES_ANDROID),.pNext=&fmt};
    VK(r->props(r->dev,s->ahb,&props));
    REQUIRE(fmt.format==FORMAT);
    VkExternalMemoryImageCreateInfo ext={INFO(EXTERNAL_MEMORY_IMAGE_CREATE_INFO),
        .handleTypes=VK_EXTERNAL_MEMORY_HANDLE_TYPE_ANDROID_HARDWARE_BUFFER_BIT_ANDROID};
    ic.pNext=&ext;
    VK(vkCreateImage(r->dev,&ic,NULL,&s->image));
    VkMemoryDedicatedAllocateInfo dedicated={INFO(MEMORY_DEDICATED_ALLOCATE_INFO),.image=s->image};
    VkImportAndroidHardwareBufferInfoANDROID imp={INFO(IMPORT_ANDROID_HARDWARE_BUFFER_INFO_ANDROID),
        .pNext=&dedicated,.buffer=s->ahb};
    alloc.pNext=&imp;
    alloc.allocationSize=props.allocationSize;
    alloc.memoryTypeIndex=memoryType(r,props.memoryTypeBits,0);
#else
    ic.usage|=VK_IMAGE_USAGE_TRANSFER_SRC_BIT|VK_IMAGE_USAGE_TRANSFER_DST_BIT;
    VK(vkCreateImage(r->dev,&ic,NULL,&s->image));
    VkMemoryRequirements req;
    vkGetImageMemoryRequirements(r->dev,s->image,&req);
    alloc.allocationSize=req.size;
    alloc.memoryTypeIndex=memoryType(r,req.memoryTypeBits,0);
    VkBufferCreateInfo bc={INFO(BUFFER_CREATE_INFO),.size=r->w*r->h*4u,
        .usage=VK_BUFFER_USAGE_TRANSFER_SRC_BIT|VK_BUFFER_USAGE_TRANSFER_DST_BIT};
    VK(vkCreateBuffer(r->dev,&bc,NULL,&s->buf));
    vkGetBufferMemoryRequirements(r->dev,s->buf,&req);
    VkMemoryAllocateInfo host={INFO(MEMORY_ALLOCATE_INFO),.allocationSize=req.size,
        .memoryTypeIndex=memoryType(r,req.memoryTypeBits,VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT|VK_MEMORY_PROPERTY_HOST_COHERENT_BIT)};
    REQUIRE(host.memoryTypeIndex!=UINT32_MAX);
    VK(vkAllocateMemory(r->dev,&host,NULL,&s->host));
    VK(vkBindBufferMemory(r->dev,s->buf,s->host,0));
    VK(vkMapMemory(r->dev,s->host,0,VK_WHOLE_SIZE,0,(void**)&s->mapped));
#endif
    REQUIRE(alloc.memoryTypeIndex!=UINT32_MAX);
    VK(vkAllocateMemory(r->dev,&alloc,NULL,&s->memory));
    VK(vkBindImageMemory(r->dev,s->image,s->memory,0));
    VkImageViewCreateInfo view={INFO(IMAGE_VIEW_CREATE_INFO),.image=s->image,
        .viewType=VK_IMAGE_VIEW_TYPE_2D,.format=FORMAT,.subresourceRange=plane};
    VK(vkCreateImageView(r->dev,&view,NULL,&s->view));
    return 1;
}

static int pipeline(Renderer *r,const uint32_t *v,size_t vs,const uint32_t *f,size_t fs) {
    VkDevice d=r->dev;
    VkSamplerCreateInfo sampler={INFO(SAMPLER_CREATE_INFO),.magFilter=VK_FILTER_LINEAR,.minFilter=VK_FILTER_LINEAR,
        .addressModeU=VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE,.addressModeV=VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE,
        .addressModeW=VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE};
    VK(vkCreateSampler(d,&sampler,NULL,&r->sampler));
    VkDescriptorSetLayoutBinding binding={0,VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER,1,VK_SHADER_STAGE_FRAGMENT_BIT,NULL};
    VkDescriptorSetLayoutCreateInfo layout={INFO(DESCRIPTOR_SET_LAYOUT_CREATE_INFO),.bindingCount=1,.pBindings=&binding};
    VK(vkCreateDescriptorSetLayout(d,&layout,NULL,&r->layout));
    VkDescriptorPoolSize poolSize={VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER,1};
    VkDescriptorPoolCreateInfo pool={INFO(DESCRIPTOR_POOL_CREATE_INFO),.maxSets=1,.poolSizeCount=1,.pPoolSizes=&poolSize};
    VK(vkCreateDescriptorPool(d,&pool,NULL,&r->pool));
    VkDescriptorSetAllocateInfo set={INFO(DESCRIPTOR_SET_ALLOCATE_INFO),.descriptorPool=r->pool,
        .descriptorSetCount=1,.pSetLayouts=&r->layout};
    VK(vkAllocateDescriptorSets(d,&set,&r->set));
    VkDescriptorImageInfo info={r->sampler,r->images[0].view,VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL};
    VkWriteDescriptorSet write={INFO(WRITE_DESCRIPTOR_SET),.dstSet=r->set,.descriptorCount=1,
        .descriptorType=VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER,.pImageInfo=&info};
    vkUpdateDescriptorSets(d,1,&write,0,NULL);
    VkPushConstantRange range={VK_SHADER_STAGE_FRAGMENT_BIT,0,PUSH_BYTES};
    VkPipelineLayoutCreateInfo pl={INFO(PIPELINE_LAYOUT_CREATE_INFO),.setLayoutCount=1,.pSetLayouts=&r->layout,
        .pushConstantRangeCount=1,.pPushConstantRanges=&range};
    VK(vkCreatePipelineLayout(d,&pl,NULL,&r->pipelineLayout));
    VkAttachmentDescription color={.format=FORMAT,.samples=VK_SAMPLE_COUNT_1_BIT,
        .loadOp=VK_ATTACHMENT_LOAD_OP_DONT_CARE,.storeOp=VK_ATTACHMENT_STORE_OP_STORE,
        .stencilLoadOp=VK_ATTACHMENT_LOAD_OP_DONT_CARE,.stencilStoreOp=VK_ATTACHMENT_STORE_OP_DONT_CARE,
        .initialLayout=VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL,.finalLayout=VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL};
    VkAttachmentReference ref={0,VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL};
    VkSubpassDescription sub={.pipelineBindPoint=VK_PIPELINE_BIND_POINT_GRAPHICS,
        .colorAttachmentCount=1,.pColorAttachments=&ref};
    VkRenderPassCreateInfo rp={INFO(RENDER_PASS_CREATE_INFO),.attachmentCount=1,.pAttachments=&color,
        .subpassCount=1,.pSubpasses=&sub};
    VK(vkCreateRenderPass(d,&rp,NULL,&r->pass));
    VkFramebufferCreateInfo buffer={INFO(FRAMEBUFFER_CREATE_INFO),.renderPass=r->pass,
        .attachmentCount=1,.pAttachments=&r->images[1].view,.width=r->w,.height=r->h,.layers=1};
    VK(vkCreateFramebuffer(d,&buffer,NULL,&r->framebuffer));
    VkShaderModuleCreateInfo module={INFO(SHADER_MODULE_CREATE_INFO),.codeSize=vs,.pCode=v};
    VK(vkCreateShaderModule(d,&module,NULL,&r->vs));
    module.codeSize=fs;module.pCode=f;
    VK(vkCreateShaderModule(d,&module,NULL,&r->fs));
    VkPipelineShaderStageCreateInfo stages[]={
        {INFO(PIPELINE_SHADER_STAGE_CREATE_INFO),.stage=VK_SHADER_STAGE_VERTEX_BIT,.module=r->vs,.pName="main"},
        {INFO(PIPELINE_SHADER_STAGE_CREATE_INFO),.stage=VK_SHADER_STAGE_FRAGMENT_BIT,.module=r->fs,.pName="main"}};
    VkViewport vp={0,0,(float)r->w,(float)r->h,0,1};
    VkRect2D sc={{0,0},{r->w,r->h}};
    VkPipelineViewportStateCreateInfo viewport={INFO(PIPELINE_VIEWPORT_STATE_CREATE_INFO),
        .viewportCount=1,.pViewports=&vp,.scissorCount=1,.pScissors=&sc};
    VkPipelineVertexInputStateCreateInfo vertex={INFO(PIPELINE_VERTEX_INPUT_STATE_CREATE_INFO)};
    VkPipelineInputAssemblyStateCreateInfo assembly={INFO(PIPELINE_INPUT_ASSEMBLY_STATE_CREATE_INFO),
        .topology=VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST};
    VkPipelineRasterizationStateCreateInfo raster={INFO(PIPELINE_RASTERIZATION_STATE_CREATE_INFO),
        .polygonMode=VK_POLYGON_MODE_FILL,.lineWidth=1};
    VkPipelineMultisampleStateCreateInfo ms={INFO(PIPELINE_MULTISAMPLE_STATE_CREATE_INFO),.rasterizationSamples=VK_SAMPLE_COUNT_1_BIT};
    VkPipelineColorBlendAttachmentState mode={.colorWriteMask=0xf};
    VkPipelineColorBlendStateCreateInfo blend={INFO(PIPELINE_COLOR_BLEND_STATE_CREATE_INFO),
        .attachmentCount=1,.pAttachments=&mode};
    VkGraphicsPipelineCreateInfo gp={INFO(GRAPHICS_PIPELINE_CREATE_INFO),.stageCount=2,.pStages=stages,
        .pVertexInputState=&vertex,.pInputAssemblyState=&assembly,.pViewportState=&viewport,
        .pRasterizationState=&raster,.pMultisampleState=&ms,.pColorBlendState=&blend,
        .layout=r->pipelineLayout,.renderPass=r->pass,.basePipelineIndex=-1};
    VK(vkCreateGraphicsPipelines(d,VK_NULL_HANDLE,1,&gp,NULL,&r->pipeline));
    VkCommandPoolCreateInfo cp={INFO(COMMAND_POOL_CREATE_INFO),.flags=VK_COMMAND_POOL_CREATE_RESET_COMMAND_BUFFER_BIT,
        .queueFamilyIndex=r->family};
    VK(vkCreateCommandPool(d,&cp,NULL,&r->commands));
    for(unsigned i=0;i<SLOTS;i++){
        Flight *slot=&r->slots[i];
        VkCommandBufferAllocateInfo ca={INFO(COMMAND_BUFFER_ALLOCATE_INFO),.commandPool=r->commands,
            .level=VK_COMMAND_BUFFER_LEVEL_PRIMARY,.commandBufferCount=1};
        VK(vkAllocateCommandBuffers(d,&ca,&slot->cmd));
        VkFenceCreateInfo fc={INFO(FENCE_CREATE_INFO),.flags=VK_FENCE_CREATE_SIGNALED_BIT};
        VK(vkCreateFence(d,&fc,NULL,&slot->fence));
#ifdef __ANDROID__
        VkSemaphoreCreateInfo sem={INFO(SEMAPHORE_CREATE_INFO)};
        VK(vkCreateSemaphore(d,&sem,NULL,&slot->acquire));
        VkExportSemaphoreCreateInfo export={INFO(EXPORT_SEMAPHORE_CREATE_INFO),
            .handleTypes=VK_EXTERNAL_SEMAPHORE_HANDLE_TYPE_SYNC_FD_BIT};
        sem.pNext=&export;
        VK(vkCreateSemaphore(d,&sem,NULL,&slot->done));
#endif
    }
    return 1;
}

static void transition(Renderer *r,VkCommandBuffer cmd,unsigned index,VkImageLayout from,VkImageLayout to,
        VkAccessFlags src,VkAccessFlags dst,VkPipelineStageFlags before,VkPipelineStageFlags after,int acquire) {
    VkImageMemoryBarrier b={INFO(IMAGE_MEMORY_BARRIER),.srcAccessMask=src,.dstAccessMask=dst,
        .oldLayout=from,.newLayout=to,.image=r->images[index].image,.subresourceRange=plane,
        .srcQueueFamilyIndex=VK_QUEUE_FAMILY_IGNORED,.dstQueueFamilyIndex=VK_QUEUE_FAMILY_IGNORED};
#ifdef __ANDROID__
    b.srcQueueFamilyIndex=acquire?VK_QUEUE_FAMILY_FOREIGN_EXT:r->family;
    b.dstQueueFamilyIndex=acquire?r->family:VK_QUEUE_FAMILY_FOREIGN_EXT;
#else
    (void)acquire;
#endif
    vkCmdPipelineBarrier(cmd,before,after,0,0,NULL,0,NULL,1,&b);
}
#ifdef __ANDROID__
static int fromGl(Renderer *r,Flight *slot) {
    const EGLint attrs[]={EGL_NONE};
    EGLSyncKHR sync=r->makeSync(r->display,EGL_SYNC_NATIVE_FENCE_ANDROID,attrs);
    REQUIRE(sync!=EGL_NO_SYNC_KHR);
    glFlush();
    int fd=r->dupFD(r->display,sync);
    r->freeSync(r->display,sync);
    REQUIRE(fd>=0);
    VkImportSemaphoreFdInfoKHR imp={INFO(IMPORT_SEMAPHORE_FD_INFO_KHR),.semaphore=slot->acquire,
        .flags=VK_SEMAPHORE_IMPORT_TEMPORARY_BIT,.handleType=VK_EXTERNAL_SEMAPHORE_HANDLE_TYPE_SYNC_FD_BIT,.fd=fd};
    if (r->importFd(r->dev,&imp)!=VK_SUCCESS) {close(fd);return 0;}
    return 1;
}
static int toGl(Renderer *r,Flight *slot) {
    int fd=-1;
    VkSemaphoreGetFdInfoKHR get={INFO(SEMAPHORE_GET_FD_INFO_KHR),.semaphore=slot->done,
        .handleType=VK_EXTERNAL_SEMAPHORE_HANDLE_TYPE_SYNC_FD_BIT};
    VK(r->exportFd(r->dev,&get,&fd));
    if (fd<0) return 1; // SYNC_FD -1 denotes an already signalled payload.
    EGLint attrs[]={EGL_SYNC_NATIVE_FENCE_FD_ANDROID,fd,EGL_NONE};
    EGLSyncKHR sync=r->makeSync(r->display,EGL_SYNC_NATIVE_FENCE_ANDROID,attrs);
    if(sync==EGL_NO_SYNC_KHR) {close(fd);return 0;}
    EGLint ok=r->waitSync(r->display,sync,0);
    r->freeSync(r->display,sync);
    return ok==EGL_TRUE;
}
#endif

int ish_driver_draw(Renderer *r,const void *constants) {
    Flight *slot=&r->slots[r->next++%SLOTS];
    VkCommandBuffer cmd=slot->cmd;
    VK(vkWaitForFences(r->dev,1,&slot->fence,VK_TRUE,500000000ULL));
    VK(vkResetCommandBuffer(cmd,0));
    VkCommandBufferBeginInfo begin={INFO(COMMAND_BUFFER_BEGIN_INFO),.flags=VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT};
    VK(vkBeginCommandBuffer(cmd,&begin));
#ifdef __ANDROID__
    REQUIRE(fromGl(r,slot));
    transition(r,cmd,0,VK_IMAGE_LAYOUT_GENERAL,VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
        0,VK_ACCESS_SHADER_READ_BIT,VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT,VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT,1);
#else
    VkBufferImageCopy copy={.imageSubresource={VK_IMAGE_ASPECT_COLOR_BIT,0,0,1},.imageExtent={r->w,r->h,1}};
    transition(r,cmd,0,VK_IMAGE_LAYOUT_UNDEFINED,VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,0,VK_ACCESS_TRANSFER_WRITE_BIT,
        VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT,VK_PIPELINE_STAGE_TRANSFER_BIT,1);
    vkCmdCopyBufferToImage(cmd,r->images[0].buf,r->images[0].image,VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,1,&copy);
    transition(r,cmd,0,VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
        VK_ACCESS_TRANSFER_WRITE_BIT,VK_ACCESS_SHADER_READ_BIT,VK_PIPELINE_STAGE_TRANSFER_BIT,VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT,1);
#endif
    transition(r,cmd,1,VK_IMAGE_LAYOUT_UNDEFINED,VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL,0,
        VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT,VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT,VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT,1);
    VkRenderPassBeginInfo pass={INFO(RENDER_PASS_BEGIN_INFO),.renderPass=r->pass,
        .framebuffer=r->framebuffer,.renderArea={{0,0},{r->w,r->h}}};
    vkCmdBeginRenderPass(cmd,&pass,VK_SUBPASS_CONTENTS_INLINE);
    vkCmdBindPipeline(cmd,VK_PIPELINE_BIND_POINT_GRAPHICS,r->pipeline);
    vkCmdBindDescriptorSets(cmd,VK_PIPELINE_BIND_POINT_GRAPHICS,r->pipelineLayout,0,1,&r->set,0,NULL);
    vkCmdPushConstants(cmd,r->pipelineLayout,VK_SHADER_STAGE_FRAGMENT_BIT,0,PUSH_BYTES,constants);
    vkCmdDraw(cmd,3,1,0,0);
    vkCmdEndRenderPass(cmd);
#ifdef __ANDROID__
    transition(r,cmd,0,VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,VK_IMAGE_LAYOUT_GENERAL,
        VK_ACCESS_SHADER_READ_BIT,0,VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT,VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT,0);
    transition(r,cmd,1,VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL,VK_IMAGE_LAYOUT_GENERAL,
        VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT,0,VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT,VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT,0);
#else
    transition(r,cmd,1,VK_IMAGE_LAYOUT_COLOR_ATTACHMENT_OPTIMAL,VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
        VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT,VK_ACCESS_TRANSFER_READ_BIT,VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT,VK_PIPELINE_STAGE_TRANSFER_BIT,0);
    vkCmdCopyImageToBuffer(cmd,r->images[1].image,VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,r->images[1].buf,1,&copy);
#endif
    VK(vkEndCommandBuffer(cmd));
    VkSubmitInfo submit={INFO(SUBMIT_INFO),.commandBufferCount=1,.pCommandBuffers=&cmd};
#ifdef __ANDROID__
    VkPipelineStageFlags wait=VK_PIPELINE_STAGE_ALL_COMMANDS_BIT;
    submit.waitSemaphoreCount=1;submit.pWaitSemaphores=&slot->acquire;submit.pWaitDstStageMask=&wait;
    submit.signalSemaphoreCount=1;submit.pSignalSemaphores=&slot->done;
#endif
    VK(vkResetFences(r->dev,1,&slot->fence));
    VK(vkQueueSubmit(r->queue,1,&submit,slot->fence));
#ifdef __ANDROID__
    return toGl(r,slot);
#else
    VK(vkWaitForFences(r->dev,1,&slot->fence,VK_TRUE,5000000000ULL));
    return 1;
#endif
}

void ish_driver_close(Renderer *r) {
    if(!r) return;
    VkDevice d=r->dev;
    if(d){
        vkDeviceWaitIdle(d);
        for(unsigned i=0;i<SLOTS;i++) {
            vkDestroySemaphore(d,r->slots[i].acquire,NULL);
            vkDestroySemaphore(d,r->slots[i].done,NULL);
            vkDestroyFence(d,r->slots[i].fence,NULL);
        }
        vkDestroyCommandPool(d,r->commands,NULL);
        vkDestroyPipeline(d,r->pipeline,NULL);
        vkDestroyShaderModule(d,r->vs,NULL);
        vkDestroyShaderModule(d,r->fs,NULL);
        vkDestroyFramebuffer(d,r->framebuffer,NULL);
        vkDestroyRenderPass(d,r->pass,NULL);
        vkDestroyPipelineLayout(d,r->pipelineLayout,NULL);
        vkDestroyDescriptorPool(d,r->pool,NULL);
        vkDestroyDescriptorSetLayout(d,r->layout,NULL);
        vkDestroySampler(d,r->sampler,NULL);
        for(unsigned i=0;i<2;i++){
            SharedImage *s=&r->images[i];
            vkDestroyImageView(d,s->view,NULL);
            vkDestroyImage(d,s->image,NULL);
            vkFreeMemory(d,s->memory,NULL);
#ifdef __ANDROID__
            if(s->tex) glDeleteTextures(1,&s->tex);
            if(s->egl) r->freeImage(r->display,s->egl);
            if(s->ahb) AHardwareBuffer_release(s->ahb);
#else
            if(s->mapped) vkUnmapMemory(d,s->host);
            vkDestroyBuffer(d,s->buf,NULL);
            vkFreeMemory(d,s->host,NULL);
#endif
        }
        vkDestroyDevice(d,NULL);
    }
    if(r->instance) vkDestroyInstance(r->instance,NULL);
    free(r);
}

Renderer *ish_driver_open(uint32_t w,uint32_t h,const uint32_t *v,size_t vs,const uint32_t *f,size_t fs,int32_t *ids) {
    Renderer *r=calloc(1,sizeof(Renderer));
    if(!r) return NULL;
    r->w=w;r->h=h;
    if (!device(r) || !image(r,&r->images[0]) || !image(r,&r->images[1]) || !pipeline(r,v,vs,f,fs)) {
        ish_driver_close(r);
        return NULL;
    }
#ifdef __ANDROID__
    ids[0]=r->images[0].tex;ids[1]=r->images[1].tex;
#else
    (void)ids;
#endif
    return r;
}
