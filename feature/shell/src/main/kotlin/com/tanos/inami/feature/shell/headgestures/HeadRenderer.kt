package com.tanos.inami.feature.shell.headgestures

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.Build
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Colours for one frame, as ARGB ints so shading never allocates. */
internal class HeadPalette {
    var shadow = 0
    var light = 0
    var rim = 0
    var feature = 0
    var bud = 0
    var budGlow = 0
}

/**
 * A stylised head built once from ellipsoids (skull, jaw, ears, nose, eyes, neck, earbuds) in the
 * head frame: +X right ear, +Y up, +Z back of the head. Each frame rotates the vertices into reused
 * arrays, shades them with Lambert plus a rim light, culls back faces, sorts what's left back to
 * front (insertion sort, since the order barely changes between frames) and draws everything in one
 * `drawVertices` call. API 26–28 draw flat-shaded paths instead, from a coarser mesh.
 */
internal class HeadRenderer(private val useVertices: Boolean = Build.VERSION.SDK_INT >= 29) {
    private val positions: FloatArray
    private val normals: FloatArray
    private val parts: ByteArray
    private val triangles: ShortArray
    private val vertexCount: Int
    private val triangleCount: Int

    private val screen: FloatArray
    private val depth: FloatArray
    private val normalZ: FloatArray
    private val colors: IntArray
    private val triangleDepth: FloatArray
    private val order: IntArray
    private val drawIndices: ShortArray
    private val matrix = FloatArray(9)
    private val vertexPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fallbackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val fallbackPath = Path()

    init {
        val builder = MeshBuilder()
        val lon = if (useVertices) 28 else 16
        val lat = if (useVertices) 20 else 12
        // One deformed surface for skull, jaw and chin: separate intersecting shapes would fight in
        // the painter's sort.
        builder.surface(lon, lat, PART_SKIN) { ux, uy, uz, out ->
            val low = max(0f, -uy)
            val back = max(0f, uz)
            val front = max(0f, -uz)
            out[0] = 0.76f * ux * (1f - 0.32f * low.pow(1.4f))
            out[1] = (if (uy > 0f) 0.95f else 1.02f) * uy + 0.05f
            out[2] = 0.86f * uz * (1f - 0.38f * low * back.pow(0.8f)) -
                0.06f * front * max(0f, 1f - kotlin.math.abs(uy + 0.15f) * 2f) + 0.04f
        }
        builder.ellipsoid(0f, -1.0f, 0.14f, 0.3f, 0.36f, 0.3f, lon / 2, lat / 2, PART_SKIN)
        builder.ellipsoid(0f, -0.12f, -0.86f, 0.07f, 0.13f, 0.1f, 10, 8, PART_SKIN)
        for (side in floatArrayOf(-1f, 1f)) {
            builder.ellipsoid(side * 0.75f, 0f, 0.1f, 0.08f, 0.2f, 0.13f, 10, 8, PART_SKIN)
            builder.ellipsoid(side * 0.26f, 0.2f, -0.76f, 0.07f, 0.045f, 0.035f, 8, 6, PART_FEATURE)
            builder.ellipsoid(side * 0.8f, -0.06f, 0.03f, 0.085f, 0.1f, 0.1f, 10, 8, PART_BUD)
        }
        positions = builder.positions()
        normals = builder.normals()
        parts = builder.parts()
        triangles = builder.triangles()
        vertexCount = positions.size / 3
        triangleCount = triangles.size / 3
        screen = FloatArray(vertexCount * 2)
        depth = FloatArray(vertexCount)
        normalZ = FloatArray(vertexCount)
        colors = IntArray(vertexCount)
        triangleDepth = FloatArray(triangleCount)
        order = IntArray(triangleCount) { it }
        drawIndices = ShortArray(triangleCount * 3)
    }

