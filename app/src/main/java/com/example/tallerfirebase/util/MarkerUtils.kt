package com.example.tallerfirebase.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy

suspend fun loadCircularMarker(context: Context, url: String): Bitmap {
    return try {
        val bitmap = Glide.with(context)
            .asBitmap()
            .load(url.ifBlank { "https://via.placeholder.com/150" })
            .diskCacheStrategy(DiskCacheStrategy.ALL)
            .circleCrop()
            .submit(150, 150) // ← Cambiar de 100 a 150 para marcadores más grandes
            .get()

        getCircularBitmap(bitmap)
    } catch (e: Exception) {
        createDefaultMarker(150, 150) // ← También aquí
    }
}
private fun getCircularBitmap(bitmap: Bitmap): Bitmap {
    val size = 120 // Tamaño total con borde
    val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(output)

    // Dibujar borde blanco
    val borderPaint = Paint().apply {
        isAntiAlias = true
        color = 0xFFFFFFFF.toInt()
        style = Paint.Style.FILL
    }
    canvas.drawCircle(size / 2f, size / 2f, size / 2f, borderPaint)

    // Dibujar imagen circular más pequeña
    val imagePaint = Paint().apply {
        isAntiAlias = true
    }
    val imageSize = size - 10 // Espacio para el borde
    val scaledBitmap = Bitmap.createScaledBitmap(bitmap, imageSize, imageSize, true)

    canvas.drawCircle(size / 2f, size / 2f, imageSize / 2f, imagePaint)
    imagePaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)

    val rect = Rect(5, 5, size - 5, size - 5)
    canvas.drawBitmap(scaledBitmap, null, rect, imagePaint)

    return output
}

private fun createDefaultMarker(width: Int, height: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint().apply {
        color = 0xFF2196F3.toInt()
        isAntiAlias = true
    }
    canvas.drawCircle(width / 2f, height / 2f, width / 2f, paint)
    return bitmap
}

private fun getCircularBitmapWithOnlineIndicator(bitmap: Bitmap, isOnline: Boolean): Bitmap {
    val size = 120
    val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(output)

    // Dibujar imagen circular
    val imagePaint = Paint().apply { isAntiAlias = true }
    canvas.drawCircle(size / 2f, size / 2f, size / 2f, imagePaint)
    imagePaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)

    val scaledBitmap = Bitmap.createScaledBitmap(bitmap, size, size, true)
    canvas.drawBitmap(scaledBitmap, 0f, 0f, imagePaint)

    // Agregar punto verde de "online" en la esquina
    if (isOnline) {
        val indicatorPaint = Paint().apply {
            isAntiAlias = true
            color = 0xFF4CAF50.toInt() // Verde
            style = Paint.Style.FILL
        }
        val indicatorRadius = size * 0.15f
        canvas.drawCircle(
            size * 0.85f,
            size * 0.85f,
            indicatorRadius,
            indicatorPaint
        )

        // Borde blanco del indicador
        indicatorPaint.color = 0xFFFFFFFF.toInt()
        indicatorPaint.style = Paint.Style.STROKE
        indicatorPaint.strokeWidth = 3f
        canvas.drawCircle(
            size * 0.85f,
            size * 0.85f,
            indicatorRadius,
            indicatorPaint
        )
    }

    return output
}