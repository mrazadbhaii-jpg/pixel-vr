package com.pixelnest.pixelvr

import kotlin.math.cos
import kotlin.math.sin

/** Code-built 3D room: interleaved position(3) + color(3) vertices, 1 unit = 1 metre. */
object RoomMesh {

    private val data = ArrayList<Float>(8192)

    private fun v(x: Float, y: Float, z: Float, c: FloatArray, shade: Float) {
        data.add(x); data.add(y); data.add(z)
        data.add((c[0] * shade).coerceIn(0f, 1f))
        data.add((c[1] * shade).coerceIn(0f, 1f))
        data.add((c[2] * shade).coerceIn(0f, 1f))
    }

    private fun quad(
        ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float,
        cx: Float, cy: Float, cz: Float, dx: Float, dy: Float, dz: Float,
        c: FloatArray, shade: Float = 1f
    ) {
        v(ax, ay, az, c, shade); v(bx, by, bz, c, shade); v(cx, cy, cz, c, shade)
        v(ax, ay, az, c, shade); v(cx, cy, cz, c, shade); v(dx, dy, dz, c, shade)
    }

    private fun tri(
        ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float,
        cx: Float, cy: Float, cz: Float, c: FloatArray, shade: Float = 1f
    ) {
        v(ax, ay, az, c, shade); v(bx, by, bz, c, shade); v(cx, cy, cz, c, shade)
    }

    /** Axis-aligned box from min to max corner, face shading baked in. */
    private fun box(x1: Float, y1: Float, z1: Float, x2: Float, y2: Float, z2: Float, c: FloatArray) {
        // top / bottom
        quad(x1, y2, z2, x2, y2, z2, x2, y2, z1, x1, y2, z1, c, 1.08f)
        quad(x1, y1, z1, x2, y1, z1, x2, y1, z2, x1, y1, z2, c, 0.55f)
        // front (-z) / back (+z)
        quad(x1, y1, z1, x2, y1, z1, x2, y2, z1, x1, y2, z1, c, 0.92f)
        quad(x2, y1, z2, x1, y1, z2, x1, y2, z2, x2, y2, z2, c, 0.78f)
        // left (-x) / right (+x)
        quad(x1, y1, z2, x1, y1, z1, x1, y2, z1, x1, y2, z2, c, 0.84f)
        quad(x2, y1, z1, x2, y1, z2, x2, y2, z2, x2, y2, z1, c, 0.98f)
    }

    private fun cylinder(cx: Float, y1: Float, cz: Float, r: Float, y2: Float, c: FloatArray, seg: Int = 14) {
        for (i in 0 until seg) {
            val a1 = (i.toFloat() / seg) * 6.28318f
            val a2 = ((i + 1).toFloat() / seg) * 6.28318f
            val shade = 0.75f + 0.3f * (0.5f + 0.5f * cos(a1))
            quad(
                cx + r * cos(a1), y1, cz + r * sin(a1),
                cx + r * cos(a2), y1, cz + r * sin(a2),
                cx + r * cos(a2), y2, cz + r * sin(a2),
                cx + r * cos(a1), y2, cz + r * sin(a1), c, shade
            )
            tri(cx, y2, cz, cx + r * cos(a1), y2, cz + r * sin(a1),
                cx + r * cos(a2), y2, cz + r * sin(a2), c, 1.05f)
        }
    }

    private fun disc(cx: Float, cy: Float, cz: Float, r: Float, c: FloatArray, seg: Int = 24) {
        for (i in 0 until seg) {
            val a1 = (i.toFloat() / seg) * 6.28318f
            val a2 = ((i + 1).toFloat() / seg) * 6.28318f
            tri(cx, cy, cz, cx + r * cos(a1), cy + r * sin(a1), cz,
                cx + r * cos(a2), cy + r * sin(a2), cz, c)
        }
    }

    private fun rgb(r: Int, g: Int, b: Int) = floatArrayOf(r / 255f, g / 255f, b / 255f)

