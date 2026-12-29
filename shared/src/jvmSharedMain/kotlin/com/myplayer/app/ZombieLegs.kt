package com.myplayer.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.*

/** Sample actual world displacement after collision and network smoothing, independent of aim. */
internal class WalkingPose {
    private var x = Float.NaN
    private var y = 0f
    var heading = 0f
    var stride = 0f
    fun update(nx: Float, ny: Float, facing: Float, radius: Float) {
        val dx = nx-x
        val dy = ny-y
        val dist = hypot(dx, dy)
        if (!dist.isFinite() || dist > radius*3f) {
            heading = facing
            stride = .25f
        } else if (dist > .001f) {
            val turn = atan2(dy, dx) - heading
            heading += atan2(sin(turn), cos(turn)) * min(1f, dist/(radius*.38f))
            stride = (stride + dist/(radius*4.4f)) % 1f
        }
        x = nx
        y = ny
    }
}

internal fun DrawScope.drawWalkingLegs(g: WalkingPose, x: Float, y: Float, r: Float,
                                      trim: Color, undead: Boolean, opacity: Float) {
    val forward = Offset(cos(g.heading), sin(g.heading))
    val side = Offset(-forward.y, forward.x)
    val ink = Color(0xFF080B13).copy(alpha = opacity)
    val cloth = if (undead) trim.copy(alpha = opacity) else Color(0xFF485569)
    val center = Offset(x,y)
    for (i in 0..1) {
        val sign = if (i == 0) -1f else 1f
        val t = (g.stride + i*.5f) % 1f
        val swing = max(0f, 2f*t-1f)
        val step = if (t < .5f) 1.1f - 4.4f*t else -1.1f + 2.2f*swing*swing*(3f-2f*swing)
        val lift = 4f*swing*(1f-swing)
        val hip = center + side*(sign*r*.36f)
        val ankle = center + side*(sign*r*(.61f+lift*.12f)) +
            forward*(r*(step - .28f - if (undead && i == 1) .18f else 0f))
        val knee = (hip + ankle)*.5f + forward*(r*(.24f+.35f*lift)) + side*(sign*r*.15f)
        val toe = ankle + forward*(r*.43f) + side*(sign*r*.09f)
        drawLine(ink, hip, knee, r*.52f, StrokeCap.Round)
        drawLine(ink, knee, ankle, r*.44f, StrokeCap.Round)
        drawLine(cloth, hip, knee, r*.37f, StrokeCap.Round)
        drawLine(cloth, knee, ankle, r*.28f, StrokeCap.Round)
        drawLine(ink, ankle, toe, r*.42f, StrokeCap.Round)
        drawLine(cloth, ankle, toe, r*.22f, StrokeCap.Round)
        drawCircle(trim.copy(alpha = opacity), r*.11f, knee)
    }
}
