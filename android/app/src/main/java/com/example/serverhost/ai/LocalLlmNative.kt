package com.example.serverhost.ai

/** JNI bridge to the ARM64 llama.cpp build packaged with ServerHost. */
internal object LocalLlmNative {
    private val libraryLoaded: Boolean = runCatching {
        System.loadLibrary("serverhost_llama_jni")
    }.isSuccess

    fun isAvailable(): Boolean = libraryLoaded
    external fun nativeLoadModel(modelPath: String, threads: Int): String?
    external fun nativeGenerate(prompt: String, maxTokens: Int): String
    external fun nativeUnloadModel()
}
