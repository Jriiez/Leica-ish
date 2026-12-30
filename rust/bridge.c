#include <jni.h>
#include <stdint.h>
#include <stddef.h>
extern uint8_t ish_pack(const uint8_t*,size_t,uint8_t*,size_t,size_t,size_t,size_t,size_t,size_t,size_t);
JNIEXPORT jboolean JNICALL Java_id_fajri_leicaglass_storage_NativePlanes_copy(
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
