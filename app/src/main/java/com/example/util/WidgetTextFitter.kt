package com.example.util

import com.example.model.WidgetShape
import com.example.model.WidgetSize
import com.example.model.WidgetTextScale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class FittedLine(
    val text: String,
    val leftX: Float,
    val rightX: Float,
    val topY: Float
) {
    val centerX: Float
        get() = (leftX + rightX) / 2f
}

data class FittedWidgetText(
    val fittedLines: List<FittedLine>,
    val verseFontSizeDp: Float,
    val referenceFontSizeDp: Float,
    val lineHeightMultiplier: Float,
    val topPaddingPx: Float,
    val referenceBottomPaddingPx: Float,
    val verseBottomPaddingPx: Float,
    val isCurvedReference: Boolean,
    val referenceArcOuterRadiusFraction: Float,
    val referenceLeftX: Float,
    val referenceCenterX: Float,
    val referenceTopY: Float,
    val referenceBottomY: Float,
    val leftAligned: Boolean
) {
    val lines: List<String>
        get() = fittedLines.map { it.text }

    val formattedText: String
        get() = fittedLines.joinToString("\n") { it.text }
}

object WidgetTextFitter {

    private const val DEFAULT_LINE_HEIGHT_RATIO = 1.20f

    /**
     * Fits the entire verse + reference strictly inside the exact geometry of any of the 29
     * Material Design 3 Expressive shapes with zero word truncation, proportional scale
     * invariance between Widget Studio and Home Screen, and optimal multi-startY centering.
     *
     * Key properties:
     * 1. All typography bounds, insets, and gaps scale proportionally to the actual rendered
     *    widget box so Widget Studio previews and larger Home Screen widgets share identical
     *    visual fill, line breaks, and proportions.
     * 2. Multi-startY search prevents short leading words ("The", "In", "Be") from getting
     *    trapped in narrow top apices (Circle, Cookie, Triangle, Diamond, Flower, Oval, Pill),
     *    unlocking much larger, balanced typography with zero excess bottom whitespace.
     * 3. Final optical centering places the fitted text block at the interior area centroid
     *    of the shape so it can never fall back to a top-pinned layout.
     */
    fun fitText(
        verseText: String,
        referenceText: String,
        widthPx: Float,
        heightPx: Float,
        density: Float,
        shape: WidgetShape,
        size: WidgetSize,
        textScale: WidgetTextScale,
        widthSafetyFactor: Float = 0.94f,
        lineHeightRatio: Float = DEFAULT_LINE_HEIGHT_RATIO,
        measureWidthPx: (text: String, fontSizePx: Float) -> Float
    ): FittedWidgetText {
        val safeDensity = density.coerceAtLeast(0.5f)
        val words = verseText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val isWide = widthPx > heightPx * 1.28f
        val isCurved = shape.supportsCurvedReference && !isWide
        val leftAligned = shape == WidgetShape.SQUARE
        val rimOuterFraction = shape.curvedArcOuterRadiusFraction
        val minArcOuterFraction = (rimOuterFraction - 0.048f).coerceAtLeast(0.355f)

        if (words.isEmpty() || widthPx <= 0f || heightPx <= 0f) {
            return FittedWidgetText(
                fittedLines = listOf(FittedLine(verseText, 0f, widthPx, 0f)),
                verseFontSizeDp = 13f,
                referenceFontSizeDp = 11f,
                lineHeightMultiplier = lineHeightRatio,
                topPaddingPx = 12f * safeDensity,
                referenceBottomPaddingPx = 12f * safeDensity,
                verseBottomPaddingPx = 28f * safeDensity,
                isCurvedReference = isCurved,
                referenceArcOuterRadiusFraction = rimOuterFraction,
                referenceLeftX = 12f * safeDensity,
                referenceCenterX = widthPx / 2f,
                referenceTopY = (heightPx - 24f * safeDensity).coerceAtLeast(0f),
                referenceBottomY = (heightPx - 12f * safeDensity).coerceAtLeast(0f),
                leftAligned = leftAligned
            )
        }

        val contour = M3ShapeGeometry.buildContour(shape, widthPx, heightPx, size)
        val diameter = min(widthPx, heightPx)
        val diameterDp = diameter / safeDensity
        val cx = widthPx / 2f
        val cy = heightPx / 2f

        // Proportional interior margins so Widget Studio and Home Screen share identical breathing room
        val hInsetPx = if (shape == WidgetShape.SQUARE) {
            (diameter * if (isWide) 0.088f else 0.068f).coerceAtLeast(8f * safeDensity)
        } else {
            (diameter * 0.036f).coerceAtLeast(4.5f * safeDensity)
        }
        val vInsetPx = if (shape == WidgetShape.SQUARE) {
            (diameter * 0.066f).coerceAtLeast(8f * safeDensity)
        } else {
            (diameter * 0.038f).coerceAtLeast(4.5f * safeDensity)
        }

        val shapeTopY = (contour.minY + vInsetPx).coerceIn(0f, heightPx * 0.45f)
        val shapeBottomY = (contour.maxY - vInsetPx).coerceIn(heightPx * 0.55f, heightPx)

        // Proportional typography ceilings so large 4x4 widgets fill generously without tiny text
        val baseMaxFraction = when {
            isWide -> 0.165f
            isCurved -> 0.148f
            else -> 0.144f
        }
        val maxDp = (diameterDp * baseMaxFraction * textScale.multiplier).coerceAtLeast(11.5f)

        // Reference scales proportionally on medium/large widgets with legibility floors on compact 2x2 cells
        val refMaxDp = max(
            diameterDp * if (isWide) 0.090f else 0.066f,
            if (isWide) 13.5f else 12.0f
        ) * textScale.multiplier
        val refMinDp = min(
            max(
                diameterDp * if (isWide) 0.072f else 0.048f,
                if (isWide) 11.5f else 9.6f
            ),
            refMaxDp
        )
        val minReadableRefDp = min(
            max(
                diameterDp * if (isWide) 0.060f else 0.042f,
                if (isWide) 9.8f else 8.2f
            ),
            refMaxDp
        )

        fun computeRefMetrics(fontSizeDp: Float): RefMetrics {
            val fontSizePx = fontSizeDp * safeDensity
            var refDp = if (!isCurved && !isWide && diameterDp < 185f) {
                (fontSizeDp * 0.88f).coerceIn(min(8.4f, refMaxDp), refMaxDp)
            } else {
                (fontSizeDp * 0.78f).coerceIn(refMinDp, refMaxDp)
            }
            val gapPx = (fontSizePx * 0.34f).coerceIn(diameter * 0.022f, diameter * 0.042f)

            var refPx = refDp * safeDensity
            var refHeightPx = refPx * max(lineHeightRatio, 1.22f)

            val verseBottomLimitY: Float
            val refBottomPaddingPx: Float
            val curvedClearanceRadius: Float
            val curvedRefEndY: Float
            var refLeftX = hInsetPx
            var refCenterX = cx
            var refTopY = shapeBottomY - refHeightPx
            var refBottomY = shapeBottomY

            if (isCurved) {
                val rimOuterRadius = rimOuterFraction * diameter
                val maxArcSpanRad = (118.0 * PI / 180.0).toFloat()
                var baselineRadius = (rimOuterRadius - refPx * 0.22f).coerceAtLeast(refPx)
                var refArcWidth = measureWidthPx(referenceText, refPx) * 1.13f
                val maxArcWidth = baselineRadius * maxArcSpanRad

                if (refArcWidth > maxArcWidth && maxArcWidth > 0f) {
                    val curvedFloorDp = min(max(9.5f, minReadableRefDp), refMaxDp)
                    refDp = (refDp * (maxArcWidth / refArcWidth)).coerceAtLeast(curvedFloorDp)
                    refPx = refDp * safeDensity
                    refHeightPx = refPx * max(lineHeightRatio, 1.22f)
                    baselineRadius = (rimOuterRadius - refPx * 0.22f).coerceAtLeast(refPx)
                    refArcWidth = measureWidthPx(referenceText, refPx) * 1.13f
                }

                val refInnerRadius = (rimOuterRadius - refHeightPx).coerceAtLeast(diameter * 0.20f)
                curvedClearanceRadius = (refInnerRadius - gapPx).coerceAtLeast(diameter * 0.16f)
                val halfArcAngleRad = ((refArcWidth / (2f * baselineRadius)) + 0.10f).coerceAtMost(1.25f)
                curvedRefEndY = cy + refInnerRadius * cos(halfArcAngleRad)
                verseBottomLimitY = cy + curvedClearanceRadius
                refBottomPaddingPx = (heightPx - (cy + rimOuterRadius)).coerceAtLeast(0f)
                refTopY = cy + refInnerRadius
                refBottomY = cy + rimOuterRadius
            } else {
                var refWidth = measureWidthPx(referenceText, refPx) * 1.07f
                val maxScanUp = (shapeBottomY - shapeTopY) * 0.34f
                val stepPx = max(diameter * 0.012f, 2f)

                fun findBestRefBand(reqWidth: Float, hPx: Float): Triple<Float, Float, Float>? {
                    var botY = shapeBottomY
                    val minBotY = shapeBottomY - maxScanUp
                    while (botY >= minBotY) {
                        val topY = botY - hPx
                        val span = contour.safeBandSpan(topY, botY, hInsetPx)
                        if (span != null && (span.second - span.first) >= reqWidth) {
                            return Triple(topY, span.first, span.second)
                        }
                        botY -= stepPx
                    }
                    return null
                }

                var found = findBestRefBand(refWidth, refHeightPx)
                if (found == null) {
                    var candidateDp = refDp * 0.90f
                    while (found == null && candidateDp >= minReadableRefDp) {
                        val cPx = candidateDp * safeDensity
                        val cH = cPx * max(lineHeightRatio, 1.22f)
                        val cW = measureWidthPx(referenceText, cPx) * 1.07f
                        val attemptBand = findBestRefBand(cW, cH)
                        if (attemptBand != null) {
                            refDp = candidateDp
                            refPx = cPx
                            refHeightPx = cH
                            refWidth = cW
                            found = attemptBand
                        } else {
                            candidateDp -= 0.4f
                        }
                    }
                }

                if (found != null) {
                    refTopY = found.first
                    refBottomY = refTopY + refHeightPx
                    refLeftX = found.second
                    refCenterX = (found.second + found.third) / 2f
                } else {
                    val fallbackBotY = shapeBottomY - maxScanUp * 0.65f
                    refTopY = fallbackBotY - refHeightPx
                    refBottomY = fallbackBotY
                    val span = contour.safeBandSpan(refTopY, refBottomY, hInsetPx)
                    if (span != null) {
                        refLeftX = span.first
                        refCenterX = (span.first + span.second) / 2f
                    }
                }

                verseBottomLimitY = refTopY - gapPx
                refBottomPaddingPx = (heightPx - refBottomY).coerceAtLeast(1f)
                curvedClearanceRadius = Float.MAX_VALUE
                curvedRefEndY = Float.MAX_VALUE
            }

            return RefMetrics(
                refDp = refDp,
                refHeightPx = refHeightPx,
                gapPx = gapPx,
                verseBottomLimitY = verseBottomLimitY,
                refBottomPaddingPx = refBottomPaddingPx,
                curvedClearanceRadius = curvedClearanceRadius,
                curvedRefEndY = curvedRefEndY,
                refLeftX = refLeftX,
                refCenterX = refCenterX,
                refTopY = refTopY,
                refBottomY = refBottomY
            )
        }

        fun bandSpanFor(ref: RefMetrics, yTop: Float, yBottom: Float): Pair<Float, Float>? {
            val baseSpan = contour.safeBandSpan(yTop, yBottom, hInsetPx) ?: return null
            var left = baseSpan.first
            var right = baseSpan.second

            if (isCurved) {
                val inkBottom = yBottom - (yBottom - yTop) * 0.10f
                if (inkBottom > ref.curvedRefEndY) {
                    val dy = inkBottom - cy
                    if (dy >= ref.curvedClearanceRadius) return null
                    val halfChord = sqrt(
                        (ref.curvedClearanceRadius * ref.curvedClearanceRadius - dy * dy).coerceAtLeast(0f)
                    )
                    left = max(left, cx - halfChord)
                    right = min(right, cx + halfChord)
                }
            }
            return if (right > left) left to right else null
        }

        fun placeWordsFrom(
            fontSizeDp: Float,
            ref: RefMetrics,
            startY: Float
        ): LayoutAttempt? {
            val fontSizePx = fontSizeDp * safeDensity
            val lineHeightPx = fontSizePx * lineHeightRatio
            var yCursor = startY
            var wordIndex = 0
            val placed = ArrayList<FittedLine>(8)

            var safetySteps = 0
            while (wordIndex < words.size && safetySteps < 100) {
                safetySteps++
                val lineBottom = yCursor + lineHeightPx
                if (lineBottom > ref.verseBottomLimitY) return null

                val span = bandSpanFor(ref, yCursor, lineBottom) ?: return null
                val availW = (span.second - span.first) * widthSafetyFactor
                val nextWord = words[wordIndex]
                if (measureWidthPx(nextWord, fontSizePx) > availW) return null

                val sb = StringBuilder(nextWord)
                wordIndex++
                while (wordIndex < words.size) {
                    val candidate = "$sb ${words[wordIndex]}"
                    if (measureWidthPx(candidate, fontSizePx) <= availW) {
                        sb.append(' ').append(words[wordIndex])
                        wordIndex++
                    } else {
                        break
                    }
                }

                placed.add(
                    FittedLine(
                        text = sb.toString(),
                        leftX = span.first,
                        rightX = span.second,
                        topY = yCursor
                    )
                )
                yCursor = lineBottom
            }

            if (wordIndex < words.size || placed.isEmpty()) return null

            return LayoutAttempt(
                fittedLines = placed,
                verseFontSizeDp = fontSizeDp,
                ref = ref,
                usedTopY = placed.first().topY,
                usedBottomY = yCursor
            )
        }

        fun findAnyValidLayout(fontSizeDp: Float): LayoutAttempt? {
            val ref = computeRefMetrics(fontSizeDp)
            val lineHeightPx = fontSizeDp * safeDensity * lineHeightRatio
            val maxStartY = ref.verseBottomLimitY - lineHeightPx
            if (maxStartY < shapeTopY) return null

            // Rectangular Square has constant interior width across Y — single startY is exact
            if (shape == WidgetShape.SQUARE) {
                return placeWordsFrom(fontSizeDp, ref, shapeTopY)
            }

            val availH = (ref.verseBottomLimitY - shapeTopY).coerceAtLeast(1f)
            // Sweep multiple starting positions so short leading words never get trapped in narrow apices
            val steps = 16
            for (i in 0..steps) {
                val startY = shapeTopY + availH * (i * 0.05f)
                if (startY > maxStartY) break
                val attempt = placeWordsFrom(fontSizeDp, ref, startY)
                if (attempt != null) return attempt
            }
            return null
        }

        // Binary search for the true maximum font size that fits 100% of words + reference inside the shape
        var low = 6.0f
        var high = maxDp
        var best: LayoutAttempt? = null

        repeat(15) {
            val mid = (low + high) / 2f
            val attempt = findAnyValidLayout(mid)
            if (attempt != null) {
                best = attempt
                low = mid
            } else {
                high = mid
            }
        }

        val chosen = best ?: run {
            val fallbackRef = computeRefMetrics(minReadableRefDp)
            LayoutAttempt(
                fittedLines = listOf(
                    FittedLine(
                        text = verseText,
                        leftX = hInsetPx,
                        rightX = (widthPx - hInsetPx).coerceAtLeast(hInsetPx + 1f),
                        topY = shapeTopY
                    )
                ),
                verseFontSizeDp = 7.5f,
                ref = fallbackRef,
                usedTopY = shapeTopY,
                usedBottomY = (shapeBottomY - 18f * safeDensity).coerceAtLeast(shapeTopY + 1f)
            )
        }

        // Fine-grained optimal vertical centering pass at the winning font size:
        // picks the valid placement closest to the shape's interior optical centroid so the block
        // can never get stranded near the top with excess empty bottom space.
        val ref = chosen.ref
        val lineHeightPx = chosen.verseFontSizeDp * safeDensity * lineHeightRatio
        val availH = (ref.verseBottomLimitY - shapeTopY).coerceAtLeast(1f)
        val maxStartY = (ref.verseBottomLimitY - lineHeightPx).coerceAtLeast(shapeTopY)
        val targetCenterY = contour.verticalAreaCentroidY(shapeTopY, ref.verseBottomLimitY, hInsetPx)

        val balanced: LayoutAttempt = if (shape == WidgetShape.SQUARE) {
            val blockH = chosen.usedBottomY - chosen.usedTopY
            val centeredStartY = (targetCenterY - blockH / 2f).coerceIn(shapeTopY, maxStartY)
            placeWordsFrom(chosen.verseFontSizeDp, ref, centeredStartY) ?: chosen
        } else {
            var bestCentered = chosen
            var bestScore = scorePlacement(chosen, targetCenterY, availH)
            val sweepSteps = 40
            val spanStart = (maxStartY - shapeTopY).coerceAtLeast(0f)
            for (i in 0..sweepSteps) {
                val candStartY = shapeTopY + spanStart * (i.toFloat() / sweepSteps.toFloat())
                val cand = placeWordsFrom(chosen.verseFontSizeDp, ref, candStartY) ?: continue
                val score = scorePlacement(cand, targetCenterY, availH)
                if (score < bestScore) {
                    bestScore = score
                    bestCentered = cand
                }
            }
            bestCentered
        }

        val polishedLines = balanceTrailingOrphan(
            lines = balanced.fittedLines,
            fontSizePx = balanced.verseFontSizeDp * safeDensity,
            widthSafetyFactor = widthSafetyFactor,
            measureWidthPx = measureWidthPx
        )

        // For circular/scalloped shapes, adaptively tuck the curved reference inward on shorter
        // verses so there is never an awkward bottom gap.
        val adaptiveArcOuterFraction = if (isCurved && diameter > 0f) {
            val rimOuterPx = rimOuterFraction * diameter
            val usedBottomFromCenter = balanced.usedBottomY - cy
            val desiredOuterPx = usedBottomFromCenter + ref.gapPx + ref.refHeightPx + diameter * 0.018f
            val extraBottomGap = (rimOuterPx - desiredOuterPx).coerceAtLeast(0f)
            val tuckedOuterPx = rimOuterPx - extraBottomGap * 0.55f
            (tuckedOuterPx / diameter).coerceIn(minArcOuterFraction, rimOuterFraction)
        } else {
            rimOuterFraction
        }

        return FittedWidgetText(
            fittedLines = polishedLines,
            verseFontSizeDp = balanced.verseFontSizeDp,
            referenceFontSizeDp = ref.refDp,
            lineHeightMultiplier = lineHeightRatio,
            topPaddingPx = shapeTopY,
            referenceBottomPaddingPx = ref.refBottomPaddingPx,
            verseBottomPaddingPx = (heightPx - ref.verseBottomLimitY).coerceAtLeast(0f),
            isCurvedReference = isCurved,
            referenceArcOuterRadiusFraction = adaptiveArcOuterFraction,
            referenceLeftX = ref.refLeftX,
            referenceCenterX = ref.refCenterX,
            referenceTopY = ref.refTopY,
            referenceBottomY = ref.refBottomY,
            leftAligned = leftAligned
        )
    }

