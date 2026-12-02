#include <jni.h>
#include <string>
#include "FluidSystem.h"
#include "Renderer.h"

static FluidSystem* fluidSystem = nullptr;
static Renderer* renderer = nullptr;

static bool hasPendingCutout = false;
static float pendingCutoutL = 0.0f;
static float pendingCutoutT = 0.0f;
static float pendingCutoutR = 0.0f;
static float pendingCutoutB = 0.0f;

static bool hasPendingBgColor = false;
static float pendingBgR = 0.0f, pendingBgG = 0.0f, pendingBgB = 0.0f;

static bool hasPendingParticleColor = false;
static float pendingPR = 0.2f, pendingPG = 0.5f, pendingPB = 1.0f;

extern "C" JNIEXPORT void JNICALL
Java_com_eli_cpp_MainActivity_initNative(JNIEnv* env, jobject /* this */, jint count, jfloat width, jfloat height) {
    if (fluidSystem) delete fluidSystem;
    if (renderer) delete renderer;

    fluidSystem = new FluidSystem(count, width, height);
    if (hasPendingCutout) {
        fluidSystem->setCutout(pendingCutoutL, pendingCutoutT, pendingCutoutR, pendingCutoutB);
    }
    renderer = new Renderer();
    renderer->init();
    renderer->resize(width, height);
    if (hasPendingBgColor) {
        renderer->setBackgroundColor(pendingBgR, pendingBgG, pendingBgB);
    }
    if (hasPendingParticleColor) {
        renderer->setParticleColor(pendingPR, pendingPG, pendingPB);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_eli_cpp_MainActivity_stepNative(JNIEnv* env, jobject /* this */) {
    if (fluidSystem) {
        fluidSystem->update(0.016f); // Assuming 60fps
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_eli_cpp_MainActivity_renderNative(JNIEnv* env, jobject /* this */) {
    if (renderer && fluidSystem) {
        renderer->render(fluidSystem->getParticles());
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_eli_cpp_MainActivity_resizeNative(JNIEnv* env, jobject /* this */, jint w, jint h) {
    if (renderer) {
        renderer->resize(w, h);
    }
    if (fluidSystem) {
        fluidSystem->setBounds((float)w, (float)h);
    }
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_eli_cpp_MainActivity_stringFromJNI(
        JNIEnv* env,
        jobject /* this */) {
    return env->NewStringUTF("");
}

extern "C" JNIEXPORT void JNICALL
Java_com_eli_cpp_MainActivity_setParticleCountNative(JNIEnv* env, jobject /* this */, jint count) {
    if (fluidSystem) {
        fluidSystem->setParticleCount(count);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_eli_cpp_MainActivity_setInteractionNative(JNIEnv* env, jobject /* this */, jint id, jfloat x, jfloat y, jboolean active) {
    if (fluidSystem) {
        fluidSystem->setInteraction(id, x, y, active);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_eli_cpp_MainActivity_setCutoutNative(JNIEnv* env, jobject /* this */, jfloat left, jfloat top, jfloat right, jfloat bottom) {
    hasPendingCutout = true;
    pendingCutoutL = left;
    pendingCutoutT = top;
    pendingCutoutR = right;
    pendingCutoutB = bottom;
    if (fluidSystem) {
        fluidSystem->setCutout(left, top, right, bottom);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_eli_cpp_MainActivity_setInteractionTypeNative(JNIEnv* env, jobject /* this */, jboolean repulsive) {
    if (fluidSystem) {
        fluidSystem->setInteractionType(repulsive);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_eli_cpp_MainActivity_setQualityNative(JNIEnv* env, jobject /* this */, jint level) {
    if (fluidSystem) {
        fluidSystem->setQuality(level);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_eli_cpp_MainActivity_setGravityNative(JNIEnv* env, jobject /* this */, jfloat x, jfloat y) {
    if (fluidSystem) {
        fluidSystem->setGravity(x, y);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_eli_cpp_MainActivity_setBackgroundColorNative(JNIEnv* env, jobject /* this */, jfloat r, jfloat g, jfloat b) {
    hasPendingBgColor = true;
    pendingBgR = r;
    pendingBgG = g;
    pendingBgB = b;
    if (renderer) {
        renderer->setBackgroundColor(r, g, b);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_eli_cpp_MainActivity_setParticleColorNative(JNIEnv* env, jobject /* this */, jfloat r, jfloat g, jfloat b) {
    hasPendingParticleColor = true;
    pendingPR = r;
    pendingPG = g;
    pendingPB = b;
    if (renderer) {
        renderer->setParticleColor(r, g, b);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_eli_cpp_MainActivity_setViscosityNative(JNIEnv* env, jobject /* this */, jfloat viscosity) {
    if (fluidSystem) {
        fluidSystem->setViscosity(viscosity);
    }
}
