package com.glass.widgets.feature.memories

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CropMathTest {
    @Test fun centeredCropKeepsTargetAspect() {
        // Photo 4000×3000 dans un widget carré : carré de 3000 centré.
        val r = CropMath.cropRect(4000, 3000, 300, 300, 0.5f, 0.5f, 1f)
        assertEquals(CropRect(500, 0, 3500, 3000), r)
    }

    @Test fun wideTargetOnPortraitPhoto() {
        val r = CropMath.cropRect(1000, 2000, 400, 200, 0.5f, 0.5f, 1f)
        assertEquals(1000, r.width)
        assertEquals(500, r.height)
        assertEquals(750, r.top)
    }

    @Test fun focalPointIsClampedInsideImage() {
        val left = CropMath.cropRect(4000, 3000, 300, 300, 0f, 0.5f, 1f)
        assertEquals(0, left.left)
        val right = CropMath.cropRect(4000, 3000, 300, 300, 1f, 0.5f, 1f)
        assertEquals(4000, right.right)
        val outOfRange = CropMath.cropRect(4000, 3000, 300, 300, 5f, -3f, 1f)
        assertEquals(right, outOfRange.copy(top = right.top, bottom = right.bottom))
        assertEquals(0, outOfRange.top)
    }

    @Test fun zoomShrinksAroundFocalPoint() {
        val r = CropMath.cropRect(4000, 3000, 300, 300, 0.25f, 0.25f, 2f)
        assertEquals(1500, r.width)
        assertEquals(1500, r.height)
        assertEquals(250, r.left) // centre 1000 − 750
        assertEquals(0, r.top) // centre 750 − 750
        val clamped = CropMath.cropRect(4000, 3000, 300, 300, 0.5f, 0.5f, 50f)
        assertEquals(750, clamped.width) // zoom borné à 4
    }

    @Test fun degenerateInputs() {
        assertEquals(CropRect(0, 0, 0, 0), CropMath.cropRect(0, 100, 10, 10, 0.5f, 0.5f, 1f))
        val r = CropMath.cropRect(100, 100, 0, 0, 0.5f, 0.5f, 1f) // cible inconnue → carré
        assertEquals(100, r.width)
        val (w, h) = CropMath.outputSize(1200, 600, 600)
        assertEquals(600, w); assertEquals(300, h)
        val (sw, sh) = CropMath.outputSize(100, 50, 600)
        assertTrue(sw == 100 && sh == 50)
    }
}
