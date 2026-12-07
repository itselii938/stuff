package com.yilai.whisper;

/** Thin JNI surface. All whisper.cpp work happens off the UI thread in Kotlin. */
public final class WhisperBridge {

    static {
        System.loadLibrary("shallowfind_whisper");
    }

    private WhisperBridge() {}

    /** Returns a native context handle, or 0 when the model could not be loaded. */
    public static native long nativeInit(String modelPath);

    /** 16 kHz mono float PCM in [-1, 1]. Language is "en" or "auto". */
    public static native String nativeTranscribe(long contextPtr, float[] pcm, String language);

    public static native void nativeRelease(long contextPtr);
}
