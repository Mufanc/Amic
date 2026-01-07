#include <jni.h>
#include <sys/unistd.h>

extern "C"
JNIEXPORT jint JNICALL
Java_xyz_mufanc_amic_misc_Native_fork(JNIEnv *env, jobject thiz) {
    return fork();
}
