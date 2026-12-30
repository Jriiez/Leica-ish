#include <jni.h>
#include <stdint.h>
#include <stddef.h>
extern uint8_t ish_pack(const uint8_t*,size_t,uint8_t*,size_t,size_t,size_t,size_t,size_t,size_t,size_t);
JNIEXPORT jboolean JNICALL Java_id_jristudio_leicaish_storage_NativePlanes_copy(
 JNIEnv *env,jobject self,jobject src,jint base,jint size,jbyteArray dst,
 jint row,jint pixel,jint w,jint h,jint offset,jint step) {
    if(!src||!dst||base<0||size<=0||row<=0||pixel<=0||w<=0||h<=0||offset<0||step<1) return JNI_FALSE;
    jlong capacity=(*env)->GetDirectBufferCapacity(env,src);
    if((jlong)base+size>capacity) return JNI_FALSE;
    const uint8_t *p=(*env)->GetDirectBufferAddress(env,src);
    if(!p) return JNI_FALSE;
    jsize len=(*env)->GetArrayLength(env,dst);
    void *out=(*env)->GetPrimitiveArrayCritical(env,dst,NULL);
    if(!out) return JNI_FALSE;
    uint8_t result=ish_pack(p+base,size,out,len,row,pixel,w,h,offset,step);
    (*env)->ReleasePrimitiveArrayCritical(env,dst,out,result?0:JNI_ABORT);
    return result;
}

extern void *ish_vk_open(int32_t,int32_t,int32_t*);
extern int32_t ish_vk_frame(void*,const float*);
extern void ish_vk_close(void*);
JNIEXPORT jlong JNICALL Java_id_jristudio_leicaish_gpu_NativeVk_open(
 JNIEnv *env,jobject self,jint w,jint h,jintArray textures) {
    if(!textures||(*env)->GetArrayLength(env,textures)!=2) return 0;
    jint ids[2]={0,0};
    void *ctx=ish_vk_open(w,h,ids);
    if(ctx) (*env)->SetIntArrayRegion(env,textures,0,2,ids);
    return (jlong)(intptr_t)ctx;
}
JNIEXPORT jboolean JNICALL Java_id_jristudio_leicaish_gpu_NativeVk_render(
 JNIEnv *env,jobject self,jlong handle,jfloatArray params) {
    if(!handle||!params||(*env)->GetArrayLength(env,params)!=11) return JNI_FALSE;
    jfloat p[11];
    (*env)->GetFloatArrayRegion(env,params,0,11,p);
    return ish_vk_frame((void*)(intptr_t)handle,p)?JNI_TRUE:JNI_FALSE;
}
JNIEXPORT void JNICALL Java_id_jristudio_leicaish_gpu_NativeVk_close(
 JNIEnv *env,jobject self,jlong handle) {
    ish_vk_close((void*)(intptr_t)handle);
}
