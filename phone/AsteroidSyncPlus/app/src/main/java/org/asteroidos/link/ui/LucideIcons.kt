package org.asteroidos.link.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

object LucideIcons {
    private fun icon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector {
        return ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply(block).build()
    }

    private fun ImageVector.Builder.stroke(pathData: String) {
        path(
            stroke = SolidColor(Color.White),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        ) {
            val tokens = pathData.trim().split(Regex("[\\s,]+"))
            var i = 0
            var cmd = ' '
            while (i < tokens.size) {
                val t = tokens[i]
                if (t.length == 1 && t[0].isLetter()) {
                    cmd = t[0]
                    i++
                    if (cmd == 'Z' || cmd == 'z') {
                        close()
                        continue
                    }
                }
                when (cmd) {
                    'M' -> { moveTo(tokens[i].toFloat(), tokens[i + 1].toFloat()); i += 2; cmd = 'L' }
                    'L' -> { lineTo(tokens[i].toFloat(), tokens[i + 1].toFloat()); i += 2 }
                    'H' -> { horizontalLineTo(tokens[i].toFloat()); i += 1 }
                    'V' -> { verticalLineTo(tokens[i].toFloat()); i += 1 }
                    'C' -> {
                        curveTo(
                            tokens[i].toFloat(), tokens[i + 1].toFloat(),
                            tokens[i + 2].toFloat(), tokens[i + 3].toFloat(),
                            tokens[i + 4].toFloat(), tokens[i + 5].toFloat()
                        )
                        i += 6
                    }
                    'Q' -> {
                        quadTo(
                            tokens[i].toFloat(), tokens[i + 1].toFloat(),
                            tokens[i + 2].toFloat(), tokens[i + 3].toFloat()
                        )
                        i += 4
                    }
                    else -> i++
                }
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        icon("ChevronRight") { stroke("M 9 18 L 15 12 L 9 6") }
    }

    val ChevronLeft: ImageVector by lazy {
        icon("ChevronLeft") { stroke("M 15 18 L 9 12 L 15 6") }
    }

    val Check: ImageVector by lazy {
        icon("Check") { stroke("M 20 6 L 9 17 L 4 12") }
    }

    val RefreshCw: ImageVector by lazy {
        icon("RefreshCw") {
            stroke("M 21 12 C 21 16.97 16.97 21 12 21 C 7.03 21 3 16.97 3 12 C 3 7.03 7.03 3 12 3 C 14.52 3 16.93 4 18.74 5.74 L 21 8")
            stroke("M 21 3 L 21 8 L 16 8")
        }
    }

    val Bell: ImageVector by lazy {
        icon("Bell") {
            stroke("M 18 8 C 18 4.69 15.31 2 12 2 C 8.69 2 6 4.69 6 8 C 6 15 3 17 3 17 L 21 17 C 21 17 18 15 18 8")
            stroke("M 13.73 21 C 13.38 21.6 12.73 22 12 22 C 11.27 22 10.62 21.6 10.27 21")
        }
    }

    val Radio: ImageVector by lazy {
        icon("Radio") {
            stroke("M 12 10 C 13.1 10 14 10.9 14 12 C 14 13.1 13.1 14 12 14 C 10.9 14 10 13.1 10 12 C 10 10.9 10.9 10 12 10")
            stroke("M 16.24 7.76 C 18.58 10.1 18.58 13.9 16.24 16.24")
            stroke("M 7.76 16.24 C 5.42 13.9 5.42 10.1 7.76 7.76")
            stroke("M 19.07 4.93 C 22.98 8.84 22.98 15.16 19.07 19.07")
            stroke("M 4.93 19.07 C 1.02 15.16 1.02 8.84 4.93 4.93")
        }
    }

    val Smartphone: ImageVector by lazy {
        icon("Smartphone") {
            stroke("M 7 2 L 17 2 C 18.1 2 19 2.9 19 4 L 19 20 C 19 21.1 18.1 22 17 22 L 7 22 C 5.9 22 5 21.1 5 20 L 5 4 C 5 2.9 5.9 2 7 2 Z")
            stroke("M 12 18 L 12.01 18")
        }
    }

    val Settings: ImageVector by lazy {
        icon("Settings") {
            stroke("M 12 9 C 13.66 9 15 10.34 15 12 C 15 13.66 13.66 15 12 15 C 10.34 15 9 13.66 9 12 C 9 10.34 10.34 9 12 9")
            stroke("M 12 2 L 12 5")
            stroke("M 12 19 L 12 22")
            stroke("M 4.93 4.93 L 7.05 7.05")
            stroke("M 16.95 16.95 L 19.07 19.07")
            stroke("M 2 12 L 5 12")
            stroke("M 19 12 L 22 12")
            stroke("M 4.93 19.07 L 7.05 16.95")
            stroke("M 16.95 7.05 L 19.07 4.93")
        }
    }

    val MoreVertical: ImageVector by lazy {
        icon("MoreVertical") {
            stroke("M 12 5 L 12.01 5")
            stroke("M 12 12 L 12.01 12")
            stroke("M 12 19 L 12.01 19")
        }
    }

    val Search: ImageVector by lazy {
        icon("Search") {
            stroke("M 11 3 C 15.42 3 19 6.58 19 11 C 19 15.42 15.42 19 11 19 C 6.58 19 3 15.42 3 11 C 3 6.58 6.58 3 11 3")
            stroke("M 21 21 L 16.65 16.65")
        }
    }

    val Camera: ImageVector by lazy {
        icon("Camera") {
            stroke("M 4 7 L 7 7 L 9 4 L 15 4 L 17 7 L 20 7 C 21.1 7 22 7.9 22 9 L 22 18 C 22 19.1 21.1 20 20 20 L 4 20 C 2.9 20 2 19.1 2 18 L 2 9 C 2 7.9 2.9 7 4 7 Z")
            stroke("M 12 10 C 13.66 10 15 11.34 15 13 C 15 14.66 13.66 16 12 16 C 10.34 16 9 14.66 9 13 C 9 11.34 10.34 10 12 10")
        }
    }

    val Power: ImageVector by lazy {
        icon("Power") {
            stroke("M 18.36 6.64 C 21.88 10.16 21.88 15.86 18.36 19.38 C 14.84 22.9 9.14 22.9 5.62 19.38 C 2.1 15.86 2.1 10.16 5.62 6.64")
            stroke("M 12 2 L 12 12")
        }
    }

    val Clock: ImageVector by lazy {
        icon("Clock") {
            stroke("M 12 2 C 17.52 2 22 6.48 22 12 C 22 17.52 17.52 22 12 22 C 6.48 22 2 17.52 2 12 C 2 6.48 6.48 2 12 2")
            stroke("M 12 6 L 12 12 L 16 14")
        }
    }

    val Send: ImageVector by lazy {
        icon("Send") {
            stroke("M 22 2 L 11 13")
            stroke("M 22 2 L 15 22 L 11 13 L 2 9 L 22 2 Z")
        }
    }

    val Eye: ImageVector by lazy {
        icon("Eye") {
            stroke("M 2 12 C 4.5 7 8 5 12 5 C 16 5 19.5 7 22 12 C 19.5 17 16 19 12 19 C 8 19 4.5 17 2 12 Z")
            stroke("M 12 9 C 13.66 9 15 10.34 15 12 C 15 13.66 13.66 15 12 15 C 10.34 15 9 13.66 9 12 C 9 10.34 10.34 9 12 9")
        }
    }

    val EyeOff: ImageVector by lazy {
        icon("EyeOff") {
            stroke("M 2 12 C 4.5 7 8 5 12 5 C 16 5 19.5 7 22 12 C 19.5 17 16 19 12 19 C 8 19 4.5 17 2 12 Z")
            stroke("M 3 3 L 21 21")
        }
    }
}
