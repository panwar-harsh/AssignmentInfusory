package com.example.myapplication.render

import kotlin.math.cos
import kotlin.math.sin

internal object Math3 {
    fun identity(): FloatArray = floatArrayOf(
        1f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f,
        0f, 0f, 1f, 0f,
        0f, 0f, 0f, 1f,
    )

    fun multiply(a: FloatArray, b: FloatArray, out: FloatArray = FloatArray(16)): FloatArray {
        for (col in 0..3) {
            for (row in 0..3) {
                out[col * 4 + row] =
                    a[0 * 4 + row] * b[col * 4 + 0] +
                        a[1 * 4 + row] * b[col * 4 + 1] +
                        a[2 * 4 + row] * b[col * 4 + 2] +
                        a[3 * 4 + row] * b[col * 4 + 3]
            }
        }
        return out
    }

    fun rotationYawPitch(yawDeg: Float, pitchDeg: Float, out: FloatArray = FloatArray(16)): FloatArray {
        val yaw = Math.toRadians(yawDeg.toDouble())
        val pitch = Math.toRadians(pitchDeg.toDouble())
        val cy = cos(yaw).toFloat()
        val sy = sin(yaw).toFloat()
        val cp = cos(pitch).toFloat()
        val sp = sin(pitch).toFloat()
        // Ry * Rx, column-major.
        out[0] = cy
        out[1] = sy * sp
        out[2] = -sy * cp
        out[3] = 0f
        out[4] = 0f
        out[5] = cp
        out[6] = sp
        out[7] = 0f
        out[8] = sy
        out[9] = -cy * sp
        out[10] = cy * cp
        out[11] = 0f
        out[12] = 0f
        out[13] = 0f
        out[14] = 0f
        out[15] = 1f
        return out
    }

    fun transformPoint(m: FloatArray, x: Float, y: Float, z: Float, out: FloatArray) {
        out[0] = m[0] * x + m[4] * y + m[8] * z + m[12]
        out[1] = m[1] * x + m[5] * y + m[9] * z + m[13]
        out[2] = m[2] * x + m[6] * y + m[10] * z + m[14]
    }

    fun mulMat4Vec4(m: DoubleArray, v: DoubleArray, out: DoubleArray) {
        for (row in 0..3) {
            out[row] =
                m[0 * 4 + row] * v[0] +
                    m[1 * 4 + row] * v[1] +
                    m[2 * 4 + row] * v[2] +
                    m[3 * 4 + row] * v[3]
        }
    }

    fun translationScale(tx: Float, ty: Float, tz: Float, scale: Float): FloatArray {
        return floatArrayOf(
            scale, 0f, 0f, 0f,
            0f, scale, 0f, 0f,
            0f, 0f, scale, 0f,
            tx, ty, tz, 1f,
        )
    }
}
