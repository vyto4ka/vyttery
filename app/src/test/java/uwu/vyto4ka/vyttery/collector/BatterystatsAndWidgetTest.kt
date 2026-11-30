package uwu.vyto4ka.vyttery.collector

import android.util.SizeF
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import uwu.vyto4ka.vyttery.data.collector.BatterystatsCheckinParser
import uwu.vyto4ka.vyttery.domain.model.SystemCategoryType
import uwu.vyto4ka.vyttery.widget.WidgetLayoutTier
import uwu.vyto4ka.vyttery.widget.WidgetSizeClassifier
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.io.StringReader

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BatterystatsAndWidgetTest {

    @Test
    fun `parses AOSP batterystats checkin uid mappings and pwi hardware buckets`() {
        val sampleCheckin = """
            9,0,i,vers,36,210,AP2A.240805.005
            9,0,i,uid,10210,org.telegram.messenger
            9,0,i,uid,10245,com.google.android.youtube
            9,0,l,misc,15480000,120000,0,940000,0,0
            9,0,l,dc,54,56,42,13
            9,0,l,pwi,scrn,612.4
            9,0,l,pwi,cell,284.0
            9,0,l,pwi,wifi,92.5
            9,0,l,pwi,idle,48.2
            9,0,l,pwi,blue,14.8
            9,1000,l,pwi,uid,85.0
            9,1001,l,pwi,uid,36.0
            9,10210,l,pwi,uid,410.5
            9,10245,l,pwi,uid,590.2
        """.trimIndent()

        val parsed = BatterystatsCheckinParser.parse(BufferedReader(StringReader(sampleCheckin)))
        assertTrue(parsed.isMeaningful)
        assertEquals("org.telegram.messenger", parsed.uidToPackage[10210])
        assertEquals("com.google.android.youtube", parsed.uidToPackage[10245])
        assertEquals(15_480_000L, parsed.screenOnTimeMs)
        assertEquals(55, parsed.totalDischargedPercent)

        assertEquals(410.5f, parsed.uidPowerMah[10210] ?: 0f, 0.1f)
        assertEquals(590.2f, parsed.uidPowerMah[10245] ?: 0f, 0.1f)

        // UID 1001 (radio) folded into MOBILE_NETWORK: 284.0 + 36.0 = 320.0
        assertEquals(320.0f, parsed.systemPowerMah[SystemCategoryType.MOBILE_NETWORK] ?: 0f, 0.1f)
        // UID 1000 (system) folded into CPU_OS: 85.0
        assertEquals(85.0f, parsed.systemPowerMah[SystemCategoryType.CPU_OS] ?: 0f, 0.1f)
        assertEquals(612.4f, parsed.systemPowerMah[SystemCategoryType.SCREEN] ?: 0f, 0.1f)
        assertEquals(92.5f, parsed.systemPowerMah[SystemCategoryType.WIFI] ?: 0f, 0.1f)
        assertEquals(48.2f, parsed.systemPowerMah[SystemCategoryType.IDLE_DEEP_SLEEP] ?: 0f, 0.1f)
    }

    @Test
    fun `streams ColorOS 17 Android 17 batterystats checkin with short m tag sensors and system uids`() = runBlocking {
        val colorOs17Payload = """
            9,0,i,uid,10356,uwu.vyto4ka.vyttery
            9,0,l,m,19602944,157057,14107433,8200455,27281438,0,19569211
            9,0,l,pws,7050,2932,2932,2932
            9,0,l,pwi,scrn,842,1,0,0
            9,0,l,pwi,cpu,0,0,0,0
            9,0,l,pwi,blue,138,0,0,0
            9,0,l,pwi,camera,26.7,0,0,0
            9,0,l,pwi,audio,328,0,0,0
            9,0,l,pwi,video,150,0,0,0
            9,0,l,pwi,sensors,33.8,0,0,0
            9,1010,l,pwi,uid,74.5
            9,1041,l,pwi,uid,42.0
            9,10356,l,pwi,uid,18.4
        """.trimIndent()

        val pipeIn = PipedInputStream(4096)
        val pipeOut = PipedOutputStream(pipeIn)
        val writer = launch(Dispatchers.IO) {
            pipeOut.writer().use { w ->
                w.write(colorOs17Payload)
                w.flush()
            }
        }

        val parsed = BufferedReader(InputStreamReader(pipeIn)).use { reader ->
            BatterystatsCheckinParser.parse(reader)
        }
        writer.join()

        assertTrue(parsed.isMeaningful)
        assertEquals(19_602_944L, parsed.screenOnTimeMs)
        assertEquals(842.0f, parsed.systemPowerMah[SystemCategoryType.SCREEN] ?: 0f, 0.1f)
        assertEquals(74.5f, parsed.systemPowerMah[SystemCategoryType.WIFI] ?: 0f, 0.1f)
        assertEquals(138.0f, parsed.systemPowerMah[SystemCategoryType.BLUETOOTH] ?: 0f, 0.1f)
        // camera(26.7) + audio(328) + video(150) + sensors(33.8) + uid1041(42.0) = 580.5
        assertEquals(580.5f, parsed.systemPowerMah[SystemCategoryType.CPU_OS] ?: 0f, 0.1f)
        assertEquals(18.4f, parsed.uidPowerMah[10356] ?: 0f, 0.1f)
    }

    @Test
    fun `parses ColorOS 17 batterystats --usage dump without double-counting sub-slices`() {
        val usageSample = """
                Estimated power use (mAh):
                  Capacity: 7050, Computed drain: 2848, actual drain: 2848
                Global
                  screen: 842 apps: 842 duration: 5h 26m 42s 944ms
                  bluetooth: 144 apps: 106
                  camera: 26.7 apps: 26.7 duration: 2m 41s 162ms
                  audio: 328 apps: 328 duration: 6h 2m 53s 878ms
                  video: 150 apps: 150 duration: 2h 30m 4s 126ms
                  sensors: 33.8 apps: 33.8
                  gnss: 1163 apps: 1163 duration: 15h 30m 35s 483ms
                  wifi: 85.5 apps: 83.0
                  wakelock: 35.3 apps: 35.3 duration: 5h 26m 11s 919ms
                  phone: 14.1 apps: 0
                  ambient_display: 0.891 apps: 0
                  (on battery, screen on)
                    screen: 836 apps: 836
                    bluetooth: 65.1 apps: 57.0
                    gnss: 356 apps: 356
                UID u0a356: 24.6 ( screen=12.0 cpu=12.6 )
                UID u0a210: 315.2 ( screen=190.0 wifi=45.2 )
                UID 1001: 96.0 ( mobile_radio=96.0 )
                UID 1000: 110.0 ( cpu=110.0 )
        """.trimIndent()

        val parsed = BatterystatsCheckinParser.parseUsageDump(BufferedReader(StringReader(usageSample)))
        assertTrue(parsed.isMeaningful)
        assertEquals(40, parsed.totalDischargedPercent)
        assertEquals(19_602_944L, parsed.screenOnTimeMs)
        // Must NOT add the 836 mAh from "(on battery, screen on)" sub-slice: 842 + 0.891 = 842.891
        assertEquals(842.891f, parsed.systemPowerMah[SystemCategoryType.SCREEN] ?: 0f, 0.05f)
        assertEquals(85.5f, parsed.systemPowerMah[SystemCategoryType.WIFI] ?: 0f, 0.05f)
        assertEquals(144.0f, parsed.systemPowerMah[SystemCategoryType.BLUETOOTH] ?: 0f, 0.05f)
        // phone (14.1) + UID 1001 radio (96.0, since Global had no mobile_radio) = 110.1
        assertEquals(110.1f, parsed.systemPowerMah[SystemCategoryType.MOBILE_NETWORK] ?: 0f, 0.05f)
        assertEquals(24.6f, parsed.uidPowerMah[10356] ?: 0f, 0.05f)
        assertEquals(315.2f, parsed.uidPowerMah[10210] ?: 0f, 0.05f)
    }

    @Test
    fun `classifies all widget sizes from 1x1 to 4x3 on Pixel and Oppo grids`() {
        assertEquals(WidgetLayoutTier.TILE_1X1, WidgetSizeClassifier.classify(SizeF(76f, 76f)))
        assertEquals(WidgetLayoutTier.NARROW_1X2, WidgetSizeClassifier.classify(SizeF(80f, 176f)))
        assertEquals(WidgetLayoutTier.COMPACT_2X1, WidgetSizeClassifier.classify(SizeF(176f, 84f)))
        assertEquals(WidgetLayoutTier.WIDE_BAR_4X1, WidgetSizeClassifier.classify(SizeF(280f, 84f)))
        assertEquals(WidgetLayoutTier.WIDE_BAR_4X1, WidgetSizeClassifier.classify(SizeF(360f, 92f)))
        assertEquals(WidgetLayoutTier.SQUARE_2X2, WidgetSizeClassifier.classify(SizeF(180f, 180f)))
        assertEquals(WidgetLayoutTier.SQUARE_2X2, WidgetSizeClassifier.classify(SizeF(180f, 270f)))
        assertEquals(WidgetLayoutTier.MEDIUM_4X2, WidgetSizeClassifier.classify(SizeF(340f, 180f)))
        assertEquals(WidgetLayoutTier.LARGE_4X3, WidgetSizeClassifier.classify(SizeF(340f, 280f)))
    }
}