    /**
     * [qx]..[qw] is the head rotation, [cameraYaw]/[cameraPitch] the orbit in radians, [budPulse] 0..1.
     * Coordinates are projected around ([centerX], [centerY]) with [scale] pixels per head unit.
     */
    fun draw(
        canvas: Canvas,
        qx: Float, qy: Float, qz: Float, qw: Float,
        cameraYaw: Float,
        cameraPitch: Float,
        centerX: Float,
        centerY: Float,
        scale: Float,
        palette: HeadPalette,
        alpha: Float,
        budPulse: Float,
    ) {
        composeMatrix(qx, qy, qz, qw, cameraYaw, cameraPitch)
        val m = matrix
        for (v in 0 until vertexCount) {
            val i = v * 3
            val px = positions[i]; val py = positions[i + 1]; val pz = positions[i + 2]
            val x = m[0] * px + m[1] * py + m[2] * pz
            val y = m[3] * px + m[4] * py + m[5] * pz
            val z = m[6] * px + m[7] * py + m[8] * pz
            val nx = m[0] * normals[i] + m[1] * normals[i + 1] + m[2] * normals[i + 2]
            val ny = m[3] * normals[i] + m[4] * normals[i + 1] + m[5] * normals[i + 2]
            val nz = m[6] * normals[i] + m[7] * normals[i + 1] + m[8] * normals[i + 2]
            val perspective = CAMERA_DISTANCE / (CAMERA_DISTANCE + z)
            screen[v * 2] = centerX + x * perspective * scale
            screen[v * 2 + 1] = centerY - y * perspective * scale
            depth[v] = z
            normalZ[v] = nz
            colors[v] = shade(parts[v], nx, ny, nz, palette, budPulse)
        }
        var visible = 0
        for (t in 0 until triangleCount) {
            val a = triangles[t * 3].toInt(); val b = triangles[t * 3 + 1].toInt(); val c = triangles[t * 3 + 2].toInt()
            triangleDepth[t] = if (normalZ[a] + normalZ[b] + normalZ[c] > BACKFACE_LIMIT) {
                Float.NaN
            } else {
                visible++
                depth[a] + depth[b] + depth[c]
            }
        }
        sortBackToFront()
        // A layer keeps a translucent head from showing its own overlapping parts.
        val layered = alpha < 0.999f
        if (layered) {
            canvas.saveLayerAlpha(0f, 0f, canvas.width.toFloat(), canvas.height.toFloat(), (alpha.coerceIn(0f, 1f) * 255).toInt())
        }
        if (useVertices) {
            var n = 0
            for (k in 0 until triangleCount) {
                val t = order[k]
                if (triangleDepth[t].isNaN()) continue
                drawIndices[n++] = triangles[t * 3]
                drawIndices[n++] = triangles[t * 3 + 1]
                drawIndices[n++] = triangles[t * 3 + 2]
            }
            canvas.drawVertices(
                Canvas.VertexMode.TRIANGLES, vertexCount * 2, screen, 0, null, 0, colors, 0,
                drawIndices, 0, visible * 3, vertexPaint,
            )
        } else {
            for (k in 0 until triangleCount) {
                val t = order[k]
                if (triangleDepth[t].isNaN()) continue
                val a = triangles[t * 3].toInt(); val b = triangles[t * 3 + 1].toInt(); val c = triangles[t * 3 + 2].toInt()
                fallbackPath.rewind()
                fallbackPath.moveTo(screen[a * 2], screen[a * 2 + 1])
                fallbackPath.lineTo(screen[b * 2], screen[b * 2 + 1])
                fallbackPath.lineTo(screen[c * 2], screen[c * 2 + 1])
                fallbackPath.close()
                fallbackPaint.color = colors[a]
                canvas.drawPath(fallbackPath, fallbackPaint)
            }
        }
        if (layered) canvas.restore()
    }

    /** Projects a head-frame point with the camera only (no head rotation), for the orbit lines. */
    fun projectFixed(
        x: Float, y: Float, z: Float,
        cameraYaw: Float, cameraPitch: Float,
        centerX: Float, centerY: Float, scale: Float,
        out: FloatArray, offset: Int,
    ) {
        val cy = cos(cameraYaw); val sy = sin(cameraYaw)
        val cp = cos(cameraPitch); val sp = sin(cameraPitch)
        val x1 = cy * x + sy * z
        val z1 = -sy * x + cy * z
        val y2 = cp * y - sp * z1
        val z2 = sp * y + cp * z1
        val perspective = CAMERA_DISTANCE / (CAMERA_DISTANCE + z2)
        out[offset] = centerX + x1 * perspective * scale
        out[offset + 1] = centerY - y2 * perspective * scale
        out[offset + 2] = z2
    }