    fun build(): FloatArray {
        data.clear()
        val wall = rgb(232, 222, 205)
        val wallSide = rgb(222, 210, 190)
        val ceiling = rgb(245, 242, 236)
        val woodDark = rgb(96, 64, 42)
        val woodMid = rgb(140, 98, 62)

        // ---- floor: wood planks ----
        var px = -4f
        var i = 0
        while (px < 4f) {
            val c = if (i % 2 == 0) rgb(168, 124, 82) else rgb(152, 110, 70)
            quad(px, 0f, 4f, px + 0.5f, 0f, 4f, px + 0.5f, 0f, -5f, px, 0f, -5f, c)
            px += 0.5f; i++
        }
        // rug
        box(-1.7f, 0.005f, -3.1f, 1.7f, 0.03f, -0.4f, rgb(38, 84, 96))
        box(-1.5f, 0.03f, -2.9f, 1.5f, 0.045f, -0.6f, rgb(52, 110, 122))

        // ---- ceiling + beams ----
        quad(-4f, 3.4f, -5f, 4f, 3.4f, -5f, 4f, 3.4f, 4f, -4f, 3.4f, 4f, ceiling, 0.92f)
        for (bz in floatArrayOf(-3.6f, -1.2f, 1.2f, 3.4f))
            box(-4f, 3.22f, bz - 0.09f, 4f, 3.4f, bz + 0.09f, woodDark)

        // ---- front wall (z=-5) around a big window ----
        box(-4f, 0f, -5.15f, -2.6f, 3.4f, -5f, wall)
        box(2.6f, 0f, -5.15f, 4f, 3.4f, -5f, wall)
        box(-2.6f, 0f, -5.15f, 2.6f, 0.7f, -5f, wall)
        box(-2.6f, 2.9f, -5.15f, 2.6f, 3.4f, -5f, wall)
        // window frame + mullions
        box(-2.66f, 0.64f, -5.06f, 2.66f, 0.72f, -4.96f, woodDark)
        box(-2.66f, 2.86f, -5.06f, 2.66f, 2.94f, -4.96f, woodDark)
        box(-2.66f, 0.64f, -5.06f, -2.56f, 2.94f, -4.96f, woodDark)
        box(2.56f, 0.64f, -5.06f, 2.66f, 2.94f, -4.96f, woodDark)
        for (mx in floatArrayOf(-1.3f, 0f, 1.3f))
            box(mx - 0.035f, 0.7f, -5.04f, mx + 0.035f, 2.9f, -4.98f, woodDark)
        box(-2.6f, 1.76f, -5.04f, 2.6f, 1.83f, -4.98f, woodDark)

        // ---- outside the window: sky bands, sun, hills, ground ----
        quad(-9f, 2.2f, -9f, 9f, 2.2f, -9f, 9f, 6f, -9f, -9f, 6f, -9f, rgb(86, 150, 214))
        quad(-9f, 1.1f, -9f, 9f, 1.1f, -9f, 9f, 2.2f, -9f, -9f, 2.2f, -9f, rgb(150, 196, 232))
        quad(-9f, 0f, -9f, 9f, 0f, -9f, 9f, 1.1f, -9f, -9f, 1.1f, -9f, rgb(214, 230, 238))
        disc(2.4f, 3.1f, -8.8f, 0.55f, rgb(255, 214, 110))
        disc(2.4f, 3.1f, -8.85f, 0.8f, rgb(255, 232, 170))
        tri(-9f, 0f, -8.5f, -2f, 2.0f, -8.5f, 3f, 0f, -8.5f, rgb(84, 128, 96))
        tri(-1f, 0f, -8.2f, 3.4f, 1.7f, -8.2f, 9f, 0f, -8.2f, rgb(66, 112, 82))
        quad(-9f, -0.02f, -5.1f, 9f, -0.02f, -5.1f, 9f, -0.02f, -9f, -9f, -0.02f, -9f, rgb(110, 160, 104))

        // ---- side + back walls ----
        quad(-4f, 0f, 4f, -4f, 0f, -5f, -4f, 3.4f, -5f, -4f, 3.4f, 4f, wallSide)
        quad(4f, 0f, -5f, 4f, 0f, 4f, 4f, 3.4f, 4f, 4f, 3.4f, -5f, wallSide)
        quad(4f, 0f, 4f, -4f, 0f, 4f, -4f, 3.4f, 4f, 4f, 3.4f, 4f, wall)
        // skirting
        box(-4f, 0f, -5f, -3.92f, 0.14f, 4f, woodDark)
        box(3.92f, 0f, -5f, 4f, 0.14f, 4f, woodDark)
        box(-4f, 0f, 3.92f, 4f, 0.14f, 4f, woodDark)

        // back door + art (seen when turning around)
        box(-0.55f, 0f, 3.9f, 0.55f, 2.25f, 3.98f, woodMid)
        box(-0.45f, 0.12f, 3.86f, 0.45f, 1.0f, 3.9f, woodDark)
        box(-0.45f, 1.2f, 3.86f, 0.45f, 2.1f, 3.9f, woodDark)
        disc(0.42f, 1.05f, 3.84f, 0.045f, rgb(210, 170, 80))
        box(1.6f, 1.3f, 3.9f, 2.9f, 2.3f, 3.97f, woodDark)
        quad(1.7f, 1.4f, 3.89f, 2.8f, 1.4f, 3.89f, 2.8f, 2.2f, 3.89f, 1.7f, 2.2f, 3.89f, rgb(64, 120, 140))
        disc(2.45f, 1.95f, 3.88f, 0.16f, rgb(255, 196, 92))
        tri(1.7f, 1.4f, 3.88f, 2.15f, 1.85f, 3.88f, 2.8f, 1.4f, 3.88f, rgb(44, 92, 70))

        // ---- sofas left / right facing each other ----
        sofa(-3.55f, -2.9f, rgb(36, 96, 110), rgb(52, 128, 144))
        sofa(2.55f, -2.9f, rgb(168, 84, 56), rgb(196, 108, 72))

        // ---- coffee table + books + mug ----
        box(-0.85f, 0.4f, -2.45f, 0.85f, 0.47f, -1.45f, woodMid)
        for (lx in floatArrayOf(-0.75f, 0.65f)) for (lz in floatArrayOf(-2.35f, -1.65f))
            box(lx, 0f, lz, lx + 0.09f, 0.4f, lz + 0.09f, woodDark)
        box(-0.5f, 0.47f, -2.2f, -0.12f, 0.52f, -1.9f, rgb(178, 52, 52))
        box(-0.46f, 0.52f, -2.16f, -0.16f, 0.565f, -1.94f, rgb(48, 92, 160))
        cylinder(0.42f, 0.47f, -2.0f, 0.055f, 0.58f, rgb(240, 238, 232))

        // ---- bookshelf on left wall ----
        box(-3.95f, 0f, 0.6f, -3.6f, 2.2f, 2.4f, woodDark)
        val bookCols = arrayOf(rgb(178, 52, 52), rgb(48, 92, 160), rgb(52, 140, 84),
            rgb(220, 160, 52), rgb(120, 72, 160), rgb(230, 230, 224))
        for (shelf in 0 until 4) {
            val sy = 0.25f + shelf * 0.5f
            box(-3.93f, sy - 0.04f, 0.66f, -3.58f, sy, 2.34f, woodMid)
            var bz = 0.72f; var bi = shelf
            while (bz < 2.2f) {
                val bw = 0.06f + ((bi * 37) % 5) * 0.015f
                box(-3.88f, sy, bz, -3.64f, sy + 0.34f, bz + bw, bookCols[bi % bookCols.size])
                bz += bw + 0.02f; bi++
            }
        }

        // ---- fireplace right wall ----
        box(3.55f, 0f, 0.7f, 4f, 1.25f, 2.3f, rgb(150, 96, 78))
        box(3.5f, 0.18f, 1.05f, 3.62f, 0.85f, 1.95f, rgb(30, 24, 22))
        box(3.44f, 1.25f, 0.6f, 4f, 1.34f, 2.4f, woodDark)
        tri(3.52f, 0.22f, 1.5f, 3.52f, 0.78f, 1.28f, 3.52f, 0.78f, 1.72f, rgb(255, 140, 40))
        tri(3.5f, 0.22f, 1.5f, 3.5f, 0.62f, 1.36f, 3.5f, 0.62f, 1.64f, rgb(255, 206, 84))

        // ---- plants in front corners ----
        plant(-3.35f, -4.35f)
        plant(3.35f, -4.35f)
        plant(-3.4f, 3.3f)

        // ---- floor lamp back-right ----
        cylinder(3.35f, 0f, 3.35f, 0.16f, 0.05f, woodDark)
        cylinder(3.35f, 0.05f, 3.35f, 0.025f, 1.55f, rgb(70, 70, 76))
        cylinder(3.35f, 1.5f, 3.35f, 0.24f, 1.85f, rgb(246, 214, 150))

        // ---- pendant lights ----
        for (pz in floatArrayOf(-2.4f, 0.4f)) {
            cylinder(0f, 2.75f, pz, 0.015f, 3.4f, rgb(60, 60, 66))
            cylinder(0f, 2.5f, pz, 0.26f, 2.78f, rgb(40, 46, 58))
            disc(0f, 2.49f, pz, 0.2f, rgb(255, 226, 160))
        }

        return data.toFloatArray()
    }

