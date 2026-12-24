package xyz.prognoslabs.app
import java.io.File
import org.junit.Assert.*
import org.junit.Test
class V1169Test {
 private fun source(p:String):String{val r=listOf(File("src/main/java/xyz/prognoslabs/app"),File("app/src/main/java/xyz/prognoslabs/app"),File("android-app/app/src/main/java/xyz/prognoslabs/app"));return r.map{File(it,p)}.first{it.exists()}.readText()}
 @Test fun version(){assertEquals("1.1.69",BuildConfig.VERSION_NAME);assertEquals(79,BuildConfig.VERSION_CODE)}
 @Test fun proGlass(){val s=source("ui/Screens.kt");val m=source("MainActivity.kt");val th=source("ui/Theme.kt");val d=source("ui/Design.kt")
  assertTrue(th.contains("4D3 Pro Glass"));assertTrue(th.contains("0xFFE9F0E6"))
  assertTrue(m.contains("floating glass nav"));assertTrue(m.contains("\"Speak\""))
  assertTrue(s.contains("Portfolio and markets"));assertTrue(s.contains("\"Linked\""))
  assertTrue(s.contains("\"Watchlist\""));assertTrue(s.contains("Slip ·"))
  assertTrue(s.contains("● LIVE"));assertTrue(d.contains("solid white card on glass"))}
}
