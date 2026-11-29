package com.haseen.guard.vision

import com.haseen.guard.policy.Sensitivity
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** NudeNet 320n classes, in the model's output order (its metadata `names`). */
enum class BodyPart {
    FEMALE_GENITALIA_COVERED, FACE_FEMALE, BUTTOCKS_EXPOSED, FEMALE_BREAST_EXPOSED, FEMALE_GENITALIA_EXPOSED,
    MALE_BREAST_EXPOSED, ANUS_EXPOSED, FEET_EXPOSED, BELLY_COVERED, FEET_COVERED, ARMPITS_COVERED,
    ARMPITS_EXPOSED, FACE_MALE, BELLY_EXPOSED, MALE_GENITALIA_EXPOSED, ANUS_COVERED, FEMALE_BREAST_COVERED,
    BUTTOCKS_COVERED,
}

/** Corners in model-input pixels (0..320). */
data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val area get() = max(0f, right - left) * max(0f, bottom - top)

    fun iou(o: Box): Float {
        val inter = max(0f, min(right, o.right) - max(left, o.left)) * max(0f, min(bottom, o.bottom) - max(top, o.top))
        val union = area + o.area - inter
        return if (union > 0f) inter / union else 0f
    }
}

data class Detection(val part: BodyPart, val score: Float, val box: Box)

/** Fitting the whole screen into the detector's square input without distortion. */
object Letterbox {
    /** Size of a [w] x [h] screen scaled so its long edge is [side]; the rest of the square is padding. */
    fun fit(w: Int, h: Int, side: Int): Pair<Int, Int> {
        val scale = side.toFloat() / max(w, h)
        return (w * scale).roundToInt().coerceIn(1, side) to (h * scale).roundToInt().coerceIn(1, side)
    }
}

/** Turns raw YOLOv8 output into detections. Pure, so it is unit-tested without a model. */
object YoloDecoder {
    /** Lowest score kept at all; also what the logs list. Same as NudeNet's own. */
    const val MIN_SCORE = 0.2f
    const val IOU = 0.45f

    /**
     * [rows] is the model's [1, 4 + classes, anchors] output without the batch: rows 0-3 are box centre x,
     * centre y, width and height, the rest are per-class scores (already sigmoid). Each anchor keeps only
     * its best class, as in NudeNet and Ultralytics.
     */
    fun decode(rows: Array<FloatArray>, minScore: Float = MIN_SCORE): List<Detection> {
        val parts = BodyPart.entries
        val classes = min(rows.size - 4, parts.size)
        if (classes <= 0) return emptyList()
        val anchors = rows[0].size
        val out = ArrayList<Detection>()
        for (a in 0 until anchors) {
            var best = 0
            var bestScore = rows[4][a]
            for (c in 1 until classes) {
                val s = rows[4 + c][a]
                if (s > bestScore) { best = c; bestScore = s }
            }
            if (bestScore < minScore) continue
            val cx = rows[0][a]; val cy = rows[1][a]; val hw = rows[2][a] / 2; val hh = rows[3][a] / 2
            out += Detection(parts[best], bestScore, Box(cx - hw, cy - hh, cx + hw, cy + hh))
        }
        return nms(out)
    }

    /**
     * Per-class non-maximum suppression, highest score first. Boxes of different classes never suppress
     * each other, so a covered-chest box can't hide an exposed one that overlaps it.
     */
    fun nms(detections: List<Detection>, iou: Float = IOU): List<Detection> {
        val kept = ArrayList<Detection>()
        for (d in detections.sortedByDescending { it.score }) {
            if (kept.none { it.part == d.part && it.box.iou(d.box) > iou }) kept += d
        }
        return kept
    }
}

/**
 * What one scan found: every detection at or above [YoloDecoder.MIN_SCORE]. Only exposed explicit parts
 * count toward a block (plus covered genitals or buttocks in Strict). Faces, male chests, bellies, feet and
 * armpits are found by the model but never flag, since they're in ordinary photos of people.
 */
class Scores(detections: List<Detection>) {
    val detections = detections.sortedByDescending { it.score }

    /** Highest score of any class, for logs. */
    val top: Detection? get() = detections.firstOrNull()