    /** Sofa occupying x..x+1.0, z..z+2.2, seat facing room centre. */
    private fun sofa(x: Float, z: Float, base: FloatArray, cushion: FloatArray) {
        val leftSide = x < 0
        box(x, 0.18f, z, x + 1.0f, 0.52f, z + 2.2f, base)                    // seat base
        if (leftSide) box(x, 0.18f, z, x + 0.24f, 1.02f, z + 2.2f, base)    // back (wall side)
        else box(x + 0.76f, 0.18f, z, x + 1.0f, 1.02f, z + 2.2f, base)
        box(x, 0.18f, z, x + 1.0f, 0.78f, z + 0.24f, base)                   // arms
        box(x, 0.18f, z + 1.96f, x + 1.0f, 0.78f, z + 2.2f, base)
        val cx1 = if (leftSide) x + 0.28f else x + 0.06f
        val cx2 = if (leftSide) x + 0.94f else x + 0.72f
        box(cx1, 0.52f, z + 0.3f, cx2, 0.64f, z + 1.06f, cushion)           // cushions
        box(cx1, 0.52f, z + 1.14f, cx2, 0.64f, z + 1.9f, cushion)
        for (lx in floatArrayOf(x + 0.08f, x + 0.82f)) for (lz in floatArrayOf(z + 0.08f, z + 2.02f))
            box(lx, 0f, lz, lx + 0.09f, 0.18f, lz + 0.09f, rgb(60, 42, 30))
    }

    private fun plant(x: Float, z: Float) {
        cylinder(x, 0f, z, 0.24f, 0.42f, rgb(168, 92, 60))
        cylinder(x, 0.42f, z, 0.035f, 0.95f, rgb(84, 62, 40))
        val leaf = rgb(46, 128, 70)
        val leaf2 = rgb(64, 156, 86)
        for (i in 0 until 8) {
            val a = i * 0.785f
            val tx = x + 0.42f * cos(a); val tz = z + 0.42f * sin(a)
            tri(x, 0.9f, z, tx, 1.35f + (i % 3) * 0.14f, tz,
                x + 0.18f * cos(a + 0.5f), 1.0f, z + 0.18f * sin(a + 0.5f),
                if (i % 2 == 0) leaf else leaf2)
        }
    }
}
