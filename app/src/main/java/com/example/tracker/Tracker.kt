package com.example.tracker

import android.graphics.RectF
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Rect
import org.opencv.imgproc.Imgproc
import kotlin.math.max
import kotlin.math.min

class Tracker {
    class Result(val found: Boolean, val box: RectF, val cx: Float, val cy: Float)

    private var template: Mat? = null
    private var last = Rect()
    private var misses = 0

    @Volatile var isActive = false
        private set

    fun lock(gray: Mat, r: Rect) {
        val x = r.x.coerceIn(0, gray.cols() - 2)
        val y = r.y.coerceIn(0, gray.rows() - 2)
        val w = r.width.coerceIn(8, gray.cols() - x)
        val h = r.height.coerceIn(8, gray.rows() - y)
        val rect = Rect(x, y, w, h)
        template?.release()
        template = gray.submat(rect).clone()
        last = rect
        misses = 0
        isActive = true
    }

    fun reset() {
        template?.release()
        template = null
        isActive = false
    }

    fun update(gray: Mat): Result? {
        val t = template ?: return null
        val pad = 40
        val x0 = max(0, last.x - pad)
        val y0 = max(0, last.y - pad)
        val x1 = min(gray.cols(), last.x + last.width + pad)
        val y1 = min(gray.rows(), last.y + last.height + pad)
        val search = Rect(x0, y0, x1 - x0, y1 - y0)
        if (search.width < t.cols() || search.height < t.rows()) return null

        val roi = gray.submat(search)
        val res = Mat()
        Imgproc.matchTemplate(roi, t, res, Imgproc.TM_CCOEFF_NORMED)
        val mm = Core.minMaxLoc(res)
        res.release()
        roi.release()

        val w = gray.cols().toFloat()
        val h = gray.rows().toFloat()

        if (mm.maxVal < 0.6) {
            misses++
            if (misses > 8) isActive = false
            return Result(false, RectF(), 0f, 0f)
        }
        misses = 0

        val nr = Rect(
            search.x + mm.maxLoc.x.toInt(),
            search.y + mm.maxLoc.y.toInt(),
            t.cols(), t.rows()
        )
        if (mm.maxVal > 0.85) {
            template?.release()
            template = gray.submat(nr).clone()
        }
        last = nr

        val box = RectF(nr.x / w, nr.y / h, (nr.x + nr.width) / w, (nr.y + nr.height) / h)
        return Result(true, box, box.centerX(), box.centerY())
    }
}