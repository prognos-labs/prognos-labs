package xyz.prognoslabs.app

import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v1.1.55: exact logo smaller in the safe zone, lime field, no mask crop. */
class V1155IconSizeTest {

    @Test
    fun versionIs1155Code65() {
        assertEquals(65, BuildConfig.VERSION_CODE)
        assertEquals("1.1.55", BuildConfig.VERSION_NAME)
    }

    @Test
    fun generatorPinsMarkHeightAt42PercentOfEveryCanvas() {
        val script = findFile("android-app/make-launcher-icon.py", "../make-launcher-icon.py")
            .readText()
        assertTrue(script.contains("MARK_HEIGHT_FRACTION = 0.42"))
        assertEquals(3, script.split("size * MARK_HEIGHT_FRACTION").size - 1)
        assertTrue(!script.contains("size * 0.58"))
        assertTrue(!script.contains("size * 0.64"))
        assertTrue(!script.contains("size * 0.68"))
        assertTrue(script.contains("LIME = (200, 245, 66)"))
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
                val file = findFile(
                    "android-app/app/src/main/res/" + rel,
                    "src/main/res/" + rel
                )
                val image = ImageIO.read(file)
                assertTrue(rel + " must decode", image != null)
                assertEquals(rel + " must be square", image.width, image.height)
                var minX = image.width; var minY = image.height; var maxX = -1; var maxY = -1
                for (y in 0 until image.height) {
                    for (x in 0 until image.width) {
                        val argb = image.getRGB(x, y)
                        val alpha = argb ushr 24 and 0xFF
                        val r = argb ushr 16 and 0xFF
                        val g = argb ushr 8 and 0xFF
                        val b = argb and 0xFF
                        if (alpha > 128 && r + g + b < 300) {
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
                assertTrue(rel + " mark must stay inside circle/squircle safe zone",
                    widthFraction < 0.38 && minX > image.width * 0.28 &&
                        minY > image.height * 0.25 &&
                        maxX < image.width * 0.72 && maxY < image.height * 0.75)
                val cornerAlpha = image.getRGB(0, 0) ushr 24 and 0xFF
                if (kind == "ic_launcher.png") {
                    val corner = image.getRGB(0, 0)
                    assertEquals(rel + " lime corner R", 200, corner ushr 16 and 0xFF)
                    assertEquals(rel + " lime corner G", 245, corner ushr 8 and 0xFF)
                    assertEquals(rel + " lime corner B", 66, corner and 0xFF)
                } else {
                    assertTrue(rel + " corner must be transparent for masking", cornerAlpha < 16)
                }
            }
        }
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
