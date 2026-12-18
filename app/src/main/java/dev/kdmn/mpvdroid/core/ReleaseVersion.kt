package dev.kdmn.mpvdroid.core

/** Releases are tagged `v0.2.<versionCode>`; only the last number is compared. */
object ReleaseVersion {
    private val TAG = Regex("""v\d+\.\d+\.(\d{1,9})""")

    fun code(tag: String): Int? = TAG.matchEntire(tag)?.groupValues?.get(1)?.toInt()

    fun isNewer(tag: String, installed: Long): Boolean = (code(tag) ?: 0) > installed
}
