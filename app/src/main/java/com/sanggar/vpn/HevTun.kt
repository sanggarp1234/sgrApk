package com.sanggar.vpn

object HevTun {
    init {
        System.loadLibrary("hevjni")
    }

    external fun startNative(configPath: String, tunFd: Int): Int
    external fun stopNative()
    external fun getStats(): LongArray
}
