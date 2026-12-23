package com.example.ui.filters

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import kotlin.math.roundToInt

internal fun Face3DMaskType.isFaceted(): Boolean =
    this == Face3DMaskType.JADE_FOX || this == Face3DMaskType.SOLAR_GEMS

internal fun drawFacets(
    canvas: Canvas,
    mask: Face3DMaskType,
    face: NormalizedFace3D,
    w: Float,
    h: Float
) {
    val scale = face.width * w
    if (scale <= 0f || !scale.isFinite()) return

    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val path = Path()
    val jade = mask == Face3DMaskType.JADE_FOX
    val palette = if (jade) {
        intArrayOf(0x96FFF0, 0x0FC2AC, 0x126151, 0x38E9AD)
    } else {
        intArrayOf(0xFFFDCE, 0xFFB3EA, 0xC543A2, 0xFF854F)
    }

    fun project(x: Float, y: Float, z: Float): Perspective3DMath.ProjectedVertex =
        Perspective3DMath.projectLocalPoint(
            faceCenterX = face.centerX * w,
            faceCenterY = face.centerY * h,
            faceScale = scale,
            localX = x,
            localY = (face.height * y * h) / scale,
            localZ = z,
            yawDeg = face.yawDeg,
            pitchDeg = face.pitchDeg,
            rollDeg = face.rollDeg
        )

    fun jewel(
        x: Float,
        y: Float,
        radius: Float,
        height: Float,
        depth: Float
    ) {
        val apex = project(x, y, depth - 0.65f * radius)
        val rim = arrayOf(
            project(x, y - height, depth),
            project(x + radius, y, depth),
            project(x, y + height, depth),
            project(x - radius, y, depth)
        )
        for (i in rim.indices) {
            val a = rim[i]
            val b = rim[(i + 1) % 4]
            if ((a.x - apex.x) * (b.y - apex.y) > (a.y - apex.y) * (b.x - apex.x)) {
                val light = a.shade * 0.45f + 0.55f
                fun channel(bits: Int): Int =
                    (((palette[i] shr bits) and 0xFF) * light).roundToInt().coerceIn(0, 255)
                paint.setARGB(255, channel(16), channel(8), channel(0))
                path.rewind()
                path.moveTo(a.x, a.y)
                path.lineTo(b.x, b.y)
                path.lineTo(apex.x, apex.y)
                path.close()
                canvas.drawPath(path, paint)
            }
        }
    }

    val lift = face.smileProb.coerceIn(0f, 1f) * 0.06f
    for (side in listOf(-1f, 1f)) {
        if (jade) {
            jewel(side * 0.36f, -0.46f - lift, 0.16f, 0.24f, 0f)
            jewel(side * 0.35f, 0.09f, 0.11f, 0.06f, -0.1f)
        } else {
            for (i in 1..3) {
                jewel(
                    x = i * side * 0.13f,
                    y = (-0.33f - i * 0.026f) - lift,
                    radius = 0.065f,
                    height = 0.14f - i * 0.02f,
                    depth = -0.08f
                )
            }
        }
    }
    if (jade) {
        jewel(0f, 0.08f, 0.085f, 0.055f, -0.25f)
    } else {
        jewel(0f, -0.33f - lift, 0.095f, 0.16f, -0.16f)
    }
}
