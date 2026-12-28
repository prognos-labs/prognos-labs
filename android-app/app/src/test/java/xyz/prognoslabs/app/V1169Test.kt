package xyz.prognoslabs.app
import java.io.File
import org.junit.Assert.*
import org.junit.Test
class V1169Test {
 private fun source(p:String):String{val r=listOf(File("src/main/java/xyz/prognoslabs/app"),File("app/src/main/java/xyz/prognoslabs/app"),File("android-app/app/src/main/java/xyz/prognoslabs/app"));return r.map{File(it,p)}.first{it.exists()}.readText()}
 @Test fun version(){assertEquals("1.1.79", BuildConfig.VERSION_NAME);assertEquals(89, BuildConfig.VERSION_CODE)}
 @Test fun d3DarkHeaderPro(){val s=source("ui/Screens.kt");val m=source("MainActivity.kt");val th=source("ui/Theme.kt");val d=source("ui/Design.kt");val t=source("ui/TokensScreen.kt")
  assertTrue(th.contains("D3 Dark Header Pro"));assertTrue(th.contains("0xFFFFFFFF"));assertTrue(th.contains("0xFF101010"))
  assertFalse(th.contains("0xFF0A0F07"));assertFalse(th.contains("0xFFF3F5F0"))
  assertTrue(s.contains("background(c.headerBg,"));assertTrue(s.contains(".background(c.background)"));assertFalse(s.contains("Text(\"Trade by voice\", fontSize = 11.sp"));assertTrue(s.contains("\"TOTAL BALANCE\""))
  assertTrue(s.contains("WalletHeaderChip(vm, onDark = true)"))
  assertFalse(s.contains("Say it. See it"));assertFalse(s.contains("\"RWA\""))
  assertTrue(t.contains("token list first"));assertTrue(t.contains("Chart by TradingView"))
  assertTrue(m.contains("\"Speak\""));assertTrue(m.contains("slip bar above nav"))
  assertFalse(s.contains("● LIVE"));assertFalse(s.contains("Portfolio"))}
 @Test fun fitsAllDevices(){val s=source("ui/Screens.kt");val m=source("MainActivity.kt")
  assertTrue(m.contains("widthIn(max = 560.dp)"));assertTrue(s.contains("widthIn(max = 560.dp)"))
  assertTrue(s.contains("balanceText.length <= 11"))
  assertTrue(s.contains("screenWidthDp >= 390"))}
}
