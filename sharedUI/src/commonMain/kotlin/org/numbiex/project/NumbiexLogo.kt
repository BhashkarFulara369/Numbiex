package org.numbiex.project

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.numbiex.project.theme.NumbiexColors

/*
 * Reference coordinates are pixels from the supplied 1024 x 1024 sketch.
 * The transform below enlarges the drawn mark while retaining the original proportions.
 * Keep each visual component in its own list so its shape and timing are easy to edit.
 */
private const val MARK_WIDTH = 900f
private const val MARK_HEIGHT = 730f
internal const val LOGO_REVEAL_SECONDS = 1.8f
private const val WORDMARK_STARTS_AT = 1.43f
private const val REFERENCE_SCALE = 1.30f
private const val REFERENCE_OFFSET_X = -210f
private const val REFERENCE_OFFSET_Y = -225f

private val SketchInk = NumbiexColors.Ink
internal val LogoInk = Color(0xFFF3F0E7)

private data class ArcComponent(
    val bounds: Rect,
    val startAngle: Float,
    val sweepAngle: Float,
)

private data class DrawComponent(
    val path: Path,
    val appearsAt: Float,
    val completesAt: Float,
    val strokeWidth: Float = 2.8f,
    val arc: ArcComponent? = null,
    val filled: Boolean = false,
)

