package com.tvtools.app.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.min

/**
 * The dock's Remote glyph: an upright remote body with a punched-out button hole and
 * two signal arcs opening out above it.
 *
 * Drawn as hand-built paths in a 24 x 24 unit viewport so it stays crisp at the dock's
 * 22-24 dp button size and still reads at the 20 dp compact size. The hole is a real
 * cutout (even-odd fill), so the button background shows through instead of a painted dot.
 */
@Composable
internal fun TellyRemoteIcon(
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    Canvas(modifier) {
        // Everything is expressed in 24ths of the shorter edge, so the glyph keeps the
        // same optical weight and internal spacing at every size the dock asks for.
        val u = min(size.width, size.height) / 24f
        if (u <= 0f) return@Canvas
        // Centre the 24u artboard if the caller's box is not square.
        val dx = (size.width - 24f * u) / 2f
        val dy = (size.height - 24f * u) / 2f

        val centerX = 12f * u
        val arcCenterY = 10f * u
        val arcStroke = Stroke(width = 2.25f * u, cap = StrokeCap.Round)

        translate(left = dx, top = dy) {
            // Two concentric arcs, opening downward toward the dock: in Compose's y-down
            // angle space the 200-340 sweep is the upper half. The outer arc spans ~12u.
            // Drawn before the body so its ends tuck under the body's top edge.
            drawArc(
                color = tint,
                startAngle = 200f,
                sweepAngle = 140f,
                useCenter = false,
                topLeft = Offset(centerX - 6.6f * u, arcCenterY - 6.6f * u),
                size = Size(13.2f * u, 13.2f * u),
                style = arcStroke,
            )
            drawArc(
                color = tint,
                startAngle = 200f,
                sweepAngle = 140f,
                useCenter = false,
                topLeft = Offset(centerX - 3.8f * u, arcCenterY - 3.8f * u),
                size = Size(7.6f * u, 7.6f * u),
                style = arcStroke,
            )

            // Body plus its hole as one even-odd path: the body is a 6u x 13u capsule with
            // fully round ends, and the smaller oval becomes a true hole in it.
            val body = Path().apply {
                fillType = PathFillType.EvenOdd
                addRoundRect(
                    RoundRect(
                        left = 9.2f * u,
                        top = 9.1f * u,
                        right = 14.8f * u,
                        bottom = 22.6f * u,
                        // Radius equals half the 5.6u width, so the ends are semicircles.
                        radiusX = 2.8f * u,
                        radiusY = 2.8f * u,
                    ),
                    Path.Direction.Clockwise,
                )
                addOval(
                    Rect(center = Offset(centerX, 13f * u), radius = 1.05f * u),
                    Path.Direction.Clockwise,
                )
            }
            drawPath(body, tint)
        }
    }
}
