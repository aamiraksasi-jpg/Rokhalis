package com.example.ui.components.renderers

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import kotlin.math.cos
import kotlin.math.sin

/**
 * Lighting palette helper for consistent northwest golden sunlight
 * and cool atmospheric indigo shadows across the 3D isometric world.
 */
object Light3D {
    const val SHADOW_DX = 0.42f
    const val SHADOW_DY = 0.22f

    fun sunlit(color: Color, amount: Float = 0.24f): Color =
        lerp(color, Color(0xFFFFF3D2), amount.coerceIn(0f, 1f))

    fun shaded(color: Color, amount: Float = 0.36f): Color =
        lerp(color, Color(0xFF1A1F33), amount.coerceIn(0f, 1f))

    fun crevice(color: Color, amount: Float = 0.54f): Color =
        lerp(color, Color(0xFF10111A), amount.coerceIn(0f, 1f))
}

/**
 * True 2:1 Isometric 3D world-to-screen projector with exact inverse for taps & pans.
 * - +wx goes down-right (SE)
 * - +wy goes down-left  (SW)
 * - +wz goes straight up (vertical 3D elevation)
 */
class IsoProjector(
    val centerX: Float,
    val centerY: Float,
    val screenCenterX: Float,
    val screenCenterY: Float,
    val tilePx: Float
) {
    val halfW: Float = tilePx * 0.72f
    val halfH: Float = tilePx * 0.36f
    val elevScale: Float = tilePx * 0.76f

    fun project(wx: Float, wy: Float, wz: Float = 0f): Offset {
        val dx = wx - centerX
        val dy = wy - centerY
        return Offset(
            x = screenCenterX + (dx - dy) * halfW,
            y = screenCenterY + (dx + dy) * halfH - wz * elevScale
        )
    }

    fun unproject(sx: Float, sy: Float): Pair<Float, Float> {
        val px = (sx - screenCenterX) / halfW
        val py = (sy - screenCenterY) / halfH
        val dx = 0.5f * (py + px)
        val dy = 0.5f * (py - px)
        return (centerX + dx) to (centerY + dy)
    }

    fun screenPanToWorldDelta(panX: Float, panY: Float): Pair<Float, Float> {
        val px = -panX / halfW
        val py = -panY / halfH
        return (0.5f * (py + px)) to (0.5f * (py - px))
    }
}

/**
 * Draws a filled isometric diamond/quad on the world plane at height [z].
 */
fun DrawScope.drawIsoQuad(
    iso: IsoProjector,
    x0: Float,
    y0: Float,
    x1: Float,
    y1: Float,
    z: Float,
    color: Color,
    strokeColor: Color? = null,
    strokeWidth: Float = 1.0f,
    expandPx: Float = 0f
) {
    val n = iso.project(x0, y0, z)
    val e = iso.project(x1, y0, z)
    val s = iso.project(x1, y1, z)
    val w = iso.project(x0, y1, z)
    val path = Path().apply {
        moveTo(n.x, n.y - expandPx)
        lineTo(e.x + expandPx * 1.4f, e.y)
        lineTo(s.x, s.y + expandPx)
        lineTo(w.x - expandPx * 1.4f, w.y)
        close()
    }
    drawPath(path, color = color)
    if (strokeColor != null) {
        drawPath(path, color = strokeColor, style = Stroke(strokeWidth))
    }
}

/**
 * Draws a true 3D isometric ground cast shadow shifted SE in world space.
 */
fun DrawScope.drawIsoCastShadow(
    iso: IsoProjector,
    x0: Float,
    y0: Float,
    x1: Float,
    y1: Float,
    heightZ: Float,
    baseZ: Float = 0f,
    alpha: Float = 0.34f
) {
    val shiftX = heightZ * 0.56f
    val shiftY = -heightZ * 0.14f
    val p0 = iso.project(x0 + shiftX, y0 + shiftY, baseZ)
    val p1 = iso.project(x1 + shiftX, y0 + shiftY, baseZ)
    val p2 = iso.project(x1 + shiftX, y1 + shiftY, baseZ)
    val p3 = iso.project(x0 + shiftX, y1 + shiftY, baseZ)
    val path = Path().apply {
        moveTo(p0.x, p0.y)
        lineTo(p1.x, p1.y)
        lineTo(p2.x, p2.y)
        lineTo(p3.x, p3.y)
        close()
    }
    drawPath(path, color = Color(0xFF0A0D18).copy(alpha = alpha))
}