/** Draws the geometric symbol and then reveals a typeset NUMBIEX wordmark. */
@Composable
fun NumbiexLogo(
    modifier: Modifier = Modifier,
    elapsedSeconds: Float = LOGO_REVEAL_SECONDS,
    ink: Color = SketchInk,
) {
    val time = elapsedSeconds.coerceIn(0f, LOGO_REVEAL_SECONDS)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(MARK_WIDTH / MARK_HEIGHT)) {
            val scaleToCanvas = minOf(size.width / MARK_WIDTH, size.height / MARK_HEIGHT)
            val horizontalInset = (size.width - MARK_WIDTH * scaleToCanvas) / 2f
            val verticalInset = (size.height - MARK_HEIGHT * scaleToCanvas) / 2f
            val measure = PathMeasure()

            scale(scaleToCanvas, pivot = Offset.Zero) {
                translate(horizontalInset / scaleToCanvas, verticalInset / scaleToCanvas) {
                    scale(REFERENCE_SCALE, pivot = Offset.Zero) {
                        translate(REFERENCE_OFFSET_X / REFERENCE_SCALE, REFERENCE_OFFSET_Y / REFERENCE_SCALE) {
                            orderedComponents.forEach { component ->
                                if (time < component.appearsAt) return@forEach
                                val portion =
                                    (
                                        (time - component.appearsAt) /
                                            (component.completesAt - component.appearsAt)
                                    ).coerceIn(0f, 1f)
                                if (portion <= 0f) return@forEach

                                val visible =
                                    component.arc?.let { arc ->
                                        if (portion >= 1f) {
                                            // Use a closed oval for the finished mark so construction circles remain crisp and visible.
                                            component.path
                                        } else {
                                            Path().apply {
                                                arcTo(arc.bounds, arc.startAngle, arc.sweepAngle * portion, forceMoveTo = true)
                                            }
                                        }
                                    } ?: run {
                                        measure.setPath(component.path, false)
                                        if (component.filled) {
                                            if (portion < 1f) return@forEach
                                            component.path
                                        } else {
                                            Path().also { partial ->
                                                measure.getSegment(0f, measure.length * portion, partial, startWithMoveTo = true)
                                            }
                                        }
                                    }
                                drawPath(
                                    visible,
                                    ink,
                                    style =
                                        if (component.filled) {
                                            androidx.compose.ui.graphics.drawscope.Fill
                                        } else {
                                            Stroke(component.strokeWidth)
                                        },
                                )
                            }
                        }
                    }
                }
            }
        }

        val letteringProgress =
            ((time - WORDMARK_STARTS_AT) / (LOGO_REVEAL_SECONDS - WORDMARK_STARTS_AT))
                .coerceIn(0f, 1f)
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .clipToBounds()
                .drawWithContent {
                    clipRect(right = size.width * letteringProgress) { this@drawWithContent.drawContent() }
                },
            contentAlignment = Alignment.Center,
        ) {
            val wordmarkSize = minOf(34f, maxWidth.value * .095f).sp
            Text(
                text = "NUMBIEX",
                color = ink,
                fontFamily = FontFamily.SansSerif,
                fontWeight = FontWeight.Light,
                fontSize = wordmarkSize,
                letterSpacing = minOf(5f, wordmarkSize.value * .12f).sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}

/** The animation order: point, straight construction, arcs, face, curl, then the 9. */
private val orderedComponents: List<DrawComponent> =
    point() + triangleAndGuides() + constructionCircles() + catFace() + curlAndNine()

private fun point() =
    listOf(
        filled(0f, .04f) { addOval(Rect(301f, 393f, 307f, 399f)) },
    )

/** Outer triangle, cat ears, and diagonal construction lines from the pencil sketch. */
private fun triangleAndGuides() =
    listOf(
        stroked(.03f, .22f) {
            moveTo(392f, 405f)
            lineTo(270f, 225f)
        },
        stroked(.06f, .26f) {
            moveTo(392f, 405f)
            lineTo(510f, 219f)
        },
        stroked(.09f, .33f) {
            moveTo(392f, 405f)
            lineTo(748f, 585f)
        },
        stroked(.15f, .39f, 3.2f) {
            moveTo(510f, 219f)
            lineTo(267f, 585f)
            lineTo(748f, 585f)
            close()
        },
        stroked(.18f, .42f) {
            moveTo(270f, 225f)
            lineTo(270f, 425f)
        },
        stroked(.20f, .44f) {
            moveTo(270f, 225f)
            lineTo(350f, 330f)
            lineTo(510f, 219f)
        },
        stroked(.23f, .46f) {
            moveTo(510f, 219f)
            lineTo(512f, 420f)
            lineTo(748f, 585f)
        },
        stroked(.25f, .47f) {
            moveTo(300f, 414f)
            lineTo(480f, 414f)
        },
        stroked(.27f, .49f) {
            moveTo(390f, 290f)
            lineTo(390f, 520f)
        },
        stroked(.31f, .53f) {
            moveTo(350f, 330f)
            lineTo(430f, 455f)
            lineTo(510f, 330f)
        },
    )

/** These circles are the actual visual vocabulary of the mark; angles reveal evenly. */
private fun constructionCircles() =
    listOf(
        circle(391f, 406f, 120f, .23f, .61f, 3.2f),
        circle(391f, 335f, 40f, .31f, .48f),
        circle(319f, 424f, 43f, .37f, .54f),
        circle(464f, 424f, 43f, .42f, .59f),
        circle(391f, 486f, 35f, .47f, .64f),
    )

/** The two dark sketch eyes become light ink on the black splash, followed by nose and mouth. */
private fun catFace() =
    listOf(
        filled(.78f, .87f) {
            moveTo(322f, 380f)
            cubicTo(330f, 365f, 342f, 376f, 361f, 392f)
            cubicTo(373f, 404f, 364f, 418f, 351f, 417f)
            cubicTo(335f, 415f, 326f, 400f, 322f, 380f)
            close()
        },
        filled(.80f, .89f) {
            moveTo(433f, 392f)
            cubicTo(451f, 372f, 464f, 365f, 476f, 380f)
            cubicTo(472f, 403f, 459f, 416f, 443f, 417f)
            cubicTo(430f, 418f, 421f, 404f, 433f, 392f)
            close()
        },
        filled(.85f, .94f) {
            moveTo(369f, 445f)
            lineTo(415f, 445f)
            lineTo(392f, 475f)
            close()
        },
        stroked(.88f, .98f) {
            moveTo(369f, 475f)
            quadraticTo(380f, 487f, 392f, 475f)
            quadraticTo(404f, 487f, 415f, 475f)
        },
        stroked(.91f, 1.02f) {
            moveTo(380f, 487f)
            cubicTo(384f, 510f, 401f, 510f, 404f, 487f)
        },
    )

/** The looping lower curl and oversized 9 sit beside and partly over the cat. */
private fun curlAndNine() =
    listOf(
        stroked(1.00f, 1.23f, 4.8f) {
            moveTo(472f, 477f)
            cubicTo(483f, 451f, 510f, 454f, 521f, 477f)
            cubicTo(534f, 503f, 513f, 525f, 492f, 513f)
            cubicTo(474f, 503f, 483f, 482f, 499f, 482f)
            cubicTo(523f, 482f, 542f, 503f, 565f, 526f)
            cubicTo(585f, 546f, 566f, 572f, 541f, 578f)
            cubicTo(510f, 588f, 477f, 568f, 472f, 540f)
            cubicTo(468f, 517f, 480f, 495f, 500f, 478f)
        },
        // Outer oval of the 9: traced with a bold, single, uninterrupted curve.
        stroked(1.12f, 1.43f, 10f) {
            moveTo(631f, 464f)
            cubicTo(588f, 448f, 562f, 412f, 558f, 370f)
            cubicTo(551f, 313f, 575f, 272f, 617f, 249f)
            cubicTo(657f, 228f, 699f, 238f, 721f, 271f)
            cubicTo(748f, 312f, 744f, 379f, 721f, 422f)
            cubicTo(702f, 459f, 663f, 476f, 631f, 464f)
        },
        // Inner counter gives the loop the same open, hand-drawn 9 silhouette as the reference.
        stroked(1.16f, 1.42f, 8f) {
            moveTo(619f, 444f)
            cubicTo(616f, 399f, 615f, 344f, 621f, 302f)
            cubicTo(626f, 268f, 653f, 250f, 677f, 263f)
            cubicTo(704f, 278f, 711f, 324f, 704f, 366f)
            cubicTo(697f, 407f, 673f, 438f, 641f, 447f)
        },
        // Long return stroke finishes the 9 at the triangle's lower edge.
        stroked(1.24f, 1.49f, 11f) {
            moveTo(716f, 408f)
            cubicTo(701f, 470f, 680f, 521f, 643f, 554f)
            cubicTo(611f, 582f, 572f, 585f, 542f, 584f)
        },
    )

private fun stroked(
    from: Float,
    until: Float,
    width: Float = 2.8f,
    shape: Path.() -> Unit,
) = DrawComponent(Path().apply(shape), from, until, width)

private fun filled(
    from: Float,
    until: Float,
    shape: Path.() -> Unit,
) = DrawComponent(Path().apply(shape), from, until, filled = true)

private fun circle(
    cx: Float,
    cy: Float,
    radius: Float,
    from: Float,
    until: Float,
    width: Float = 2.8f,
) = DrawComponent(
    path = Path().apply { addOval(Rect(cx - radius, cy - radius, cx + radius, cy + radius)) },
    appearsAt = from,
    completesAt = until,
    strokeWidth = width,
    arc = ArcComponent(Rect(cx - radius, cy - radius, cx + radius, cy + radius), -90f, 360f),
)
