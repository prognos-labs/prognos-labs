package xyz.prognoslabs.app
import java.io.File
import org.junit.Assert.*
import org.junit.Test
class V1167Test {
 private fun source(p:String):String{val r=listOf(File("src/main/java/xyz/prognoslabs/app"),File("app/src/main/java/xyz/prognoslabs/app"),File("android-app/app/src/main/java/xyz/prognoslabs/app"));return r.map{File(it,p)}.first{it.exists()}.readText()}
 @Test fun version(){assertEquals("1.1.76", BuildConfig.VERSION_NAME);assertEquals(86, BuildConfig.VERSION_CODE)}
 @Test fun videoFixes(){val s=source("ui/Screens.kt");val m=source("MainActivity.kt")
  assertFalse(s.substringAfter("fun DashboardScreen").substringBefore("/** The gain colour").contains("Speak to trade"))
  assertFalse(s.contains("0xFFFF5A5A"));assertFalse(s.contains("handleForName(auth.name)"))
  assertTrue(m.contains(".size(60.dp)"));assertTrue(m.contains(".offset(y = (-26).dp)"));assertTrue(m.contains("Spacer(modifier = Modifier.width(76.dp))"));assertFalse(m.contains("Tab(\"tokens\""));assertFalse(m.contains("Icons.Filled.Toll"));assertFalse(m.contains("MonetizationOn"))
  assertFalse(m.contains("small dot, icon, label"))}
}
