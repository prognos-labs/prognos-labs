package xyz.prognoslabs.app
import java.io.File
import org.junit.Assert.*
import org.junit.Test
class V1170Test {
 private fun source(p:String):String{val r=listOf(File("src/main/java/xyz/prognoslabs/app"),File("app/src/main/java/xyz/prognoslabs/app"),File("android-app/app/src/main/java/xyz/prognoslabs/app"));return r.map{File(it,p)}.first{it.exists()}.readText()}
 @Test fun version(){assertEquals("1.1.70",BuildConfig.VERSION_NAME);assertEquals(80,BuildConfig.VERSION_CODE)}
 @Test fun b3EditorialPro(){val s=source("ui/Screens.kt");val m=source("MainActivity.kt");val th=source("ui/Theme.kt");val d=source("ui/Design.kt");val t=source("ui/TokensScreen.kt")
  // Dark header band, lime balance strip, white sheet
  assertTrue(th.contains("B3 Editorial Pro"));assertTrue(th.contains("headerBg"))
  assertTrue(th.contains("0xFF0A0F07"));assertTrue(th.contains("0xFFF3F5F0"))
  assertTrue(s.contains("background(c.headerBg)"));assertTrue(s.contains("\"TOTAL BALANCE\""))
  assertTrue(s.contains("containerColor = Lime"));assertTrue(d.contains("containerColor = Lime"))
  assertTrue(t.contains("Meme and RWA terminal"));assertTrue(s.contains("\"Your money\""))
  assertTrue(s.contains("\"Sports and crypto\""))
  // Denser rows, tighter radius, white nav, one Speak mic
  assertTrue(d.contains("RoundedCornerShape(16.dp)"));assertTrue(d.contains("vertical = 9.dp"))
  assertTrue(m.contains("white nav pill"));assertTrue(m.contains("\"Speak\""))
  assertTrue(s.contains("● LIVE"));assertFalse(s.contains("Portfolio and markets"))}
 @Test fun fitsAllDevices(){val s=source("ui/Screens.kt");val m=source("MainActivity.kt")
  // Tablet: content, nav and login cap at 560dp centred.
  // Phones 320/360/390/412 are below the cap, unchanged.
  assertTrue(m.contains("widthIn(max = 560.dp)"));assertTrue(s.contains("widthIn(max = 560.dp)"))
  // 320dp: home action labels fit, long balance steps down.
  assertTrue(s.contains("three white icon cards"))
  assertTrue(s.contains("balanceText.length <= 11"))
  // Header: full title fits all widths. Wallet chip sits in the
  // lime strip, search only from 390dp where title still fits.
  assertTrue(s.contains("WalletHeaderChip(vm, onLime = true)"))
  assertTrue(s.contains("screenWidthDp >= 390"))}
}
