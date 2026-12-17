package com.glass.widgets.feature.memories

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF

/** Rendu bitmap des photos (recadrage, coins arrondis, mosaïque) — côté ≤ [MAX_SIDE] px pour RemoteViews. */
object MemoriesRender {
    const val MAX_SIDE = 600
    const val SOURCE_SIDE = 900
    const val TILE_SOURCE_SIDE = 300

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private fun roundClip(c: Canvas, r: RectF, radius: Float) {
        if (radius <= 0f) return
        c.clipPath(Path().apply { addRoundRect(r, radius, radius, Path.Direction.CW) })
    }

    private fun drawCropped(c: Canvas, src: Bitmap, dst: RectF, focusX: Float, focusY: Float, zoom: Float) {
        val cr = CropMath.cropRect(src.width, src.height, dst.width().toInt(), dst.height().toInt(), focusX, focusY, zoom)
        c.drawBitmap(src, Rect(cr.left, cr.top, cr.right, cr.bottom), dst, paint)
    }

    /** Photo recadrée au ratio [targetW]×[targetH] (px réels du widget), coins arrondis de [radiusPx] (px réels). */
    fun cropped(src: Bitmap, targetW: Int, targetH: Int, focusX: Float, focusY: Float, zoom: Float, radiusPx: Float, maxSide: Int = MAX_SIDE): Bitmap {
        val (w, h) = CropMath.outputSize(targetW, targetH, maxSide)
        val scale = w.toFloat() / targetW.coerceAtLeast(1)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val r = RectF(0f, 0f, w.toFloat(), h.toFloat())
        roundClip(c, r, radiusPx * scale)
        drawCropped(c, src, r, focusX, focusY, zoom)
        return out
    }

    data class Tile(val bitmap: Bitmap, val focusX: Float, val focusY: Float, val zoom: Float)

    /** Mosaïque [cols]×[rows] ; cases vides laissées translucides. */
    fun mosaic(tiles: List<Tile>, cols: Int, rows: Int, targetW: Int, targetH: Int, gapPx: Float, radiusPx: Float): Bitmap {
        val (w, h) = CropMath.outputSize(targetW, targetH, MAX_SIDE)
        val scale = w.toFloat() / targetW.coerceAtLeast(1)
        val gap = gapPx * scale
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val cellW = (w - gap * (cols - 1)) / cols
        val cellH = (h - gap * (rows - 1)) / rows
        val empty = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(40, 255, 255, 255) }
        for (i in 0 until cols * rows) {
            val col = i % cols; val row = i / cols
            val r = RectF(col * (cellW + gap), row * (cellH + gap), col * (cellW + gap) + cellW, row * (cellH + gap) + cellH)
            c.save()
            roundClip(c, r, radiusPx * scale)
            val t = tiles.getOrNull(i)
            if (t != null) drawCropped(c, t.bitmap, r, t.focusX, t.focusY, t.zoom) else c.drawRect(r, empty)
            c.restore()
        }
        return out
    }
}
