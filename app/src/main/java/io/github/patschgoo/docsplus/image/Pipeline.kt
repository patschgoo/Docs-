package io.github.patschgoo.docsplus.image

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import io.github.patschgoo.docsplus.data.Enhance
import io.github.patschgoo.docsplus.data.Page
import io.github.patschgoo.docsplus.data.PageLayout
import io.github.patschgoo.docsplus.data.PaperSize
import io.github.patschgoo.docsplus.data.Preset
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfFloat
import org.opencv.core.MatOfInt
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import java.io.File
import kotlin.math.max
import kotlin.math.min

/** Turns an original photo into the finished page: cut out, flattened, rotated and cleaned up. */
object Pipeline {
    const val MAX_SIDE = 3000

    fun decode(file: File, maxSide: Int = MAX_SIDE): Bitmap {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, o)
        var sample = 1
        while (max(o.outWidth, o.outHeight) / sample > maxSide) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    fun render(original: File, page: Page, maxSide: Int = MAX_SIDE): Bitmap {
        val bmp = decode(original, maxSide)
        val rgba = Mat()
        Utils.bitmapToMat(bmp, rgba)
        bmp.recycle()
        val rgb = Mat()
        Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
        rgba.release()

        var m = if (page.corners != null && Detector.isQuadSane(page.corners)) Detector.warp(rgb, page.corners).also { rgb.release() } else rgb
        when (page.rotation) {
            90 -> Mat().also { Core.rotate(m, it, Core.ROTATE_90_CLOCKWISE); m.release(); m = it }
            180 -> Mat().also { Core.rotate(m, it, Core.ROTATE_180); m.release(); m = it }
            270 -> Mat().also { Core.rotate(m, it, Core.ROTATE_90_COUNTERCLOCKWISE); m.release(); m = it }
        }
        val out = enhance(m, page.enhance)
        m.release()
        val res = Bitmap.createBitmap(out.cols(), out.rows(), Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(out, res)
        out.release()
        return res
    }

    /** Applies the clean-up to an RGB image and returns a new RGB image. */
    fun enhance(src: Mat, e: Enhance): Mat {
        var m = src.clone()

        if (e.removeFingers) removeFingers(m)

        if (e.removeShadows || e.magicClean) {
            val r = flattenLight(m)
            m.release(); m = r
        }

        if (e.magicClean) {
            val r = whitenPaper(m)
            m.release(); m = r
        }

        if (e.smoothWrinkles) {
            val small = Mat()
            Imgproc.bilateralFilter(m, small, 7, 40.0, 40.0)
            m.release(); m = small
        }

        when (e.preset) {
            Preset.ORIGINAL -> Unit
            Preset.AUTO -> Unit // Auto is the clean-up switches (shadows + magic clean) on their own.
            Preset.GRAY -> {
                val g = Mat()
                Imgproc.cvtColor(m, g, Imgproc.COLOR_RGB2GRAY)
                Imgproc.cvtColor(g, m, Imgproc.COLOR_GRAY2RGB)
                g.release()
            }
            Preset.BW -> {
                val g = Mat()
                Imgproc.cvtColor(m, g, Imgproc.COLOR_RGB2GRAY)
                val block = (max(m.cols(), m.rows()) / 60).let { if (it % 2 == 0) it + 1 else it }.coerceIn(15, 61)
                Imgproc.adaptiveThreshold(g, g, 255.0, Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C, Imgproc.THRESH_BINARY, block, 12.0)
                Imgproc.cvtColor(g, m, Imgproc.COLOR_GRAY2RGB)
                g.release()
            }
            Preset.COLOR -> {
                val hsv = Mat()
                Imgproc.cvtColor(m, hsv, Imgproc.COLOR_RGB2HSV)
                val ch = ArrayList<Mat>()
                Core.split(hsv, ch)
                ch[1].convertTo(ch[1], -1, 1.55, 0.0)
                ch[2].convertTo(ch[2], -1, 1.1, -8.0)
                Core.merge(ch, hsv)
                Imgproc.cvtColor(hsv, m, Imgproc.COLOR_HSV2RGB)
                ch.forEach { it.release() }; hsv.release()
            }
        }

        if (e.brightness != 0 || e.contrast != 0) {
            val a = 1.0 + e.contrast / 100.0
            val b = e.brightness * 2.0 + (1 - a) * 128
            m.convertTo(m, -1, a, b)
        }
        if (e.sharpness > 0) {
            val blur = Mat()
            Imgproc.GaussianBlur(m, blur, Size(0.0, 0.0), 2.5)
            val amt = e.sharpness / 60.0
            Core.addWeighted(m, 1 + amt, blur, -amt, 0.0, m)
            blur.release()
        }
        return m
    }

    /**
     * Evens out uneven light and shadows. The light is estimated once, on brightness only and at low
     * resolution, and every colour channel gets the same gain: colours keep their balance (no fringes)
     * and the gain is capped so dark areas don't turn into noise.
     */
    private fun flattenLight(src: Mat): Mat {
        val gray = Mat()
        Imgproc.cvtColor(src, gray, Imgproc.COLOR_RGB2GRAY)
        val big = max(src.cols(), src.rows())
        val f = (400.0 / big).coerceAtMost(1.0)
        val small = Mat()
        Imgproc.resize(gray, small, Size(), f, f, Imgproc.INTER_AREA)
        gray.release()
        // Background = paper: a max filter removes the ink, a blur removes what is left of it.
        val k = (max(small.cols(), small.rows()) / 25).let { if (it % 2 == 0) it + 1 else it }.coerceAtLeast(5)
        Imgproc.dilate(small, small, Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(k.toDouble(), k.toDouble())))
        Imgproc.medianBlur(small, small, (k * 2 + 1).coerceAtMost(255))
        Imgproc.GaussianBlur(small, small, Size(0.0, 0.0), k.toDouble())
        val paper = percentile(small, 0.95).coerceAtLeast(1.0)
        val bg = Mat()
        small.convertTo(bg, CvType.CV_32F)
        small.release()
        // gain = paper level / local light, at most 2x brighter and never darker than 0.85x.
        Core.max(bg, Scalar(paper / 2.0), bg)
        val gainSmall = Mat()
        Core.divide(paper, bg, gainSmall)
        bg.release()
        Core.min(gainSmall, Scalar(2.0), gainSmall)
        Core.max(gainSmall, Scalar(0.85), gainSmall)
        val gain = Mat()
        Imgproc.resize(gainSmall, gain, src.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
        gainSmall.release()
        val gain3 = Mat()
        Core.merge(listOf(gain, gain, gain), gain3)
        gain.release()
        val fsrc = Mat()
        src.convertTo(fsrc, CvType.CV_32FC3)
        Core.multiply(fsrc, gain3, fsrc)
        gain3.release()
        val out = Mat()
        fsrc.convertTo(out, CvType.CV_8UC3)
        fsrc.release()
        return out
    }

    /**
     * Makes paper white and ink dark with a gentle curve picked from the image itself
     * (no fixed clipping, so pale print and photos keep their detail).
     */
    private fun whitenPaper(src: Mat): Mat {
        val gray = Mat()
        Imgproc.cvtColor(src, gray, Imgproc.COLOR_RGB2GRAY)
        val black = percentile(gray, 0.01).coerceAtMost(50.0)
        val white = percentile(gray, 0.90).coerceIn(140.0, 250.0)
        gray.release()
        if (white - black < 40) return src.clone()
        val lut = Mat(1, 256, CvType.CV_8UC1)
        val bytes = ByteArray(256)
        for (i in 0 until 256) {
            val t = ((i - black) / (white - black)).coerceIn(0.0, 1.0)
            // Soft shoulder near white instead of a hard clip.
            val y = if (t < 0.8) Math.pow(t / 0.8, 1.4) * 0.95 else 0.95 + (1 - (1 - (t - 0.8) / 0.2).let { it * it }) * 0.05
            bytes[i] = (y * 255).toInt().coerceIn(0, 255).toByte()
        }
        lut.put(0, 0, bytes)
        val out = Mat()
        Core.LUT(src, lut, out)
        lut.release()
        return out
    }

    /** Grey level below which the given share of pixels lies (single-channel 8-bit image). */
    private fun percentile(gray: Mat, q: Double): Double {
        val hist = Mat()
        Imgproc.calcHist(listOf(gray), MatOfInt(0), Mat(), hist, MatOfInt(256), MatOfFloat(0f, 256f))
        val total = gray.total().toDouble()
        var acc = 0.0
        var res = 255.0
        for (i in 0 until 256) {
            acc += hist.get(i, 0)[0]
            if (acc >= total * q) { res = i.toDouble(); break }
        }
        hist.release()
        return res
    }

    /** Paints skin-coloured blobs that touch the image border white (fingers holding the page). */
    private fun removeFingers(m: Mat) {
        val ycc = Mat()
        Imgproc.cvtColor(m, ycc, Imgproc.COLOR_RGB2YCrCb)
        val mask = Mat()
        Core.inRange(ycc, Scalar(40.0, 138.0, 77.0), Scalar(255.0, 178.0, 127.0), mask)
        ycc.release()
        Imgproc.morphologyEx(mask, mask, Imgproc.MORPH_OPEN, Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(7.0, 7.0)))
        val labels = Mat(); val stats = Mat(); val cents = Mat()
        val n = Imgproc.connectedComponentsWithStats(mask, labels, stats, cents)
        val w = m.cols(); val h = m.rows()
        val keep = Mat.zeros(mask.size(), CvType.CV_8UC1)
        for (i in 1 until n) {
            val x = stats.get(i, Imgproc.CC_STAT_LEFT)[0].toInt()
            val y = stats.get(i, Imgproc.CC_STAT_TOP)[0].toInt()
            val bw = stats.get(i, Imgproc.CC_STAT_WIDTH)[0].toInt()
            val bh = stats.get(i, Imgproc.CC_STAT_HEIGHT)[0].toInt()
            val area = stats.get(i, Imgproc.CC_STAT_AREA)[0]
            val touches = x <= 2 || y <= 2 || x + bw >= w - 2 || y + bh >= h - 2
            if (touches && area > w * h * 0.002 && area < w * h * 0.15) {
                val one = Mat()
                Core.compare(labels, Scalar(i.toDouble()), one, Core.CMP_EQ)
                Core.bitwise_or(keep, one, keep)
                one.release()
            }
        }
        Imgproc.dilate(keep, keep, Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(15.0, 15.0)))
        m.setTo(Scalar(255.0, 255.0, 255.0), keep)
        listOf(ycc, mask, labels, stats, cents, keep).forEach { it.release() }
    }
}