    private fun composeMatrix(qx: Float, qy: Float, qz: Float, qw: Float, yaw: Float, pitch: Float) {
        val r00 = 1 - 2 * (qy * qy + qz * qz); val r01 = 2 * (qx * qy - qw * qz); val r02 = 2 * (qx * qz + qw * qy)
        val r10 = 2 * (qx * qy + qw * qz); val r11 = 1 - 2 * (qx * qx + qz * qz); val r12 = 2 * (qy * qz - qw * qx)
        val r20 = 2 * (qx * qz - qw * qy); val r21 = 2 * (qy * qz + qw * qx); val r22 = 1 - 2 * (qx * qx + qy * qy)
        val cy = cos(yaw); val sy = sin(yaw); val cp = cos(pitch); val sp = sin(pitch)
        // Camera = Rx(pitch) · Ry(yaw), applied after the head rotation.
        val c00 = cy; val c01 = 0f; val c02 = sy
        val c10 = sp * sy; val c11 = cp; val c12 = -sp * cy
        val c20 = -cp * sy; val c21 = sp; val c22 = cp * cy
        matrix[0] = c00 * r00 + c01 * r10 + c02 * r20
        matrix[1] = c00 * r01 + c01 * r11 + c02 * r21
        matrix[2] = c00 * r02 + c01 * r12 + c02 * r22
        matrix[3] = c10 * r00 + c11 * r10 + c12 * r20
        matrix[4] = c10 * r01 + c11 * r11 + c12 * r21
        matrix[5] = c10 * r02 + c11 * r12 + c12 * r22
        matrix[6] = c20 * r00 + c21 * r10 + c22 * r20
        matrix[7] = c20 * r01 + c21 * r11 + c22 * r21
        matrix[8] = c20 * r02 + c21 * r12 + c22 * r22
    }

    private fun shade(part: Byte, nx: Float, ny: Float, nz: Float, palette: HeadPalette, budPulse: Float): Int {
        val lambert = max(0f, nx * LIGHT_X + ny * LIGHT_Y + nz * LIGHT_Z)
        val facing = max(0f, -nz)
        val rim = (1f - facing).pow(3f) * RIM_STRENGTH
        return when (part) {
            PART_FEATURE -> mix(palette.feature, palette.shadow, 0.25f * (1f - lambert))
            PART_BUD -> mix(mix(palette.bud, palette.shadow, 0.35f * (1f - lambert)), palette.budGlow, budPulse * 0.6f)
            else -> mix(mix(palette.shadow, palette.light, AMBIENT + (1 - AMBIENT) * lambert), palette.rim, rim)
        }
    }

    private fun sortBackToFront() {
        for (i in 1 until triangleCount) {
            val item = order[i]
            val key = depthKey(item)
            var j = i - 1
            while (j >= 0 && depthKey(order[j]) < key) {
                order[j + 1] = order[j]
                j--
            }
            order[j + 1] = item
        }
    }

    /** Culled triangles sort last; farther (larger z) first. */
    private fun depthKey(t: Int): Float = triangleDepth[t].let { if (it.isNaN()) Float.NEGATIVE_INFINITY else it }

    private class MeshBuilder {
        private val positions = ArrayList<Float>()
        private val normals = ArrayList<Float>()
        private val parts = ArrayList<Byte>()
        private val triangles = ArrayList<Short>()

        fun ellipsoid(cx: Float, cy: Float, cz: Float, rx: Float, ry: Float, rz: Float, lon: Int, lat: Int, part: Byte) =
            surface(lon, lat, part) { ux, uy, uz, out ->
                out[0] = cx + rx * ux
                out[1] = cy + ry * uy
                out[2] = cz + rz * uz
            }