/**
 * Draws a true 3D isometric box prism aligned to the rotated diamond world grid!
 * Visible faces:
 * - Left-Front (SW) face: sunlit NW-to-SW warm gradient
 * - Right-Front (SE) face: deeply shaded cool slate gradient
 * - Top cap face: brightest sunlit horizontal plane
 * Sharp front vertical corner clearly separates light from shadow for instant 3D readability.
 */
fun DrawScope.drawIsoBox3D(
    iso: IsoProjector,
    x0: Float,
    y0: Float,
    x1: Float,
    y1: Float,
    baseZ: Float,
    heightZ: Float,
    baseColor: Color,
    topColor: Color = Light3D.sunlit(baseColor, 0.28f),
    outline: Color = Color(0xFF1A1410),
    alpha: Float = 1f,
    drawShadow: Boolean = true,
    strokeWidth: Float = 1.15f,
    masonryCourses: Int = 0
) {
    val topZ = baseZ + heightZ

    if (drawShadow && heightZ > 0.08f) {
        drawIsoCastShadow(iso, x0, y0, x1, y1, heightZ, baseZ, alpha = 0.28f * alpha)
    }

    val bE = iso.project(x1, y0, baseZ)
    val bS = iso.project(x1, y1, baseZ)
    val bW = iso.project(x0, y1, baseZ)

    val tN = iso.project(x0, y0, topZ)
    val tE = iso.project(x1, y0, topZ)
    val tS = iso.project(x1, y1, topZ)
    val tW = iso.project(x0, y1, topZ)

    // Left-Front face (y = y1): faces bottom-left (WARM LIT)
    val leftFace = Path().apply {
        moveTo(tW.x, tW.y)
        lineTo(tS.x, tS.y)
        lineTo(bS.x, bS.y)
        lineTo(bW.x, bW.y)
        close()
    }
    drawPath(
        leftFace,
        brush = Brush.verticalGradient(
            colors = listOf(
                Light3D.sunlit(baseColor, 0.16f).copy(alpha = alpha),
                Light3D.shaded(baseColor, 0.10f).copy(alpha = alpha)
            ),
            startY = tW.y,
            endY = bS.y
        )
    )

    // Right-Front face (x = x1): faces bottom-right (DEEP SHADOW)
    val rightFace = Path().apply {
        moveTo(tS.x, tS.y)
        lineTo(tE.x, tE.y)
        lineTo(bE.x, bE.y)
        lineTo(bS.x, bS.y)
        close()
    }
    drawPath(
        rightFace,
        brush = Brush.verticalGradient(
            colors = listOf(
                Light3D.shaded(baseColor, 0.34f).copy(alpha = alpha),
                Light3D.crevice(baseColor, 0.50f).copy(alpha = alpha)
            ),
            startY = tE.y,
            endY = bS.y
        )
    )

    // Optional perspective-aligned stone masonry courses
    if (masonryCourses > 0) {
        val mCol = outline.copy(alpha = 0.24f * alpha)
        for (i in 1 until masonryCourses) {
            val f = i.toFloat() / masonryCourses
            val zLine = baseZ + heightZ * f
            val pW = iso.project(x0, y1, zLine)
            val pS = iso.project(x1, y1, zLine)
            val pE = iso.project(x1, y0, zLine)
            drawLine(mCol, pW, pS, strokeWidth = 0.85f)
            drawLine(mCol, pS, pE, strokeWidth = 0.85f)
        }
    }

    // Top horizontal cap face (BRIGHTEST SUNLIT)
    val topFace = Path().apply {
        moveTo(tN.x, tN.y)
        lineTo(tE.x, tE.y)
        lineTo(tS.x, tS.y)
        lineTo(tW.x, tW.y)
        close()
    }
    drawPath(
        topFace,
        brush = Brush.linearGradient(
            colors = listOf(
                Light3D.sunlit(topColor, 0.22f).copy(alpha = alpha),
                topColor.copy(alpha = alpha)
            ),
            start = tN,
            end = tS
        )
    )

    // Sunlit bevel edge along front corner & NW top edge
    drawLine(Color(0xFFFFF5D8).copy(alpha = 0.38f * alpha), tW, tS, strokeWidth = 1.25f)
    drawLine(Color(0xFFFFF5D8).copy(alpha = 0.28f * alpha), tS, bS, strokeWidth = 1.0f)

    // Crisp structural wireframe
    val strokeCol = outline.copy(alpha = 0.72f * alpha)
    drawPath(leftFace, color = strokeCol, style = Stroke(strokeWidth))
    drawPath(rightFace, color = strokeCol, style = Stroke(strokeWidth))
    drawPath(topFace, color = strokeCol, style = Stroke(strokeWidth * 0.85f))
}

