package com.iptvplayer.app.player

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 3D yan yana algısı (sahip 2026-12-19): iki yarısı aynı kare SBS sayılır, düz kare karar dışı. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SbsTest {
    private fun frame(sbs: Boolean): Bitmap {
        val b = Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888)
        val rnd = java.util.Random(7)
        for (y in 0 until 36) for (x in 0 until 32) {
            val v = rnd.nextInt(256); b.setPixel(x, y, android.graphics.Color.rgb(v, v, v))
            val w = if (sbs) v else rnd.nextInt(256); b.setPixel(x + 32, y, android.graphics.Color.rgb(w, w, w))
        }
        return b
    }

    @Test fun sideBySide() = assertEquals(true, PlayerActivity.halvesAlike(frame(true)))
    @Test fun normal() = assertEquals(false, PlayerActivity.halvesAlike(frame(false)))
    @Test fun flat() = assertEquals(null, PlayerActivity.halvesAlike(Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888)))
}
