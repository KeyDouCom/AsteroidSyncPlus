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

    val ShoppingBag: ImageVector by lazy {
        icon("ShoppingBag") {
            stroke("M 6 2 L 3 6 L 3 20 C 3 21.1 3.9 22 5 22 L 19 22 C 20.1 22 21 21.1 21 20 L 21 6 L 18 2 Z")
            stroke("M 3 6 L 21 6")
            stroke("M 16 10 C 16 12.2 14.2 14 12 14 C 9.8 14 8 12.2 8 10")
        }
    }

    val Layers: ImageVector by lazy {
        icon("Layers") {
            stroke("M 4 4 L 16 4 L 16 16 L 4 16 Z")
            stroke("M 8 20 L 20 20 L 20 8")
        }
    }

    val Plug: ImageVector by lazy {
        icon("Plug") {
            stroke("M 12 22 L 12 17")
            stroke("M 9 8 L 9 2")
            stroke("M 15 8 L 15 2")
            stroke("M 6 8 L 18 8 L 18 12 C 18 15.3 15.3 18 12 18 C 8.7 18 6 15.3 6 12 Z")
        }
    }

    val Grid: ImageVector by lazy {
        icon("Grid") {
            stroke("M 3 3 L 10 3 L 10 10 L 3 10 Z")
            stroke("M 14 3 L 21 3 L 21 10 L 14 10 Z")
            stroke("M 3 14 L 10 14 L 10 21 L 3 21 Z")
            stroke("M 14 14 L 21 14 L 21 21 L 14 21 Z")
        }
    }

    val Sun: ImageVector by lazy {
        icon("Sun") {
            stroke("M 12 8 C 14.2 8 16 9.8 16 12 C 16 14.2 14.2 16 12 16 C 9.8 16 8 14.2 8 12 C 8 9.8 9.8 8 12 8")
            stroke("M 12 2 L 12 4")
            stroke("M 12 20 L 12 22")
            stroke("M 2 12 L 4 12")
            stroke("M 20 12 L 22 12")
            stroke("M 4.9 4.9 L 6.3 6.3")
            stroke("M 17.7 17.7 L 19.1 19.1")
            stroke("M 19.1 4.9 L 17.7 6.3")
            stroke("M 6.3 17.7 L 4.9 19.1")
        }
    }

    val Activity: ImageVector by lazy {
        icon("Activity") {
            stroke("M 22 12 L 18 12 L 15 21 L 9 3 L 6 12 L 2 12")
        }
    }

    val Wrench: ImageVector by lazy {
        icon("Wrench") {
            stroke("M 14.7 6.3 L 16.3 7.9 L 20.1 4.1 C 21.5 7 20.4 10.5 17.5 11.9 C 15.8 12.7 13.8 12.6 12.2 11.7 L 5.3 18.6 C 4.5 19.4 3.2 19.4 2.4 18.6 C 1.6 17.8 1.6 16.5 2.4 15.7 L 9.3 8.8 C 8.4 7.2 8.3 5.2 9.1 3.5 C 10.5 0.6 14 1.7 16.9 3.1 Z")
        }
    }

    val Gamepad: ImageVector by lazy {
        icon("Gamepad") {
            stroke("M 4 7 L 20 7 C 21.1 7 22 7.9 22 9 L 22 15 C 22 16.1 21.1 17 20 17 L 4 17 C 2.9 17 2 16.1 2 15 L 2 9 C 2 7.9 2.9 7 4 7 Z")
            stroke("M 6 12 L 10 12")
            stroke("M 8 10 L 8 14")
            stroke("M 15 13 L 15.1 13")
            stroke("M 18 11 L 18.1 11")
        }
    }

    val Image: ImageVector by lazy {
        icon("Image") {
            stroke("M 3 5 C 3 3.9 3.9 3 5 3 L 19 3 C 20.1 3 21 3.9 21 5 L 21 19 C 21 20.1 20.1 21 19 21 L 5 21 C 3.9 21 3 20.1 3 19 Z")
            stroke("M 8.5 7 C 9.3 7 10 7.7 10 8.5 C 10 9.3 9.3 10 8.5 10 C 7.7 10 7 9.3 7 8.5 C 7 7.7 7.7 7 8.5 7")
            stroke("M 21 15 L 16 10 L 5 21")
        }
    }

    val Cpu: ImageVector by lazy {
        icon("Cpu") {
            stroke("M 5 5 L 19 5 L 19 19 L 5 19 Z")
            stroke("M 9 9 L 15 9 L 15 15 L 9 15 Z")
            stroke("M 9 2 L 9 5")
            stroke("M 15 2 L 15 5")
            stroke("M 9 19 L 9 22")
            stroke("M 15 19 L 15 22")
            stroke("M 2 9 L 5 9")
            stroke("M 2 15 L 5 15")
            stroke("M 19 9 L 22 9")
            stroke("M 19 15 L 22 15")
        }
    }

    val Wifi: ImageVector by lazy {
        icon("Wifi") {
            stroke("M 5 12.5 C 8.8 9.2 15.2 9.2 19 12.5")
            stroke("M 8.5 16 C 10.5 14.3 13.5 14.3 15.5 16")
            stroke("M 12 19.5 L 12.1 19.5")
        }
    }

    val Usb: ImageVector by lazy {
        icon("Usb") {
            stroke("M 12 2 L 12 20")
            stroke("M 9 5 L 12 2 L 15 5")
            stroke("M 12 14 L 7 10 L 7 7")
            stroke("M 12 11 L 17 8 L 17 6")
        }
    }

    val ExternalLink: ImageVector by lazy {
        icon("ExternalLink") {
            stroke("M 15 3 L 21 3 L 21 9")
            stroke("M 10 14 L 21 3")
            stroke("M 18 13 L 18 19 C 18 20.1 17.1 21 16 21 L 5 21 C 3.9 21 3 20.1 3 19 L 3 8 C 3 6.9 3.9 6 5 6 L 11 6")
        }
    }

    val Monitor: ImageVector by lazy {
        icon("Monitor") {
            stroke("M 2 4 L 22 4 L 22 17 L 2 17 Z")
            stroke("M 8 21 L 16 21")
            stroke("M 12 17 L 12 21")
        }
    }

    val Star: ImageVector by lazy {
        icon("Star") {
            stroke("M 12 2 L 15.1 8.3 L 22 9.3 L 17 14.1 L 18.2 21 L 12 17.8 L 5.8 21 L 7 14.1 L 2 9.3 L 8.9 8.3 Z")
        }
    }

    val Snowflake: ImageVector by lazy {
        icon("Snowflake") {
            stroke("M 12 2 L 12 22")
            stroke("M 2 12 L 22 12")
            stroke("M 4.9 4.9 L 19.1 19.1")
            stroke("M 19.1 4.9 L 4.9 19.1")
        }
    }

    val Gem: ImageVector by lazy {
        icon("Gem") {
            stroke("M 6 3 L 18 3 L 22 9 L 12 22 L 2 9 Z")
            stroke("M 2 9 L 22 9")
        }
    }
}