/**
 * Draws a true 3D isometric gabled/hipped roof rising above rectangle (x0,y0)-(x1,y1) at [baseZ].
 * Includes bright sunlit left slope, deeply shaded right slope, front triangular gable,
 * shingle lines, and overhanging eaves shadow!
 */
fun DrawScope.drawIsoRoof3D(
    iso: IsoProjector,
    x0: Float,
    y0: Float,
    x1: Float,
    y1: Float,
    baseZ: Float,
    roofH: Float,
    roofColor: Color,
    outline: Color = Color(0xFF1A1410),
    alpha: Float = 1f,
    overhang: Float = 0.08f,
    ridgeAlongX: Boolean = true,
    pyramid: Boolean = false
) {
    val ox0 = x0 - overhang
    val oy0 = y0 - overhang
    val ox1 = x1 + overhang
    val oy1 = y1 + overhang
    val n = iso.project(ox0, oy0, baseZ)
    val e = iso.project(ox1, oy0, baseZ)
    val s = iso.project(ox1, oy1, baseZ)
    val w = iso.project(ox0, oy1, baseZ)

    val strokeCol = outline.copy(alpha = 0.78f * alpha)

    if (pyramid) {
        val peak = iso.project((x0 + x1) * 0.5f, (y0 + y1) * 0.5f, baseZ + roofH)
        val frontLeft = Path().apply { moveTo(w.x, w.y); lineTo(s.x, s.y); lineTo(peak.x, peak.y); close() }
        val frontRight = Path().apply { moveTo(s.x, s.y); lineTo(e.x, e.y); lineTo(peak.x, peak.y); close() }
        val backLeft = Path().apply { moveTo(n.x, n.y); lineTo(w.x, w.y); lineTo(peak.x, peak.y); close() }
        val backRight = Path().apply { moveTo(n.x, n.y); lineTo(e.x, e.y); lineTo(peak.x, peak.y); close() }
        drawPath(backLeft, color = Light3D.sunlit(roofColor, 0.30f).copy(alpha = alpha))
        drawPath(backRight, color = Light3D.shaded(roofColor, 0.24f).copy(alpha = alpha))
        drawPath(frontLeft, color = Light3D.sunlit(roofColor, 0.16f).copy(alpha = alpha))
        drawPath(frontRight, color = Light3D.shaded(roofColor, 0.44f).copy(alpha = alpha))
        drawLine(Color(0xFFFFF4D6).copy(alpha = 0.42f * alpha), w, peak, strokeWidth = 1.3f)
        drawPath(frontLeft, color = strokeCol, style = Stroke(1.2f))
        drawPath(frontRight, color = strokeCol, style = Stroke(1.2f))
        return
    }

    val midX = (x0 + x1) * 0.5f
    val midY = (y0 + y1) * 0.5f
    if (ridgeAlongX) {
        val r0 = iso.project(x0, midY, baseZ + roofH)
        val r1 = iso.project(x1, midY, baseZ + roofH)
        // Bright NW/SW sunlit front-left roof slope
        val frontSlope = Path().apply {
            moveTo(w.x, w.y)
            lineTo(s.x, s.y)
            lineTo(r1.x, r1.y)
            lineTo(r0.x, r0.y)
            close()
        }
        // Deep shaded SE right gable slope (triangular front-right face)
        val gableRight = Path().apply {
            moveTo(s.x, s.y)
            lineTo(e.x, e.y)
            lineTo(r1.x, r1.y)
            close()
        }
        // Back roof hip
        val backSlope = Path().apply {
            moveTo(n.x, n.y)
            lineTo(e.x, e.y)
            lineTo(r1.x, r1.y)
            lineTo(r0.x, r0.y)
            close()
        }
        drawPath(backSlope, color = Light3D.shaded(roofColor, 0.18f).copy(alpha = alpha))
        drawPath(
            frontSlope,
            brush = Brush.verticalGradient(
                listOf(Light3D.sunlit(roofColor, 0.30f).copy(alpha = alpha), roofColor.copy(alpha = alpha)),
                startY = r0.y,
                endY = s.y
            )
        )
        drawPath(gableRight, color = Light3D.shaded(roofColor, 0.44f).copy(alpha = alpha))
        // Shingle course lines on front sunlit slope
        val shingleCol = Light3D.crevice(roofColor, 0.35f).copy(alpha = 0.28f * alpha)
        for (i in 1..2) {
            val t = i / 3f
            val a = Offset(r0.x + (w.x - r0.x) * t, r0.y + (w.y - r0.y) * t)
            val b = Offset(r1.x + (s.x - r1.x) * t, r1.y + (s.y - r1.y) * t)
            drawLine(shingleCol, a, b, strokeWidth = 1.0f)
        }
        drawLine(Light3D.sunlit(roofColor, 0.62f).copy(alpha = alpha), r0, r1, strokeWidth = 2.1f)
        drawPath(frontSlope, color = strokeCol, style = Stroke(1.25f))
        drawPath(gableRight, color = strokeCol, style = Stroke(1.25f))
        drawPath(backSlope, color = strokeCol, style = Stroke(1.0f))
    } else {
        val r0 = iso.project(midX, y0, baseZ + roofH)
        val r1 = iso.project(midX, y1, baseZ + roofH)
        val backSlope = Path().apply { moveTo(n.x, n.y); lineTo(w.x, w.y); lineTo(r1.x, r1.y); lineTo(r0.x, r0.y); close() }
        val rightSlope = Path().apply { moveTo(s.x, s.y); lineTo(e.x, e.y); lineTo(r0.x, r0.y); lineTo(r1.x, r1.y); close() }
        val gableLeft = Path().apply { moveTo(w.x, w.y); lineTo(s.x, s.y); lineTo(r1.x, r1.y); close() }
        drawPath(backSlope, color = Light3D.sunlit(roofColor, 0.30f).copy(alpha = alpha))
        drawPath(rightSlope, color = Light3D.shaded(roofColor, 0.42f).copy(alpha = alpha))
        drawPath(gableLeft, color = Light3D.sunlit(roofColor, 0.14f).copy(alpha = alpha))
        drawLine(Light3D.sunlit(roofColor, 0.60f).copy(alpha = alpha), r0, r1, strokeWidth = 2.0f)
        drawPath(rightSlope, color = strokeCol, style = Stroke(1.25f))
        drawPath(gableLeft, color = strokeCol, style = Stroke(1.25f))
        drawPath(backSlope, color = strokeCol, style = Stroke(1.0f))
    }
}

