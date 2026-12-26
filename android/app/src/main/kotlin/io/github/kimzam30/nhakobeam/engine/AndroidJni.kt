package io.github.kimzam30.nhakobeam.engine

import android.content.Context

/**
 * Hands the Android Application Context to Rust (`ndk_context`) before the engine starts,
 * so `n0-dns-resolver` and `netdev` can read Android's active network DNS servers and interfaces
 * on Wi-Fi / cellular switches instead of falling back to hardcoded resolvers.
 */
object AndroidJni {
    init {
        System.loadLibrary("nhako_ffi")
    }

    @JvmStatic
    external fun initContext(context: Context)
}
