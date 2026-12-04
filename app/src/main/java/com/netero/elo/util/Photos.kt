package com.netero.elo.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.util.Base64
import com.netero.elo.data.Repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/** Preparar a foto de perfil: recorta em quadrado, diminui e converte para texto (base64). */
object PhotoUtil {
    private const val SIZE = 192

    fun squareFromUri(ctx: Context, uri: Uri): Bitmap? {
        val decoded = if (Build.VERSION.SDK_INT >= 28) decodeNew(ctx, uri) else decodeOld(ctx, uri)
        val src = decoded ?: return null
        val side = minOf(src.width, src.height)
        val cropped = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
        return Bitmap.createScaledBitmap(cropped, SIZE, SIZE, true)
    }

    private fun decodeNew(ctx: Context, uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT < 28) return null
        val source = ImageDecoder.createSource(ctx.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width
            val h = info.size.height
            val scale = (SIZE * 2.0 / minOf(w, h)).coerceAtMost(1.0)
            decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
        }
    }

    private fun decodeOld(ctx: Context, uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= SIZE * 2) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: return null
        // Fotos de câmera vêm "deitadas" em alguns celulares: corrige pela orientação EXIF
        val orientation = try {
            ctx.contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) return bmp
        val m = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
    }

    fun toBase64(bmp: Bitmap): String {
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }
}

/** Cache das fotos de perfil (memória + arquivo), pela "versão" de cada foto. */
object Photos {
    private val memory = mutableMapOf<String, Pair<Long, Bitmap>>()

    fun cached(uid: String, version: Long): Bitmap? =
        memory[uid]?.takeIf { it.first == version }?.second

    fun put(uid: String, version: Long, bmp: Bitmap) {
        memory[uid] = version to bmp
    }

    fun remove(uid: String) {
        memory.remove(uid)
    }

    suspend fun load(ctx: Context, uid: String, version: Long): Bitmap? {
        if (version <= 0L) return null
        cached(uid, version)?.let { return it }
        val file = File(ctx.cacheDir, "fotos/${uid}_$version.jpg")
        val fromDisk = withContext(Dispatchers.IO) {
            if (file.exists()) BitmapFactory.decodeFile(file.path) else null
        }
        if (fromDisk != null) {
            put(uid, version, fromDisk)
            return fromDisk
        }
        val doc = Repo.userRef(uid).get().await()
        val b64 = doc.getString("photo") ?: return null
        val bmp = withContext(Dispatchers.IO) {
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            file.parentFile?.mkdirs()
            file.writeBytes(bytes)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } ?: return null
        put(uid, version, bmp)
        return bmp
    }
}