/**
 * Draws a perspective-skewed window or arched door flush on the **Left (SW)** isometric wall (fixed y).
 */
fun DrawScope.drawIsoWallOpeningLeft(
    iso: IsoProjector,
    xStart: Float,
    xEnd: Float,
    yWall: Float,
    zBottom: Float,
    zTop: Float,
    fillColor: Color,
    frameColor: Color = Color(0xFF2B1D14),
    alpha: Float = 1f
) {
    val p0 = iso.project(xStart, yWall, zTop)
    val p1 = iso.project(xEnd, yWall, zTop)
    val p2 = iso.project(xEnd, yWall, zBottom)
    val p3 = iso.project(xStart, yWall, zBottom)
    val path = Path().apply {
        moveTo(p0.x, p0.y); lineTo(p1.x, p1.y); lineTo(p2.x, p2.y); lineTo(p3.x, p3.y); close()
    }
    drawPath(path, color = fillColor.copy(alpha = alpha))
    drawPath(path, color = frameColor.copy(alpha = alpha), style = Stroke(1.2f))
}

/**
 * Draws a perspective-skewed window or door flush on the **Right (SE)** isometric wall (fixed x).
 */
fun DrawScope.drawIsoWallOpeningRight(
    iso: IsoProjector,
    xWall: Float,
    yStart: Float,
    yEnd: Float,
    zBottom: Float,
    zTop: Float,
    fillColor: Color,
    frameColor: Color = Color(0xFF20150E),
    alpha: Float = 1f
) {
    val p0 = iso.project(xWall, yEnd, zTop)
    val p1 = iso.project(xWall, yStart, zTop)
    val p2 = iso.project(xWall, yStart, zBottom)
    val p3 = iso.project(xWall, yEnd, zBottom)
    val path = Path().apply {
        moveTo(p0.x, p0.y); lineTo(p1.x, p1.y); lineTo(p2.x, p2.y); lineTo(p3.x, p3.y); close()
    }
    drawPath(path, color = fillColor.copy(alpha = alpha))
    drawPath(path, color = frameColor.copy(alpha = alpha), style = Stroke(1.2f))
}

