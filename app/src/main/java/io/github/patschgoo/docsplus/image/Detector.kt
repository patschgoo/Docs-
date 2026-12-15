package io.github.patschgoo.docsplus.image

import android.graphics.Bitmap
import io.github.patschgoo.docsplus.data.Pt
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfFloat
import org.opencv.core.MatOfInt
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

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
        Imgproc.morphologyEx(blur, blur, Imgproc.MORPH_CLOSE, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(7.0, 7.0)))

        // Canny thresholds from the median brightness, so dim and bright scenes behave alike.
        val med = median(blur)
        val lo = (0.66 * med).coerceIn(20.0, 120.0)
        val hi = (1.33 * med).coerceIn(60.0, 220.0)
        val edges = Mat()
        Imgproc.Canny(blur, edges, lo, hi)
        // Edge map used to check that a candidate's sides really lie on edges.
        val support = Mat()
        Imgproc.dilate(edges, support, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(7.0, 7.0)))
        val closedEdges = Mat()
        Imgproc.dilate(edges, closedEdges, Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0)))

        val candidates = mutableListOf<List<Point>>()
        candidates += quads(closedEdges, w, h)
        val th = Mat()
        Imgproc.threshold(blur, th, 0.0, 255.0, Imgproc.THRESH_BINARY + Imgproc.THRESH_OTSU)
        candidates += quads(th, w, h)
        th.release(); closedEdges.release(); edges.release()

        var best: List<Point>? = null
        var bestScore = 0.0
        for (q in candidates) {
            val o = order(q)
            if (!shapeOk(o, w, h)) continue
            val sup = edgeSupport(support, o)
            if (sup < MIN_SUPPORT) continue
            val contrast = insideMinusOutside(blur, o, w, h)
            if (contrast < MIN_CONTRAST) continue
            val score = sup * sqrt(area(o) / (w * h))
            if (score > bestScore) { bestScore = score; best = o }
        }
        gray.release(); blur.release(); support.release()
        val b = best ?: return null
        return b.map { Pt((it.x / s / w0).toFloat().coerceIn(0f, 1f), (it.y / s / h0).toFloat().coerceIn(0f, 1f)) }
    }

    private const val MIN_AREA = 0.08
    private const val MAX_AREA = 0.95
    private const val MIN_SUPPORT = 0.6
    private const val MIN_CONTRAST = 6.0

    /** Every closed shape that simplifies to four corners. */
    private fun quads(bin: Mat, w: Double, h: Double): List<List<Point>> {
        val imgArea = w * h
        val contours = ArrayList<MatOfPoint>()
        val hier = Mat()
        Imgproc.findContours(bin, contours, hier, Imgproc.RETR_LIST, Imgproc.CHAIN_APPROX_SIMPLE)
        hier.release()
        val out = mutableListOf<List<Point>>()
        for (c in contours) {
            val ca = Imgproc.contourArea(c)
            if (ca < imgArea * MIN_AREA) { c.release(); continue }
            // Simplify the convex hull with growing tolerance until it has four corners.
            val hullIdx = MatOfInt()
            Imgproc.convexHull(c, hullIdx)
            val all = c.toArray()
            val hull = MatOfPoint2f(*hullIdx.toArray().map { all[it] }.toTypedArray())
            hullIdx.release()
            val peri = Imgproc.arcLength(hull, true)
            for (eps in doubleArrayOf(0.02, 0.03, 0.045, 0.06)) {
                val approx = MatOfPoint2f()
                Imgproc.approxPolyDP(hull, approx, eps * peri, true)
                val pts = approx.toArray().toList()
                approx.release()
                if (pts.size < 4) break
                if (pts.size == 4) {
                    // The shape must fill its quad: a blob of edges is not a sheet of paper.
                    if (ca / area(pts) > 0.85) out += pts
                    break
                }
            }
            hull.release(); c.release()
        }
        return out
    }

    /** Rejects shapes that cannot be a photographed page. Points are ordered tl, tr, br, bl. */
    private fun shapeOk(p: List<Point>, w: Double, h: Double): Boolean {
        if (p.toSet().size != 4) return false
        val a = area(p) / (w * h)
        if (a < MIN_AREA || a > MAX_AREA) return false
        // A box glued to the frame edges is the photo border or the room, not a page.
        val mx = w * 0.02; val my = h * 0.02
        val nearBorder = p.count { it.x < mx || it.y < my || it.x > w - mx || it.y > h - my }
        if (nearBorder >= 3) return false
        val sides = (0 until 4).map { i -> dist(p[i], p[(i + 1) % 4]) }
        if (sides.any { it < 20 }) return false
        if (min(sides[0], sides[2]) / max(sides[0], sides[2]) < 0.5) return false
        if (min(sides[1], sides[3]) / max(sides[1], sides[3]) < 0.5) return false
        val aspect = (sides[0] + sides[2]) / (sides[1] + sides[3])
        if (aspect < 0.25 || aspect > 4.0) return false
        for (i in 0 until 4) {
            val prev = p[(i + 3) % 4]; val cur = p[i]; val next = p[(i + 1) % 4]
            val v1x = prev.x - cur.x; val v1y = prev.y - cur.y
            val v2x = next.x - cur.x; val v2y = next.y - cur.y
            val cos = (v1x * v2x + v1y * v2y) / (hypot(v1x, v1y) * hypot(v2x, v2y))
            val deg = Math.toDegrees(acos(cos.coerceIn(-1.0, 1.0)))
            if (deg < 55 || deg > 125) return false
        }
        return true
    }

    /** Share of points along the four sides that sit on an edge. Every side must be mostly visible. */
    private fun edgeSupport(edges: Mat, p: List<Point>): Double {
        var hit = 0; var total = 0
        var worst = 1.0
        val w = edges.cols(); val h = edges.rows()
        for (i in 0 until 4) {
            val a = p[i]; val b = p[(i + 1) % 4]
            val n = 60
            var sideHit = 0; var sideTotal = 0
            for (k in 1 until n) {
                val x = (a.x + (b.x - a.x) * k / n).roundToInt()
                val y = (a.y + (b.y - a.y) * k / n).roundToInt()
                if (x < 0 || y < 0 || x >= w || y >= h) continue
                sideTotal++
                if (edges.get(y, x)[0] > 0) sideHit++
            }
            if (sideTotal > 0) worst = min(worst, sideHit.toDouble() / sideTotal)
            hit += sideHit; total += sideTotal
        }
        if (total == 0 || worst < 0.35) return 0.0
        return hit.toDouble() / total
    }

    /** Mean brightness inside the quad minus a band just outside it: paper is lighter than what it lies on. */
    private fun insideMinusOutside(gray: Mat, p: List<Point>, w: Double, h: Double): Double {
        val c = Point(p.sumOf { it.x } / 4, p.sumOf { it.y } / 4)
        fun grow(f: Double) = MatOfPoint(*p.map { Point(c.x + (it.x - c.x) * f, c.y + (it.y - c.y) * f) }.toTypedArray())
        val inner = Mat.zeros(h.toInt(), w.toInt(), CvType.CV_8UC1)
        val outer = Mat.zeros(h.toInt(), w.toInt(), CvType.CV_8UC1)
        val pin = grow(0.9); val pout = grow(1.12); val pedge = grow(1.03)
        Imgproc.fillPoly(inner, listOf(pin), Scalar(255.0))
        Imgproc.fillPoly(outer, listOf(pout), Scalar(255.0))
        Imgproc.fillPoly(outer, listOf(pedge), Scalar(0.0))
        val inMean = Core.mean(gray, inner).`val`[0]
        val outCount = Core.countNonZero(outer)
        val outMean = if (outCount > 50) Core.mean(gray, outer).`val`[0] else 0.0
        inner.release(); outer.release(); pin.release(); pout.release(); pedge.release()
        return inMean - outMean
    }

    private fun median(gray: Mat): Double {
        val hist = Mat()
        Imgproc.calcHist(listOf(gray), MatOfInt(0), Mat(), hist, MatOfInt(256), MatOfFloat(0f, 256f))
        val total = gray.total().toDouble()
        var acc = 0.0
        for (i in 0 until 256) {
            acc += hist.get(i, 0)[0]
            if (acc >= total / 2) { hist.release(); return i.toDouble() }
        }
        hist.release()
        return 128.0
    }

    private fun dist(a: Point, b: Point) = hypot(a.x - b.x, a.y - b.y)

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
        return a > 0.03 && Imgproc.isContourConvex(MatOfPoint(*c.map { Point(it.x * 1000.0, it.y * 1000.0) }.toTypedArray()))
    }

    @Suppress("unused")
    private fun emptyMat() = Mat(1, 1, CvType.CV_8UC1)
}
