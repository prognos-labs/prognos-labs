package xyz.prognoslabs.app
import java.io.File
import org.junit.Assert.*
import org.junit.Test
class V1169Test {
 private fun source(p:String):String{val r=listOf(File("src/main/java/xyz/prognoslabs/app"),File("app/src/main/java/xyz/prognoslabs/app"),File("android-app/app/src/main/java/xyz/prognoslabs/app"));return r.map{File(it,p)}.first{it.exists()}.readText()}
 @Test fun version(){assertEquals("1.1.70",BuildConfig.VERSION_NAME);assertEquals(80, BuildConfig.VERSION_CODE)}
 @Test fun proGlass(){val s=source("ui/Screens.kt");val m=source("MainActivity.kt");val th=source("ui/Theme.kt");val d=source("ui/Design.kt")
  assertTrue(th.contains("B3 Editorial Pro"));assertTrue(th.contains("0xFFF3F5F0"))
  assertTrue(m.contains("white nav pill"));assertTrue(m.contains("\"Speak\""))
  assertTrue(s.contains("Trade by voice"));assertTrue(s.contains("WalletHeaderChip(vm, onLime = true)"))
  assertTrue(s.contains("\"Watchlist\""));assertTrue(s.contains("Slip ·"))
  assertTrue(s.contains("● LIVE"));assertTrue(d.contains("white sheet row"))}
}