/**
 * Draws a soft elliptical shadow offset SE from a base center point.
 */
fun DrawScope.drawCastShadowOval3D(
    cx: Float,
    baseY: Float,
    rx: Float,
    ry: Float,
    offsetX: Float = rx * 0.28f,
    offsetY: Float = ry * 0.12f,
    alpha: Float = 0.36f
) {
    // Soft two-step oval shadow avoids per-frame RadialGradient shader allocations
    val shadowCol = Color(0xFF0A0D18)
    drawOval(
        color = shadowCol.copy(alpha = alpha * 0.42f),
        topLeft = Offset(cx + offsetX - rx, baseY + offsetY - ry),
        size = androidx.compose.ui.geometry.Size(rx * 2f, ry * 2f)
    )
    drawOval(
        color = shadowCol.copy(alpha = alpha * 0.56f),
        topLeft = Offset(cx + offsetX - rx * 0.68f, baseY + offsetY - ry * 0.68f),
        size = androidx.compose.ui.geometry.Size(rx * 1.36f, ry * 1.36f)
    )
}

/**
 * Draws a 3D tapered or straight cylinder (towers, silos, tree trunks, fountains, nest pedestals)
 * with smooth cylindrical NW->SE lighting gradient and elliptical sunlit cap.
 */
fun DrawScope.drawCylinder3D(
    cx: Float,
    baseY: Float,
    baseRx: Float,
    topRx: Float,
    height3D: Float,
    ryRatio: Float = 0.48f,
    bodyColor: Color,
    capColor: Color = Light3D.sunlit(bodyColor, 0.28f),
    outline: Color = Color(0xFF1A1410),
    alpha: Float = 1f,
    drawShadow: Boolean = true
) {
    val topY = baseY - height3D
    val baseRy = baseRx * ryRatio
    val topRy = topRx * ryRatio

    if (drawShadow) {
        drawCastShadowOval3D(cx, baseY, baseRx * 1.18f, baseRy * 1.25f, offsetX = height3D * 0.36f, offsetY = height3D * 0.08f, alpha = 0.34f * alpha)
    }

    val bodyPath = Path().apply {
        moveTo(cx - topRx, topY)
        lineTo(cx - baseRx, baseY)
        quadraticTo(cx, baseY + baseRy * 1.45f, cx + baseRx, baseY)
        lineTo(cx + topRx, topY)
        close()
    }
    drawPath(
        path = bodyPath,
        brush = Brush.horizontalGradient(
            colors = listOf(
                Light3D.sunlit(bodyColor, 0.26f).copy(alpha = alpha),
                bodyColor.copy(alpha = alpha),
                Light3D.shaded(bodyColor, 0.36f).copy(alpha = alpha),
                Light3D.crevice(bodyColor, 0.50f).copy(alpha = alpha)
            ),
            startX = cx - maxOf(baseRx, topRx),
            endX = cx + maxOf(baseRx, topRx)
        )
    )
    drawPath(bodyPath, color = outline.copy(alpha = 0.72f * alpha), style = Stroke(1.25f))

    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(Light3D.sunlit(capColor, 0.22f).copy(alpha = alpha), capColor.copy(alpha = alpha)),
            center = Offset(cx - topRx * 0.3f, topY - topRy * 0.2f),
            radius = topRx * 1.4f
        ),
        topLeft = Offset(cx - topRx, topY - topRy),
        size = androidx.compose.ui.geometry.Size(topRx * 2f, topRy * 2f)
    )
    drawOval(
        color = outline.copy(alpha = 0.72f * alpha),
        topLeft = Offset(cx - topRx, topY - topRy),
        size = androidx.compose.ui.geometry.Size(topRx * 2f, topRy * 2f),
        style = Stroke(1.2f)
    )
}

