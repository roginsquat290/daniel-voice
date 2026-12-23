package com.daniel.voice

import com.daniel.voice.OptimizerLogic.Gain
import com.daniel.voice.OptimizerLogic.Snapshot
import com.daniel.voice.OptimizerLogic.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OptimizerLogicTest {

    private fun item(s: Snapshot, key: String) = OptimizerLogic.evaluate(s, appUsage = true, files = true).first { it.key == key }

    private val good = Snapshot(
        usageAccess = true, saverSchedule = true, adaptiveBattery = true, exemptApps = emptyList(),
        topApps = listOf(OptimizerLogic.AppUse("a", "A", 3_600_000)), screenTimeoutMs = 30_000, brightnessAuto = true,
        refreshHz = 60f, maxRefreshHz = 120f, darkMode = true, alwaysOn = false, haptics = false, devOptions = true,
        animScales = listOf(0.5f, 0.5f, 0.5f), bgServiceApps = emptyList(), ramAvailPct = 40, ramLow = false, uptimeDays = 2,
        storageFreePct = 40, cacheBytes = 100L shl 20, trashBytes = 0, trashCount = 0, largeFiles = 0, largeBytes = 0,
        thermalStatus = 0, batteryTempC = 30f, charging = false, wifiScan = false, btScan = false, nfcPresent = true, nfcOn = false,
        locationOn = true, patchAgeMonths = 1, masterSync = true
    )

    @Test
    fun unknownValuesAreNeverGuessed() {
        val items = OptimizerLogic.evaluate(Snapshot())
        assertTrue(items.none { it.status == Status.GOOD && it.key != "nfc" })
        assertTrue(items.all { it.risk == "aucun" && it.button.isNotBlank() && it.explain.isNotBlank() })
        assertEquals(Status.UNKNOWN, items.first { it.key == "adaptive_battery" }.status)
    }

    @Test
    fun wellTunedPhoneIsAllGood() {
        val items = OptimizerLogic.evaluate(good)
        assertTrue(items.filter { it.measurable }.all { it.status == Status.GOOD })
        val sum = OptimizerLogic.summary(items)
        assertEquals(100, sum.index)
        assertEquals(0, sum.potential)
        assertEquals(0, sum.improve)
    }

    @Test
    fun thresholds() {
        assertEquals(Status.IMPROVE, item(good.copy(screenTimeoutMs = 300_000), "screen_timeout").status)
        assertEquals(Gain.HIGH, item(good.copy(screenTimeoutMs = 600_000), "screen_timeout").gain)
        assertEquals(Status.GOOD, item(good.copy(screenTimeoutMs = 120_000), "screen_timeout").status)
        assertEquals(Status.IMPROVE, item(good.copy(refreshHz = 120f), "refresh_rate").status)
        assertEquals(Status.GOOD, item(good.copy(refreshHz = 60f, maxRefreshHz = 60f), "refresh_rate").status)
        assertEquals(Status.IMPROVE, item(good.copy(animScales = listOf(1f, 0.5f, 0.5f)), "animations").status)
        assertEquals(Status.GOOD, item(good.copy(animScales = listOf(0f, 0f, 0f)), "animations").status)
        assertEquals(Status.IMPROVE, item(good.copy(storageFreePct = 9), "storage_free").status)
        assertEquals(Gain.HIGH, item(good.copy(storageFreePct = 9), "storage_free").gain)
        assertEquals(Status.IMPROVE, item(good.copy(ramAvailPct = 12), "ram").status)
        assertEquals(Status.IMPROVE, item(good.copy(ramLow = true), "ram").status)
        assertEquals(Status.IMPROVE, item(good.copy(thermalStatus = 2), "thermal").status)
        assertEquals(Status.IMPROVE, item(good.copy(batteryTempC = 38.5f, charging = true), "charge_heat").status)
        assertEquals(Status.GOOD, item(good.copy(batteryTempC = 38.5f, charging = false), "charge_heat").status)
        assertEquals(Status.IMPROVE, item(good.copy(exemptApps = listOf("a", "b", "c")), "battery_apps").status)
        assertEquals(Status.IMPROVE, item(good.copy(patchAgeMonths = 8), "system_update").status)
        assertEquals(Status.IMPROVE, item(good.copy(masterSync = false), "sync").status)
        assertEquals(Status.IMPROVE, item(good.copy(uptimeDays = 10), "restart").status)
        assertEquals(Status.IMPROVE, item(good.copy(trashBytes = 80L shl 20, trashCount = 4), "trash").status)
        assertEquals(Status.IMPROVE, item(good.copy(largeFiles = 2, largeBytes = 300L shl 20, storageFreePct = 18), "large_files").status)
        assertEquals(Status.GOOD, item(good.copy(nfcPresent = false, nfcOn = null), "nfc").status)
    }

    @Test
    fun topConsumersFlagExemptApps() {
        val s = good.copy(topApps = listOf(OptimizerLogic.AppUse("x", "Vidéo", 7_200_000, batteryExempt = true)))
        val it = item(s, "top_consumers")
        assertEquals(Status.IMPROVE, it.status)
        assertTrue(it.measure.contains("non optimisée"))
        assertEquals(Status.UNKNOWN, item(good.copy(usageAccess = false), "top_consumers").status)
        assertEquals("Autoriser", item(good.copy(usageAccess = false), "bg_apps").button)
    }

    @Test
    fun makerItemsOnlyForThatMaker() {
        assertTrue(OptimizerLogic.evaluate(good.copy(maker = "xiaomi")).any { it.key == "miui_autostart" })
        assertFalse(OptimizerLogic.evaluate(good.copy(maker = "samsung")).any { it.key.startsWith("miui") })
        assertTrue(OptimizerLogic.evaluate(good).none { it.group == OptimizerLogic.Group.MAKER })
        assertEquals("xiaomi", OptimizerLogic.brandFamily("Xiaomi", "POCO"))
        assertEquals("samsung", OptimizerLogic.brandFamily("samsung", "samsung"))
        assertEquals("", OptimizerLogic.brandFamily("Google", "google"))
    }

    @Test
    fun manualMarksOnlyForUnmeasurableAndExpire() {
        val now = 1_000_000_000_000L
        val unknown = item(good, "optimized_charging")
        val measured = item(good, "screen_timeout")
        assertTrue(OptimizerLogic.markValid(unknown, now - 86_400_000L, now))
        assertFalse(OptimizerLogic.markValid(unknown, now - OptimizerLogic.MARK_VALID_MS - 1, now))
        assertFalse(OptimizerLogic.markValid(unknown, null, now))
        assertFalse(OptimizerLogic.markValid(measured, now, now))
        val sum = OptimizerLogic.summary(OptimizerLogic.evaluate(good), mapOf("optimized_charging" to now, "screen_timeout" to now), now)
        assertEquals(1, sum.checkedByUser)
    }

    @Test
    fun summaryWeightsByGain() {
        val items = OptimizerLogic.evaluate(good.copy(storageFreePct = 5, haptics = true))
        val sum = OptimizerLogic.summary(items)
        assertEquals(2, sum.improve)
        assertTrue(sum.index in 1..99)
        assertEquals(100 - sum.index, sum.potential)
        assertEquals("storage_free", OptimizerLogic.priorities(items).first().key)
    }

    @Test
    fun recheckTrustsMeasureNotTap() {
        val before = item(good.copy(screenTimeoutMs = 600_000), "screen_timeout")
        assertTrue(OptimizerLogic.recheckMessage(before, item(good, "screen_timeout"))!!.startsWith("C'est fait"))
        assertTrue(OptimizerLogic.recheckMessage(before, before)!!.contains("n'a pas changé"))
        assertNull(OptimizerLogic.recheckMessage(item(good, "optimized_charging"), item(good, "optimized_charging")))
    }

    @Test
    fun adviceSortedByGainAndLabelled() {
        val items = OptimizerLogic.evaluate(good.copy(storageFreePct = 9, animScales = listOf(1f, 1f, 1f), screenTimeoutMs = 300_000))
        val sorted = OptimizerLogic.byGain(items)
        val improve = sorted.takeWhile { it.status == Status.IMPROVE }
        assertTrue(improve.isNotEmpty())
        assertEquals(improve.map { it.gain.points }.sortedDescending(), improve.map { it.gain.points })
        assertEquals("storage_free", sorted.first().key)
        assertEquals("Avancé", sorted.first { it.key == "animations" }.safety)
        assertEquals("Sans risque", sorted.first { it.key == "screen_timeout" }.safety)
        assertEquals("on ne revient pas d'une mise à jour d'Android", "Sans retour", sorted.first { it.key == "system_update" }.safety)
        assertTrue(sorted.drop(improve.size).none { it.status == Status.IMPROVE })
    }

    @Test
    fun essentialsShowEveryPointAnnounced() {
        assertTrue(OptimizerLogic.essentials(OptimizerLogic.evaluate(good)).isEmpty())
        val bad = good.copy(screenTimeoutMs = 600_000, storageFreePct = 5, animScales = listOf(1f, 1f, 1f), ramAvailPct = 10, thermalStatus = 2)
        val ess = OptimizerLogic.essentials(OptimizerLogic.evaluate(bad))
        assertTrue(ess.isNotEmpty() && ess.size <= 8)
        assertTrue(ess.all { it.status == Status.IMPROVE })
        // « n à améliorer » : les n points sont montrés, pas seulement les plus gros
        assertEquals(minOf(8, OptimizerLogic.summary(OptimizerLogic.evaluate(bad)).improve), ess.size)
        // « Sans risque » toujours avant « Avancé »
        val firstAdvanced = ess.indexOfFirst { it.advanced }
        if (firstAdvanced >= 0) assertTrue(ess.drop(firstAdvanced).all { it.advanced })
    }
}