    private fun scorePlacement(
        attempt: LayoutAttempt,
        targetCenterY: Float,
        availH: Float
    ): Float {
        val blockCenterY = (attempt.usedTopY + attempt.usedBottomY) / 2f
        val centerError = abs(blockCenterY - targetCenterY) / availH.coerceAtLeast(1f)
        val lineCountPenalty = attempt.fittedLines.size * 0.014f
        val firstLine = attempt.fittedLines.first().text
        val tinyTopOrphanPenalty = if (
            attempt.fittedLines.size >= 2 &&
            firstLine.indexOf(' ') < 0 &&
            firstLine.length <= 4
        ) {
            0.032f
        } else {
            0f
        }
        return centerError + lineCountPenalty + tinyTopOrphanPenalty
    }

    /**
     * Prevents a lopsided single short dangling word on the final line when pulling one word down
     * from the penultimate line fits cleanly inside the final line's exact shape contour span.
     */
    private fun balanceTrailingOrphan(
        lines: List<FittedLine>,
        fontSizePx: Float,
        widthSafetyFactor: Float,
        measureWidthPx: (String, Float) -> Float
    ): List<FittedLine> {
        if (lines.size < 2) return lines
        val last = lines.last()
        val prev = lines[lines.size - 2]
        if (last.text.indexOf(' ') >= 0) return lines

        val prevWords = prev.text.split(' ')
        if (prevWords.size < 3) return lines

        val lastW = measureWidthPx(last.text, fontSizePx)
        val prevW = measureWidthPx(prev.text, fontSizePx)
        if (lastW >= prevW * 0.38f) return lines

        val movedWord = prevWords.last()
        val newLastText = "$movedWord ${last.text}"
        val lastAvailW = (last.rightX - last.leftX) * widthSafetyFactor
        if (measureWidthPx(newLastText, fontSizePx) > lastAvailW) return lines

        val newPrevText = prevWords.dropLast(1).joinToString(" ")
        val out = lines.toMutableList()
        out[out.size - 2] = prev.copy(text = newPrevText)
        out[out.size - 1] = last.copy(text = newLastText)
        return out
    }

    private data class RefMetrics(
        val refDp: Float,
        val refHeightPx: Float,
        val gapPx: Float,
        val verseBottomLimitY: Float,
        val refBottomPaddingPx: Float,
        val curvedClearanceRadius: Float,
        val curvedRefEndY: Float,
        val refLeftX: Float,
        val refCenterX: Float,
        val refTopY: Float,
        val refBottomY: Float
    )

    private data class LayoutAttempt(
        val fittedLines: List<FittedLine>,
        val verseFontSizeDp: Float,
        val ref: RefMetrics,
        val usedTopY: Float,
        val usedBottomY: Float
    )
}