/**
 * Draws a 3D conical spire/tree tier with directional NW->SE shading.
 */
fun DrawScope.drawCone3D(
    cx: Float,
    baseY: Float,
    radiusX: Float,
    height3D: Float,
    color: Color,
    outline: Color = Color(0xFF1A1410),
    alpha: Float = 1f,
    ryRatio: Float = 0.42f
) {
    val ry = radiusX * ryRatio
    val tip = Offset(cx, baseY - height3D)

    val leftFacet = Path().apply { moveTo(cx - radiusX, baseY); lineTo(tip.x, tip.y); lineTo(cx, baseY + ry); close() }
    val rightFacet = Path().apply { moveTo(cx, baseY + ry); lineTo(tip.x, tip.y); lineTo(cx + radiusX, baseY); close() }
    drawPath(leftFacet, color = Light3D.sunlit(color, 0.24f).copy(alpha = alpha))
    drawPath(rightFacet, color = Light3D.shaded(color, 0.38f).copy(alpha = alpha))
    drawLine(Color(0xFFFFF4D6).copy(alpha = 0.36f * alpha), Offset(cx - radiusX * 0.9f, baseY), tip, strokeWidth = 1.2f)
    drawPath(leftFacet, color = outline.copy(alpha = 0.65f * alpha), style = Stroke(1.0f))
    drawPath(rightFacet, color = outline.copy(alpha = 0.65f * alpha), style = Stroke(1.0f))
}

/**
 * Draws a 3D volumetric foliage/rock/metal sphere with NW specular highlight and SE occlusion.
 */
fun DrawScope.drawSphere3D(
    center: Offset,
    radius: Float,
    color: Color,
    alpha: Float = 1f,
    outlineColor: Color? = null,
    highlightAmount: Float = 0.46f
) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                Light3D.sunlit(color, highlightAmount).copy(alpha = alpha),
                color.copy(alpha = alpha),
                Light3D.shaded(color, 0.44f).copy(alpha = alpha)
            ),
            center = Offset(center.x - radius * 0.32f, center.y - radius * 0.34f),
            radius = radius * 1.48f
        ),
        radius = radius,
        center = center
    )
    if (outlineColor != null) {
        drawCircle(color = outlineColor.copy(alpha = 0.55f * alpha), radius = radius, center = center, style = Stroke(0.95f))
    }
}

/**
 * Zero-allocation fast 3D-shaded sphere using offset sunlit & specular circles
 * (keeps volumetric NW lighting while eliminating per-frame RadialGradient shader churn).
 */
fun DrawScope.drawSphereFast(
    center: Offset,
    radius: Float,
    color: Color,
    alpha: Float = 1f,
    outlineColor: Color? = null,
    highlightAmount: Float = 0.42f
) {
    drawCircle(color = Light3D.shaded(color, 0.34f).copy(alpha = alpha), radius = radius, center = center)
    drawCircle(
        color = color.copy(alpha = alpha),
        radius = radius * 0.84f,
        center = Offset(center.x - radius * 0.11f, center.y - radius * 0.12f)
    )
    drawCircle(
        color = Light3D.sunlit(color, highlightAmount).copy(alpha = alpha * 0.85f),
        radius = radius * 0.42f,
        center = Offset(center.x - radius * 0.28f, center.y - radius * 0.30f)
    )
    if (outlineColor != null) {
        drawCircle(color = outlineColor.copy(alpha = 0.55f * alpha), radius = radius, center = center, style = Stroke(0.95f))
    }
}