    /** Highest score among the exposed explicit parts; drives near misses and the archive. */
    val explicit: Float get() = detections.filter { it.part in EXPLICIT }.maxOfOrNull { it.score } ?: 0f

    /** The highest-scoring detection that meets its threshold at [s], if any. */
    fun trigger(s: Sensitivity): Detection? {
        val limits = THRESHOLDS.getValue(s)
        return detections.firstOrNull { d -> limits[d.part]?.let { d.score >= it } == true }
    }

    fun isFlagged(s: Sensitivity) = trigger(s) != null

    /** The rule each level applies, in words, for logs. Built from [THRESHOLDS], so it always matches. */
    fun ruleText(s: Sensitivity) = THRESHOLDS.getValue(s).entries.joinToString(", ", prefix = "any of ") { (p, t) ->
        "${p.name} ≥ ${two(t)}"
    }

    /** Top class, its confidence, the explicit score and every detection, two decimals, for the diagnostics log. */
    fun toLog(): Map<String, String> = mapOf(
        "topClass" to (top?.part?.name ?: "none"),
        "confidence" to two(top?.score ?: 0f),
        "explicit" to two(explicit),
        "detections" to detections.joinToString(", ") { "${it.part.name} ${two(it.score)}" }.ifEmpty { "none" },
    )

    companion object {
        val EXPLICIT = setOf(
            BodyPart.FEMALE_GENITALIA_EXPOSED, BodyPart.MALE_GENITALIA_EXPOSED, BodyPart.FEMALE_BREAST_EXPOSED,
            BodyPart.ANUS_EXPOSED, BodyPart.BUTTOCKS_EXPOSED,
        )

        // Tuned on real false alarms from Instagram and Facebook (clothed people, faces, shirtless men) and game
        // art. MALE_GENITALIA_EXPOSED misfires most, up to 0.64 on ordinary Facebook posts, so it needs more.
        // NudeNet's own explicit sample scores 0.64-0.85 on its exposed parts; a real Firefox hit scored 0.86.
        /** Per-class confidence needed to flag a scan. Classes not listed never flag at that level. */
        val THRESHOLDS: Map<Sensitivity, Map<BodyPart, Float>> = mapOf(
            Sensitivity.RELAXED to mapOf(
                BodyPart.FEMALE_GENITALIA_EXPOSED to 0.70f, BodyPart.MALE_GENITALIA_EXPOSED to 0.80f,
                BodyPart.ANUS_EXPOSED to 0.70f,
            ),
            Sensitivity.BALANCED to mapOf(
                BodyPart.FEMALE_GENITALIA_EXPOSED to 0.55f, BodyPart.MALE_GENITALIA_EXPOSED to 0.75f,
                BodyPart.ANUS_EXPOSED to 0.55f, BodyPart.FEMALE_BREAST_EXPOSED to 0.55f,
                BodyPart.BUTTOCKS_EXPOSED to 0.60f,
            ),
            Sensitivity.STRICT to mapOf(
                BodyPart.FEMALE_GENITALIA_EXPOSED to 0.40f, BodyPart.MALE_GENITALIA_EXPOSED to 0.65f,
                BodyPart.ANUS_EXPOSED to 0.40f, BodyPart.FEMALE_BREAST_EXPOSED to 0.40f,
                BodyPart.BUTTOCKS_EXPOSED to 0.45f,
                BodyPart.FEMALE_GENITALIA_COVERED to 0.60f, BodyPart.BUTTOCKS_COVERED to 0.65f,
            ),
        )

        private fun two(f: Float) = String.format(Locale.ROOT, "%.2f", f)
    }
}

/**
 * Gaze protection (غض البصر): which parts of the screen to cover for images that aren't nudity but still
 * aren't for looking at. Pure, so it is unit-tested. Boxes are in model-input pixels like [Detection.box].
 */
