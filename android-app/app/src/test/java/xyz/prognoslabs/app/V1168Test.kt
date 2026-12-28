package xyz.prognoslabs.app
import java.io.File
import org.junit.Assert.*
import org.junit.Test
class V1168Test {
 private fun source(p:String):String{val r=listOf(File("src/main/java/xyz/prognoslabs/app"),File("app/src/main/java/xyz/prognoslabs/app"),File("android-app/app/src/main/java/xyz/prognoslabs/app"));return r.map{File(it,p)}.first{it.exists()}.readText()}
 @Test fun version(){assertEquals("1.1.78", BuildConfig.VERSION_NAME);assertEquals(88, BuildConfig.VERSION_CODE)}
 @Test fun newVideoFixes(){val s=source("ui/Screens.kt");val m=source("MainActivity.kt");val th=source("ui/Theme.kt")
  // Mic centred, raised above the nav line
  assertTrue(m.contains(".offset(y = (-26).dp)"));assertTrue(m.contains(".size(60.dp)"));assertTrue(m.contains("Spacer(modifier = Modifier.width(76.dp))"))
  // Tab tap exits sports detail back to tab root
  assertTrue(m.contains("vm.closeSportsEvent()"))
  // v1.1.72 colours: white light, black dark, no ash, no green.
  assertFalse(th.contains("0xFFF7F8F1"));assertFalse(th.contains("0xFF0A0B07"))
  assertFalse(th.contains("0xFFF3F5F0"));assertFalse(th.contains("0xFF070A06"))
  assertTrue(th.contains("0xFFFFFFFF"));assertTrue(th.contains("0xFF000000"))
  // Sports and Crypto full width segmented, not left pills
  val toggle=s.substringAfter("fun MarketCategoryToggle").substringBefore("fun SportsSection")
  assertTrue(toggle.contains(".weight(1f)"));assertTrue(toggle.contains("c.surface2"))
  // Header has search option
  assertTrue(s.contains("description = \"Search markets\""))
  assertTrue(s.contains("screenWidthDp >= 390"))
  // Sports list sections, 12 at a time, card initials and VS divider
  assertTrue(s.contains("\"Live now\""));assertTrue(s.contains("\"Coming up\""))
  assertTrue(s.contains("mutableStateOf(12)"));assertTrue(s.contains("\"VS\""))}
}
