package com.mobilecraft.kit.bridge

class EngineException(
    val code: String,
    override val message: String,
) : Exception(message)

object NativeLibraryLoader {
    private val loaded = mutableSetOf<String>()

    @Synchronized
    fun ensureLoaded(libraryName: String) {
        if (loaded.add(libraryName)) {
            System.loadLibrary(libraryName)
        }
    }
}
