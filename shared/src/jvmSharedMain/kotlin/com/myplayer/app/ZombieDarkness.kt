package com.myplayer.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import kotlin.math.*

/** A single translucent layer, cut by each teammate's unobstructed field of view. */
internal class ArenaDarkness {
    private val layer = Paint()
    private val path = Path()
    private val landing = Brush.radialGradient(0f to Color.White, .68f to Color.White,
        1f to Color.Transparent, center = Offset.Zero, radius = 1.16f)
    private val beam = Brush.radialGradient(0f to Color.White, .62f to Color.White,
        1f to Color.Transparent, center = Offset.Zero, radius = 390f)
    private val near = Brush.radialGradient(0f to Color.White, .65f to Color.White,
        1f to Color.Transparent, center = Offset.Zero, radius = 100f)

    fun draw(scope: DrawScope, engine: ZombieShooterEngine, x: Float, y: Float, sx: Float, sy: Float) = with(scope) {
        val canvas = drawContext.canvas
        canvas.saveLayer(Rect(Offset.Zero, size), layer)
        try {
            drawRect(Color(0xDC02040B))
            if (engine.location == ZombieLocation.OUTPOST_7) {
                withTransform({
                    translate(x + 640f*sx, y + 430f*sy)
                    scale(210f*sx, 135f*sy, Offset.Zero)
                }) { drawCircle(landing, 1.16f, Offset.Zero, blendMode = BlendMode.DstOut) }
            }
            for (i in engine.players.indices) {
                val p = engine.players[i]
                if (!p.alive || p.downed) continue
                withTransform({
                    translate(x + p.x * sx, y + p.y * sy)
                    scale(sx, sy, Offset.Zero)
                }) {
                    for (pass in 0..1) {
                        val span = if (pass == 0) 2f * PI.toFloat() else PI.toFloat() / 3f
                        val radius = if (pass == 0) 100f else 390f
                        val steps = if (pass == 0) 80 else 64
                        path.reset()
                        path.moveTo(0f, 0f)
                        for (j in 0..steps) {
                            val angle = (if (pass == 0) 0f else p.angle) + span * (j.toFloat()/steps - .5f)
                            val dx = cos(angle)
                            val dy = sin(angle)
                            var end = radius
                            for (k in engine.mapLayout.obstacles.indices) {
                                val o = engine.mapLayout.obstacles[k]
                                if (!o.blocksBullets) continue
                                val ix = if (abs(dx) < 1e-6f) 1e6f else 1f/dx
                                val iy = if (abs(dy) < 1e-6f) 1e6f else 1f/dy
                                val a = (o.x - p.x)*ix
                                val b = a + o.w*ix
                                val c = (o.y - p.y)*iy
                                val d = c + o.h*iy
                                val entry = max(min(a,b), min(c,d))
                                if (entry >= 0f && entry <= min(max(a,b), max(c,d))) end = min(end, entry)
                            }
                            path.lineTo(dx*end, dy*end)
                        }
                        path.close()
                        drawPath(path, if (pass == 0) near else beam, blendMode = BlendMode.DstOut)
                    }
                }
            }
        } finally { canvas.restore() }
    }
}
