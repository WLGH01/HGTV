package com.wlgh.hgtv.data

import java.io.File

/** 由 CoverLoader 在 IO 线程串行访问。平时增量计数，超过上限才扫描并批量淘汰。 */
internal class CoverDiskCache(private val dir: File, private val limit: Long) {
    private var bytes = 0L

    private fun files() = dir.listFiles { file -> file.isFile && file.extension == "img" }.orEmpty()

    fun size(): Long {
        bytes = files().sumOf { it.length() }
        return bytes
    }

    fun initialize() {
        dir.mkdirs()
        size()
        trim()
    }

    fun read(name: String): ByteArray? {
        val file = File(dir, name)
        return if (file.length() in 1..limit) file.readBytes() else null
    }

    fun write(name: String, data: ByteArray) {
        if (data.isEmpty() || data.size > limit) return
        if (!dir.exists() && !dir.mkdirs()) return
        val file = File(dir, name)
        val oldSize = file.length()
        try {
            file.writeBytes(data)
        } catch (failure: java.io.IOException) {
            file.delete()
            throw failure
        } finally {
            bytes += file.length() - oldSize
        }
        trim()
    }

    private fun trim() {
        if (bytes <= limit) return
        val candidates = files().map { it to it.lastModified() }
        bytes = candidates.sumOf { it.first.length() }
        if (bytes <= limit) return
        for ((file, _) in candidates.sortedBy { it.second }) {
            if (bytes <= limit * 9 / 10) break
            val length = file.length()
            if (file.delete()) bytes -= length
        }
    }

    fun clear(): Long {
        files().forEach { it.delete() }
        return size()
    }
}
