package com.local.aerocockpit

import android.content.Context
import org.json.JSONObject
import kotlin.math.abs

/**
 * AFM chart interpolation engine.
 * Data points are digitized from the supplied AFM figures and retain figure/page provenance.
 * The engine never extrapolates outside a curve's digitized domain.
 */
class AfmInterpolationEngine(context: Context) {
    data class Point(val x: Double, val y: Double)
    data class Curve(val condition: Double, val points: List<Point>)
    data class Result(
        val value: Double,
        val figure: String,
        val pdfPage: Int,
        val source: String,
        val conditionDescription: String,
        val interpolation: String
    )

    private val root: JSONObject = context.assets.open("afm_digitized_curves.json").bufferedReader().use {
        JSONObject(it.readText())
    }

    private fun curves(chartId: String): Pair<JSONObject, List<Curve>> {
        val chart = root.getJSONObject("charts").getJSONObject(chartId)
        val arr = chart.getJSONArray("curves")
        val out = ArrayList<Curve>()
        for (i in 0 until arr.length()) {
            val c = arr.getJSONObject(i)
            val pts = c.getJSONArray("points")
            val p = ArrayList<Point>()
            for (j in 0 until pts.length()) {
                val a = pts.getJSONArray(j)
                p.add(Point(a.getDouble(0), a.getDouble(1)))
            }
            out.add(Curve(c.getDouble("condition"), p.sortedBy { it.x }))
        }
        return chart to out
    }

    private fun interpolate(points: List<Point>, x: Double): Double? {
        if (points.size < 2 || x < points.first().x || x > points.last().x) return null
        if (abs(x - points.first().x) < 1e-8) return points.first().y
        if (abs(x - points.last().x) < 1e-8) return points.last().y
        for (i in 0 until points.lastIndex) {
            val a = points[i]; val b = points[i + 1]
            if (x >= a.x && x <= b.x) {
                if (abs(b.x - a.x) < 1e-10) return null
                val f = (x - a.x) / (b.x - a.x)
                return a.y + f * (b.y - a.y)
            }
        }
        return null
    }

    private fun inverse(points: List<Point>, y: Double): Double? {
        // Inverse interpolation supports monotonic curves in either direction.
        if (points.size < 2) return null
        val minY = points.minOf { it.y }; val maxY = points.maxOf { it.y }
        if (y < minY || y > maxY) return null
        for (i in 0 until points.lastIndex) {
            val a = points[i]; val b = points[i + 1]
            if (y >= minOf(a.y, b.y) && y <= maxOf(a.y, b.y)) {
                if (abs(b.y - a.y) < 1e-10) continue
                val f = (y - a.y) / (b.y - a.y)
                return a.x + f * (b.x - a.x)
            }
        }
        return null
    }

    /** Evaluate y=f(x, condition), interpolating first along each curve then between curves. */
    fun evaluate(chartId: String, x: Double, condition: Double): Result? {
        val (meta, all) = curves(chartId)
        val sorted = all.sortedBy { it.condition }
        val exact = sorted.firstOrNull { abs(it.condition - condition) < 1e-8 }
        val value = if (exact != null) interpolate(exact.points, x) else {
            val lo = sorted.lastOrNull { it.condition < condition } ?: return null
            val hi = sorted.firstOrNull { it.condition > condition } ?: return null
            val vlo = interpolate(lo.points, x) ?: return null
            val vhi = interpolate(hi.points, x) ?: return null
            val f = (condition - lo.condition) / (hi.condition - lo.condition)
            vlo + f * (vhi - vlo)
        } ?: return null
        return Result(value, meta.getString("figure"), meta.getInt("pdfPage"), meta.getString("source"),
            meta.getString("conditionDescription"), "Linear interpolation on curve + between adjacent curves")
    }

    /** Evaluate x from y=f(x, condition), e.g. maximum weight for pressure altitude and SAT. */
    fun solveX(chartId: String, y: Double, condition: Double): Result? {
        val (meta, all) = curves(chartId)
        val sorted = all.sortedBy { it.condition }
        val exact = sorted.firstOrNull { abs(it.condition - condition) < 1e-8 }
        val value = if (exact != null) inverse(exact.points, y) else {
            val lo = sorted.lastOrNull { it.condition < condition } ?: return null
            val hi = sorted.firstOrNull { it.condition > condition } ?: return null
            val xlo = inverse(lo.points, y) ?: return null
            val xhi = inverse(hi.points, y) ?: return null
            val f = (condition - lo.condition) / (hi.condition - lo.condition)
            xlo + f * (xhi - xlo)
        } ?: return null
        return Result(value, meta.getString("figure"), meta.getInt("pdfPage"), meta.getString("source"),
            meta.getString("conditionDescription"), "Inverse linear interpolation on curve + between adjacent curves")
    }

    fun chartIds(): List<String> {
        val keys = root.getJSONObject("charts").keys()
        val out = ArrayList<String>(); while (keys.hasNext()) out.add(keys.next())
        return out
    }
}