        /**
         * A closed latitude/longitude surface; [shape] maps a unit direction to a point. Normals come
         * from the faces and point away from the part's centre.
         */
        fun surface(lon: Int, lat: Int, part: Byte, shape: (Float, Float, Float, FloatArray) -> Unit) {
            val base = parts.size
            val point = FloatArray(3)
            for (i in 0..lat) {
                val phi = Math.PI * i / lat
                for (j in 0..lon) {
                    val theta = 2 * Math.PI * j / lon
                    shape((sin(phi) * cos(theta)).toFloat(), cos(phi).toFloat(), (sin(phi) * sin(theta)).toFloat(), point)
                    positions += point[0]; positions += point[1]; positions += point[2]
                    normals += 0f; normals += 0f; normals += 0f
                    parts += part
                }
            }
            val first = triangles.size
            for (i in 0 until lat) {
                for (j in 0 until lon) {
                    val a = base + i * (lon + 1) + j
                    val b = a + 1
                    val c = a + lon + 1
                    val d = c + 1
                    if (i != 0) { triangles += a.toShort(); triangles += c.toShort(); triangles += b.toShort() }
                    if (i != lat - 1) { triangles += b.toShort(); triangles += c.toShort(); triangles += d.toShort() }
                }
            }
            accumulateNormals(base, first)
        }

        private fun accumulateNormals(base: Int, firstTriangle: Int) {
            val count = parts.size - base
            var cx = 0f; var cy = 0f; var cz = 0f
            for (v in base until parts.size) {
                cx += positions[v * 3]; cy += positions[v * 3 + 1]; cz += positions[v * 3 + 2]
            }
            cx /= count; cy /= count; cz /= count
            for (t in firstTriangle until triangles.size step 3) {
                val a = triangles[t].toInt(); val b = triangles[t + 1].toInt(); val c = triangles[t + 2].toInt()
                val e1x = positions[b * 3] - positions[a * 3]
                val e1y = positions[b * 3 + 1] - positions[a * 3 + 1]
                val e1z = positions[b * 3 + 2] - positions[a * 3 + 2]
                val e2x = positions[c * 3] - positions[a * 3]
                val e2y = positions[c * 3 + 1] - positions[a * 3 + 1]
                val e2z = positions[c * 3 + 2] - positions[a * 3 + 2]
                val nx = e1y * e2z - e1z * e2y
                val ny = e1z * e2x - e1x * e2z
                val nz = e1x * e2y - e1y * e2x
                for (v in intArrayOf(a, b, c)) {
                    normals[v * 3] += nx; normals[v * 3 + 1] += ny; normals[v * 3 + 2] += nz
                }
            }
            for (v in base until parts.size) {
                var nx = normals[v * 3]; var ny = normals[v * 3 + 1]; var nz = normals[v * 3 + 2]
                val length = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-6f)
                nx /= length; ny /= length; nz /= length
                val outward = nx * (positions[v * 3] - cx) + ny * (positions[v * 3 + 1] - cy) + nz * (positions[v * 3 + 2] - cz)
                val sign = if (outward < 0f) -1f else 1f
                normals[v * 3] = nx * sign; normals[v * 3 + 1] = ny * sign; normals[v * 3 + 2] = nz * sign
            }
        }

        fun positions() = positions.toFloatArray()
        fun normals() = normals.toFloatArray()
        fun parts() = parts.toByteArray()
        fun triangles() = triangles.toShortArray()
    }

    companion object {
        const val CAMERA_DISTANCE = 6f
        private const val BACKFACE_LIMIT = 0.9f
        private const val AMBIENT = 0.18f
        private const val RIM_STRENGTH = 0.55f
        private const val LIGHT_X = -0.42f
        private const val LIGHT_Y = 0.62f
        private const val LIGHT_Z = -0.66f
        private const val PART_SKIN: Byte = 0
        private const val PART_FEATURE: Byte = 1
        private const val PART_BUD: Byte = 2
    }
}

internal fun mix(from: Int, to: Int, amount: Float): Int {
    val t = min(1f, max(0f, amount))
    val a = ((from ushr 24) and 0xFF) + ((((to ushr 24) and 0xFF) - ((from ushr 24) and 0xFF)) * t).toInt()
    val r = ((from ushr 16) and 0xFF) + ((((to ushr 16) and 0xFF) - ((from ushr 16) and 0xFF)) * t).toInt()
    val g = ((from ushr 8) and 0xFF) + ((((to ushr 8) and 0xFF) - ((from ushr 8) and 0xFF)) * t).toInt()
    val b = (from and 0xFF) + (((to and 0xFF) - (from and 0xFF)) * t).toInt()
    return (a shl 24) or (r shl 16) or (g shl 8) or b
}