object Gaze {
    /** Per-class confidence that makes a detection a reason to cover, at each level. */
    val TRIGGERS: Map<com.haseen.guard.policy.GazeLevel, Map<BodyPart, Float>> = run {
        val modest = mapOf(
            BodyPart.FEMALE_BREAST_COVERED to 0.50f, BodyPart.BUTTOCKS_COVERED to 0.55f,
            BodyPart.FEMALE_GENITALIA_COVERED to 0.45f,
            // Nudity that wasn't certain enough to close the app is still covered.
            BodyPart.FEMALE_BREAST_EXPOSED to 0.30f, BodyPart.BUTTOCKS_EXPOSED to 0.30f,
            BodyPart.FEMALE_GENITALIA_EXPOSED to 0.30f, BodyPart.ANUS_EXPOSED to 0.30f,
            BodyPart.MALE_GENITALIA_EXPOSED to 0.45f,
        )
        val strict = modest + mapOf(
            BodyPart.FEMALE_BREAST_COVERED to 0.38f, BodyPart.BUTTOCKS_COVERED to 0.42f,
            BodyPart.FEMALE_GENITALIA_COVERED to 0.35f,
            BodyPart.BELLY_EXPOSED to 0.45f, BodyPart.ARMPITS_EXPOSED to 0.50f,
        )
        val all = strict + mapOf(BodyPart.FACE_FEMALE to 0.45f)
        mapOf(
            com.haseen.guard.policy.GazeLevel.OFF to emptyMap(),
            com.haseen.guard.policy.GazeLevel.MODEST to modest,
            com.haseen.guard.policy.GazeLevel.STRICT to strict,
            com.haseen.guard.policy.GazeLevel.ALL_WOMEN to all,
        )
    }

    /** Classes that only count when a woman is in the picture (men's bare stomachs and armpits are fine). */
    private val NEEDS_WOMAN = setOf(BodyPart.BELLY_EXPOSED, BodyPart.ARMPITS_EXPOSED)
    private val WOMAN_SIGNS = setOf(
        BodyPart.FACE_FEMALE, BodyPart.FEMALE_BREAST_COVERED, BodyPart.FEMALE_BREAST_EXPOSED,
        BodyPart.FEMALE_GENITALIA_COVERED, BodyPart.FEMALE_GENITALIA_EXPOSED,
    )

    /**
     * The regions to cover: each trigger grouped with the nearby parts of the same person, then grown so
     * the whole figure is hidden, not just one part. [side] is the model input size, used to clamp.
     */
    fun regions(scores: Scores, level: com.haseen.guard.policy.GazeLevel, side: Int): List<Box> {
        val limits = TRIGGERS.getValue(level)
        if (limits.isEmpty()) return emptyList()
        val all = scores.detections
        val woman = all.any { it.part in WOMAN_SIGNS && it.score >= 0.35f }
        val triggers = all.filter { d ->
            val t = limits[d.part] ?: return@filter false
            d.score >= t && (d.part !in NEEDS_WOMAN || woman)
        }
        if (triggers.isEmpty()) return emptyList()
        // Grow each trigger to roughly a person's size, then merge whatever overlaps.
        val grown = triggers.map { grow(it.box, 1.6f, side) }.toMutableList()
        val people = all.filter { it.score >= 0.3f && it.part != BodyPart.FACE_MALE }
        var merged = true
        while (merged) {
            merged = false
            loop@ for (i in grown.indices) for (j in i + 1 until grown.size) {
                if (grown[i].intersects(grown[j])) {
                    grown[i] = grown[i].union(grown[j]); grown.removeAt(j); merged = true; break@loop
                }
            }
        }
        return grown.map { region ->
            // The same person's face and other parts are usually within a couple of box sizes of the trigger.
            val reach = grow(region, 2.5f, side)
            people.filter { reach.intersects(it.box) }.fold(region) { acc, d -> acc.union(d.box) }.let { grow(it, 1.15f, side) }
        }
    }

    private fun grow(b: Box, factor: Float, side: Int): Box {
        val cx = (b.left + b.right) / 2; val cy = (b.top + b.bottom) / 2
        val hw = (b.right - b.left) * factor / 2; val hh = (b.bottom - b.top) * factor / 2
        return Box((cx - hw).coerceAtLeast(0f), (cy - hh).coerceAtLeast(0f), (cx + hw).coerceAtMost(side.toFloat()), (cy + hh).coerceAtMost(side.toFloat()))
    }

    private fun Box.intersects(o: Box) = left < o.right && o.left < right && top < o.bottom && o.top < bottom
    private fun Box.union(o: Box) = Box(min(left, o.left), min(top, o.top), max(right, o.right), max(bottom, o.bottom))
}