/** Places a finished page image on paper. Sizes in PDF points (1/72 inch). */
object Layout {
    data class Placement(val pageW: Float, val pageH: Float, val dest: RectF)

    private const val MM = 72f / 25.4f

    fun place(imgW: Int, imgH: Int, l: PageLayout): Placement {
        if (l.paper == PaperSize.FIT) {
            val s = 842f / max(imgW, imgH)
            val w = imgW * s; val h = imgH * s
            return Placement(w, h, RectF(0f, 0f, w, h))
        }
        var pw = l.paper.widthMm * MM
        var ph = l.paper.heightMm * MM
        if (imgW > imgH) { val t = pw; pw = ph; ph = t }
        val margin = (if (l.custom) l.marginMm else 15) * MM
        val aw = pw - 2 * margin
        val ah = ph - 2 * margin
        val s = min(aw / imgW, ah / imgH)
        val w = imgW * s; val h = imgH * s
        val pos = if (l.custom) l.position else 4
        val col = pos % 3; val row = pos / 3
        val x = margin + (aw - w) * col / 2f
        val y = margin + (ah - h) * row / 2f
        return Placement(pw, ph, RectF(x, y, x + w, y + h))
    }

    /** Draws the page as it will be exported, at the given width in pixels. */
    fun compose(img: Bitmap, l: PageLayout, outLongSide: Int = 2000): Bitmap {
        if (l.paper == PaperSize.FIT) return img
        val p = place(img.width, img.height, l)
        val s = outLongSide / max(p.pageW, p.pageH)
        val out = Bitmap.createBitmap((p.pageW * s).toInt(), (p.pageH * s).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        val d = RectF(p.dest.left * s, p.dest.top * s, p.dest.right * s, p.dest.bottom * s)
        c.drawBitmap(img, null, d, Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    fun rotate(b: Bitmap, deg: Int): Bitmap {
        if (deg % 360 == 0) return b
        val m = Matrix().apply { postRotate(deg.toFloat()) }
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
    }
}
