package com.baskettv23.mambadown.debrid

data class DeviceCode(
    val deviceCode: String,
    val userCode: String,
    val url: String,
    val interval: Int,
    val expiresIn: Int,
)

data class Resolved(val url: String, val fileName: String, val size: Long)

interface Debrid {
    val id: String
    val name: String
    val linkUrl: String
    fun isLinked(): Boolean
    suspend fun startLink(): DeviceCode
    /** true cuando la cuenta quedó vinculada; false si aún está pendiente. */
    suspend fun pollLink(dc: DeviceCode): Boolean
    suspend fun account(): String
    suspend fun resolveMagnet(magnet: String, fileIdx: Int?, onStatus: (String) -> Unit): Resolved
    suspend fun unrestrict(url: String): Resolved?
    fun unlink()
}

internal val VIDEO_EXT = setOf("mkv", "mp4", "avi", "m4v", "mov", "ts", "webm", "wmv", "mpg", "mpeg")

internal fun isVideo(name: String) = name.substringAfterLast('.', "").lowercase() in VIDEO_EXT
