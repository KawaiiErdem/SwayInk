package com.swayink.studio.renderer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.io.File

class ProjectImageCache(context: Context) {

    private val projectsRoot = File(context.filesDir, "projects")

    private val cache = object : LruCache<String, Bitmap>(48 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return (value.allocationByteCount / 1024).coerceAtLeast(1)
        }
    }

    fun getOrLoad(projectId: String, assetFileName: String): Bitmap? {
        if (projectId.isEmpty() || assetFileName.isEmpty()) return null
        val key = "$projectId/$assetFileName"
        cache.get(key)?.let { existing ->
            if (!existing.isRecycled) return existing
        }
        val file = File(File(File(projectsRoot, projectId), "assets"), assetFileName)
        if (!file.exists()) return null
        val bmp = BitmapFactory.decodeFile(file.absolutePath) ?: return null
        cache.put(key, bmp)
        return bmp
    }

    fun evict(projectId: String, assetFileName: String) {
        cache.remove("$projectId/$assetFileName")
    }

    fun evictAll() {
        cache.evictAll()
    }
}