/**
 * Draws a small screen-space extruded box (still used by UnitRenderer carried props).
 */
fun DrawScope.drawExtrudedBox3D(
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    height3D: Float,
    baseColor: Color,
    topColor: Color = Light3D.sunlit(baseColor, 0.24f),
    sideColor: Color = Light3D.shaded(baseColor, 0.36f),
    outline: Color = Color(0xFF1D1712),
    sideDepth: Float = (w * 0.22f).coerceAtLeast(2.5f),
    alpha: Float = 1f,
    drawShadow: Boolean = false,
    strokeWidth: Float = 1.0f
) {
    val bodyW = (w - sideDepth).coerceAtLeast(w * 0.5f)
    val topY = y - height3D
    val rightX = x + bodyW
    val depthDy = -sideDepth * 0.45f
    if (drawShadow) {
        drawCastShadowOval3D(x + w * 0.5f, y + h, w * 0.6f, h * 0.3f, alpha = 0.28f * alpha)
    }
    drawRect(baseColor.copy(alpha = alpha), Offset(x, topY), androidx.compose.ui.geometry.Size(bodyW, h + height3D))
    val side = Path().apply {
        moveTo(rightX, topY); lineTo(rightX + sideDepth, topY + depthDy)
        lineTo(rightX + sideDepth, y + h + depthDy); lineTo(rightX, y + h); close()
    }
    val top = Path().apply {
        moveTo(x, topY); lineTo(x + sideDepth, topY + depthDy)
        lineTo(rightX + sideDepth, topY + depthDy); lineTo(rightX, topY); close()
    }
    drawPath(side, color = sideColor.copy(alpha = alpha))
    drawPath(top, color = topColor.copy(alpha = alpha))
    drawRect(outline.copy(alpha = 0.7f * alpha), Offset(x, topY), androidx.compose.ui.geometry.Size(bodyW, h + height3D), style = Stroke(strokeWidth))
}

/**
 * Draws a fluttering 3D banner pennant anchored at screen point (poleX, poleBaseY).
 */
fun DrawScope.drawBanner3D(
    poleX: Float,
    poleBaseY: Float,
    poleH: Float,
    teamColor: Color,
    trimColor: Color,
    time: Float,
    outline: Color
) {
    val topY = poleBaseY - poleH
    drawLine(Color(0xFF3E2718), Offset(poleX + 1.2f, poleBaseY), Offset(poleX + 1.2f, topY), strokeWidth = 2.5f)
    drawLine(Color(0xFF9C7245), Offset(poleX, poleBaseY), Offset(poleX, topY), strokeWidth = 1.8f)
    val wave1 = sin(time * 5.0f + poleX * 0.1f) * 3.0f
    val wave2 = cos(time * 4.4f + poleX * 0.1f) * 2.0f
    val flag = Path().apply {
        moveTo(poleX, topY + 1f)
        quadraticTo(poleX + poleH * 0.34f, topY + wave2, poleX + poleH * 0.78f, topY + poleH * 0.12f + wave1)
        lineTo(poleX + poleH * 0.56f, topY + poleH * 0.27f + wave1 * 0.6f)
        lineTo(poleX + poleH * 0.78f, topY + poleH * 0.42f + wave1)
        quadraticTo(poleX + poleH * 0.34f, topY + poleH * 0.40f + wave2, poleX, topY + poleH * 0.44f)
        close()
    }
    drawPath(
        flag,
        brush = Brush.linearGradient(
            listOf(Light3D.sunlit(teamColor, 0.24f), teamColor, Light3D.shaded(teamColor, 0.28f)),
            Offset(poleX, topY),
            Offset(poleX + poleH * 0.75f, topY + poleH * 0.45f)
        )
    )
    drawPath(flag, color = trimColor.copy(alpha = 0.85f), style = Stroke(1.1f))
    drawSphere3D(Offset(poleX, topY), radius = 2.8f, color = Color(0xFFFFD54F), outlineColor = outline)
}
