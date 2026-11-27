package ao.ceramica.ocorrencias.ui

import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** The prototype's line icons (24 × 24, 2 px stroke), from the same SVG paths. */
object Icon {
    private fun stroke(name: String, vararg paths: String, width: Float = 2f) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        for (d in paths) {
            addPath(
                PathParser().parsePathString(d).toNodes(),
                stroke = SolidColor(androidx.compose.ui.graphics.Color.Black),
                strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()

    private fun circle(cx: Float, cy: Float, r: Float) = "M${cx - r},$cy a$r,$r 0 1,0 ${2 * r},0 a$r,$r 0 1,0 ${-2 * r},0"
    private fun rect(x: Float, y: Float, w: Float, h: Float, r: Float) =
        "M${x + r},$y h${w - 2 * r} a$r,$r 0 0 1 $r,$r v${h - 2 * r} a$r,$r 0 0 1 -$r,$r h-${w - 2 * r} a$r,$r 0 0 1 -$r,-$r v-${h - 2 * r} a$r,$r 0 0 1 $r,-$r z"

    val search = stroke("search", circle(11f, 11f, 6.5f), "m16 16 4.5 4.5")
    val close = stroke("close", "M6 6l12 12M18 6 6 18")
    val back = stroke("back", "M19 12H5m6-6-6 6 6 6")
    val check = stroke("check", "m5 12.5 4.5 4.5L19 7.5")
    val more = stroke("more", "M12 5.5h.01M12 12h.01M12 18.5h.01", width = 3.2f)
    val camera = stroke("camera", "M14.5 4h-5L7 7H4a2 2 0 0 0-2 2v9a2 2 0 0 0 2 2h16a2 2 0 0 0 2-2V9a2 2 0 0 0-2-2h-3z", circle(12f, 13f, 3.5f))
    val pencil = stroke("pencil", "M16.5 3.5a2.1 2.1 0 0 1 3 3L8 18l-4 1 1-4z")
    val chevron = stroke("chevron", "m9 6 6 6-6 6")
    val minus = stroke("minus", "M5 12h14")
    val plus = stroke("plus", "M12 5v14M5 12h14")
    val image = stroke("image", rect(3f, 4f, 18f, 16f, 2f), circle(9f, 10f, 2f), "m21 16-5-5-9 9")
    val cloud = stroke("cloud", "M7 18.5a4.5 4.5 0 0 1-.6-8.96A6 6 0 0 1 18 11a3.75 3.75 0 0 1-.5 7.5z", "m9.5 13.5 2 2 3.5-3.5")
    val cloudOff = stroke("cloudOff", "M7 18.5a4.5 4.5 0 0 1-.6-8.96A6 6 0 0 1 18 11a3.75 3.75 0 0 1-.5 7.5z", "M3 3l18 18")
    val people = stroke("people", circle(9f, 8f, 3.5f), "M2.5 20a6.5 6.5 0 0 1 13 0", circle(17f, 9f, 2.5f), "M16 14.5a5 5 0 0 1 5.5 5")
    val mic = stroke("mic", rect(9f, 2.5f, 6f, 12f, 3f), "M5 11a7 7 0 0 0 14 0M12 18v3.5")
    val stop = stroke("stop", rect(6f, 6f, 12f, 12f, 2f))
    val play = stroke("play", "M7 4.5v15l12.5-7.5z")
    val pause = stroke("pause", "M8 5v14M16 5v14", width = 3f)
    val download = stroke("download", "M12 4v11m-5-5 5 5 5-5M5 20h14")
    val trash = stroke("trash", "M4 7h16M10 11v6M14 11v6M5.5 7l1 12a2 2 0 0 0 2 1.8h7a2 2 0 0 0 2-1.8l1-12M9 7V4.5a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1V7")
    val clock = stroke("clock", circle(12f, 12f, 8.5f), "M12 7.5V12l3 2")
    val info = stroke("info", circle(12f, 12f, 8.5f), "M12 11v5.5M12 7.5h.01")
}
