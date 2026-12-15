package io.github.patschgoo.docsplus.image

import android.graphics.Bitmap
import io.github.patschgoo.docsplus.data.Pt
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/** Finds the four corners of a sheet of paper in a photo. */
object Detector {

    /** Corners as fractions of the bitmap size, ordered top-left, top-right, bottom-right, bottom-left. */
    fun detect(bitmap: Bitmap): List<Pt>? {
        val rgba = Mat()
        Utils.bitmapToMat(bitmap, rgba)
        val gray = Mat()
        Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
        rgba.release()
        return detectGray(gray).also { gray.release() }
    }

    /** Works on a single-channel image (for example the Y plane of a camera frame). */
    fun detectGray(grayIn: Mat): List<Pt>? {
        val w0 = grayIn.cols().toDouble()
        val h0 = grayIn.rows().toDouble()
        val scale = 480.0 / max(w0, h0)
        val gray = Mat()
        if (scale < 1.0) Imgproc.resize(grayIn, gray, Size(w0 * scale, h0 * scale), 0.0, 0.0, Imgproc.INTER_AREA) else grayIn.copyTo(gray)
        val s = if (scale < 1.0) scale else 1.0
        val w = gray.cols().toDouble()
        val h = gray.rows().toDouble()

        val blur = Mat()
        Imgproc.GaussianBlur(gray, blur, Size(5.0, 5.0), 0.0)
        // Close small gaps (text) so the page reads as one bright shape.
        Imgproc.morphologyEx(blur, blur, Imgproc.MORPH_CLOSE, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(9.0, 9.0)))

        val candidates = mutableListOf<List<Point>>()
        val edges = Mat()
        Imgproc.Canny(blur, edges, 30.0, 120.0)
        Imgproc.dilate(edges, edges, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0)))
        candidates += quads(edges, w * h)

        if (candidates.isEmpty()) {
            val th = Mat()
            Imgproc.threshold(blur, th, 0.0, 255.0, Imgproc.THRESH_BINARY + Imgproc.THRESH_OTSU)
            candidates += quads(th, w * h)
            th.release()
        }
        gray.release(); blur.release(); edges.release()

        val best = candidates.maxByOrNull { area(it) } ?: return null
        return order(best).map { Pt((it.x / s / w0).toFloat().coerceIn(0f, 1f), (it.y / s / h0).toFloat().coerceIn(0f, 1f)) }
    }

    private fun quads(bin: Mat, imgArea: Double): List<List<Point>> {
        val contours = ArrayList<MatOfPoint>()
        val hier = Mat()
        Imgproc.findContours(bin, contours, hier, Imgproc.RETR_LIST, Imgproc.CHAIN_APPROX_SIMPLE)
        hier.release()
        val out = mutableListOf<List<Point>>()
        for (c in contours) {
            val c2 = MatOfPoint2f(*c.toArray())
            val peri = Imgproc.arcLength(c2, true)
            val approx = MatOfPoint2f()
            Imgproc.approxPolyDP(c2, approx, 0.02 * peri, true)
            val pts = approx.toArray().toList()
            val a = abs(Imgproc.contourArea(approx))
            if (pts.size == 4 && a > imgArea * 0.12 && Imgproc.isContourConvex(MatOfPoint(*approx.toArray()))) {
                out += pts
            } else if (a > imgArea * 0.25 && pts.size in 5..8) {
                // Rounded or slightly bent sheet: fall back to its rotated bounding box.
                val r = Imgproc.minAreaRect(c2)
                val box = arrayOfNulls<Point>(4)
                r.points(box)
                out += box.filterNotNull()
            }
            c2.release(); approx.release(); c.release()
        }
        return out
    }

    private fun area(p: List<Point>): Double {
        var s = 0.0
        for (i in p.indices) {
            val a = p[i]; val b = p[(i + 1) % p.size]
            s += a.x * b.y - b.x * a.y
        }
        return abs(s) / 2
    }

    fun order(p: List<Point>): List<Point> {
        val tl = p.minByOrNull { it.x + it.y }!!
        val br = p.maxByOrNull { it.x + it.y }!!
        val tr = p.minByOrNull { it.y - it.x }!!
        val bl = p.maxByOrNull { it.y - it.x }!!
        return listOf(tl, tr, br, bl)
    }

    /** Flattens the quad of the source into a rectangle. */
    fun warp(src: Mat, corners: List<Pt>): Mat {
        val w = src.cols().toDouble()
        val h = src.rows().toDouble()
        val p = corners.map { Point(it.x * w, it.y * h) }
        val outW = max(hypot(p[1].x - p[0].x, p[1].y - p[0].y), hypot(p[2].x - p[3].x, p[2].y - p[3].y))
        val outH = max(hypot(p[3].x - p[0].x, p[3].y - p[0].y), hypot(p[2].x - p[1].x, p[2].y - p[1].y))
        val srcM = MatOfPoint2f(*p.toTypedArray())
        val dstM = MatOfPoint2f(Point(0.0, 0.0), Point(outW, 0.0), Point(outW, outH), Point(0.0, outH))
        val m = Imgproc.getPerspectiveTransform(srcM, dstM)
        val out = Mat(outH.toInt().coerceAtLeast(1), outW.toInt().coerceAtLeast(1), src.type())
        Imgproc.warpPerspective(src, out, m, out.size(), Imgproc.INTER_CUBIC, Core.BORDER_REPLICATE)
        srcM.release(); dstM.release(); m.release()
        return out
    }

    /** Pulls each corner to the nearest strong edge corner in a small window ("Snap to edges"). */
    fun snap(bitmap: Bitmap, corners: List<Pt>): List<Pt> {
        val found = detect(bitmap) ?: return corners
        return corners.mapIndexed { i, c ->
            val f = found[i]
            if (hypot((f.x - c.x).toDouble(), (f.y - c.y).toDouble()) < 0.12) f else c
        }
    }

    fun isQuadSane(c: List<Pt>?): Boolean {
        if (c == null || c.size != 4) return false
        val m = MatOfPoint2f(*c.map { Point(it.x.toDouble(), it.y.toDouble()) }.toTypedArray())
        val a = abs(Imgproc.contourArea(m))
        m.release()
        return a > 0.05
    }

    @Suppress("unused")
    private fun emptyMat() = Mat(1, 1, CvType.CV_8UC1)
}
