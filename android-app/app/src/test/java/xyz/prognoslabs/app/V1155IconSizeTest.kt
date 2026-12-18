package xyz.prognoslabs.app

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.Inflater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.1.55: exact logo smaller in the safe zone, lime field, no mask crop. */
class V1155IconSizeTest {

    @Test
    fun versionIs1155Code65() {
        assertEquals(68, BuildConfig.VERSION_CODE)
        assertEquals("1.1.58", BuildConfig.VERSION_NAME)
    }

    @Test
    fun generatorPinsMarkHeightAt42PercentOfEveryCanvas() {
        val script = findFile("android-app/make-launcher-icon.py", "../make-launcher-icon.py").readText()
        assertTrue(script.contains("MARK_HEIGHT_FRACTION = 0.42"))
        assertTrue(script.split("size * MARK_HEIGHT_FRACTION").size - 1 == 3)
        assertTrue(!script.contains("size * 0.58"))
        assertTrue(!script.contains("size * 0.64"))
        assertTrue(!script.contains("size * 0.68"))
        assertTrue(script.contains("LIME = (200, 245, 66"))
    }

    @Test
    fun adaptiveIconUsesLimeBackgroundAndExactLogoForeground() {
        val bg = findFile(
            "android-app/app/src/main/res/drawable/ic_launcher_background.xml",
            "src/main/res/drawable/ic_launcher_background.xml"
        ).readText()
        assertTrue(bg.contains("#C8F542"))
        for (name in listOf("ic_launcher.xml", "ic_launcher_round.xml")) {
            val xml = findFile(
                "android-app/app/src/main/res/mipmap-anydpi-v26/" + name,
                "src/main/res/mipmap-anydpi-v26/" + name
            ).readText()
            assertTrue(xml.contains("@drawable/ic_launcher_background"))
            assertTrue(xml.contains("@mipmap/ic_launcher_foreground"))
        }
        val manifest = findFile(
            "android-app/app/src/main/AndroidManifest.xml",
            "src/main/AndroidManifest.xml"
        ).readText()
        assertTrue(manifest.contains("android:icon=\"@mipmap/ic_launcher\""))
        assertTrue(manifest.contains("android:roundIcon=\"@mipmap/ic_launcher_round\""))
    }

    @Test
    fun everyDensityMarkIsAbout42PercentHighWithSafePadding() {
        val densities = listOf("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi")
        val kinds = listOf("ic_launcher.png", "ic_launcher_round.png", "ic_launcher_foreground.png")
        for (density in densities) {
            for (kind in kinds) {
                val rel = "mipmap-" + density + "/" + kind
                val image = decodePng(findFile(
                    "android-app/app/src/main/res/" + rel,
                    "src/main/res/" + rel
                ))
                assertTrue(rel + " must be square", image.width == image.height)
                var minX = image.width; var minY = image.height; var maxX = -1; var maxY = -1
                for (y in 0 until image.height) {
                    for (x in 0 until image.width) {
                        val i = (y * image.width + x) * 4
                        val r = image.rgba[i]; val g = image.rgba[i + 1]
                        val b = image.rgba[i + 2]; val a = image.rgba[i + 3]
                        if (a > 128 && r + g + b < 300) {
                            if (x < minX) minX = x
                            if (y < minY) minY = y
                            if (x > maxX) maxX = x
                            if (y > maxY) maxY = y
                        }
                    }
                }
                assertTrue(rel + " must contain the dark logo mark", maxX >= 0)
                val heightFraction = (maxY - minY + 1).toDouble() / image.height
                val widthFraction = (maxX - minX + 1).toDouble() / image.width
                assertTrue(
                    rel + " mark height fraction " + heightFraction + " must be about 0.42",
                    heightFraction in 0.38..0.46
                )
                assertTrue(
                    rel + " mark must stay inside circle/squircle safe zone",
                    widthFraction < 0.38 && minX > image.width * 0.28 &&
                        minY > image.height * 0.25 &&
                        maxX < image.width * 0.72 && maxY < image.height * 0.75
                )
                if (kind == "ic_launcher.png") {
                    assertTrue(rel + " lime corner", image.rgba[0] == 200 &&
                        image.rgba[1] == 245 && image.rgba[2] == 66 && image.rgba[3] == 255)
                } else {
                    assertTrue(rel + " corner must be transparent for masking", image.rgba[3] < 16)
                }
            }
        }
    }

    private class Png(val width: Int, val height: Int, val rgba: IntArray)

    /** Minimal 8-bit RGBA PNG decoder (javax.imageio is not on the Android classpath). */
    private fun decodePng(file: File): Png {
        val bytes = file.readBytes()
        assertTrue("PNG signature", bytes.size > 8 && bytes[1] == 'P'.code.toByte())
        var width = 0; var height = 0; var bitDepth = 0; var colourType = 0
        val idat = ByteArrayOutputStream()
        var offset = 8
        while (offset + 12 <= bytes.size) {
            val length = intAt(bytes, offset)
            val type = String(bytes, offset + 4, 4, Charsets.US_ASCII)
            val data = offset + 8
            when (type) {
                "IHDR" -> {
                    width = intAt(bytes, data); height = intAt(bytes, data + 4)
                    bitDepth = bytes[data + 8].toInt(); colourType = bytes[data + 9].toInt()
                }
                "IDAT" -> idat.write(bytes, data, length)
                "IEND" -> offset = bytes.size
            }
            offset += 12 + length
        }
        assertTrue("8-bit RGBA PNG expected", bitDepth == 8 && colourType == 6 && width > 0)
        val stride = width * 4
        val raw = ByteArray(height * (stride + 1))
        val inflater = Inflater()
        inflater.setInput(idat.toByteArray())
        val produced = inflater.inflate(raw)
        inflater.end()
        assertTrue("inflated PNG size", produced == raw.size)
        val rgba = IntArray(width * height * 4)
        var previous = IntArray(stride)
        for (y in 0 until height) {
            val filter = raw[y * (stride + 1)].toInt() and 0xFF
            val row = IntArray(stride)
            for (i in 0 until stride) {
                val value = raw[y * (stride + 1) + 1 + i].toInt() and 0xFF
                val left = if (i >= 4) row[i - 4] else 0
                val up = previous[i]
                val upLeft = if (i >= 4) previous[i - 4] else 0
                val predictor = when (filter) {
                    0 -> 0
                    1 -> left
                    2 -> up
                    3 -> (left + up) / 2
                    4 -> paeth(left, up, upLeft)
                    else -> throw AssertionError("PNG filter " + filter)
                }
                row[i] = (value + predictor) and 0xFF
            }
            System.arraycopy(row, 0, rgba, y * stride, stride)
            previous = row
        }
        return Png(width, height, rgba)
    }

    private fun paeth(a: Int, b: Int, c: Int): Int {
        val p = a + b - c
        val pa = kotlin.math.abs(p - a)
        val pb = kotlin.math.abs(p - b)
        val pc = kotlin.math.abs(p - c)
        return if (pa <= pb && pa <= pc) a else if (pb <= pc) b else c
    }

    private fun intAt(bytes: ByteArray, offset: Int): Int {
        return ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)
    }

    private fun findFile(vararg candidates: String): File {
        var dir: File? = File(".").canonicalFile
        while (dir != null) {
            for (candidate in candidates) {
                val file = File(dir, candidate)
                if (file.isFile) return file
            }
            dir = dir.parentFile
        }
        throw AssertionError("missing file: " + candidates.joinToString())
    }
}
