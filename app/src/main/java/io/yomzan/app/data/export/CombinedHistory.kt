package io.yomzan.app.data.export

import io.yomzan.app.data.local.entity.AppDataUsageEntity
import io.yomzan.app.data.local.entity.AppUsageEntity
import io.yomzan.app.data.local.entity.DailyDataUsageEntity
import java.io.Writer
import java.time.LocalDate

/** One calendar day at a time. A missing reading is distinct from a recorded zero. */
internal class SavedDay(
    val date: LocalDate,
    screenRows: List<AppUsageEntity>,
    networkRows: List<AppDataUsageEntity>,
    private val device: DailyDataUsageEntity?
) {
    val screen = screenRows.associateBy { it.packageName }
    val network = networkRows.associateBy { it.packageName }
    val packages = screen.keys + network.keys
    val time = screenRows.takeIf { it.isNotEmpty() }?.sumOf { it.foregroundTimeMillis }
    val launches = screenRows.sumOf { it.launchCount.toLong() }
    val wifi = device?.totalWifiBytes ?: networkRows.takeIf { it.isNotEmpty() }?.sumOf { it.wifiRxBytes + it.wifiTxBytes }
    val mobile = device?.totalMobileBytes ?: networkRows.takeIf { it.isNotEmpty() }?.sumOf { it.mobileRxBytes + it.mobileTxBytes }
    val hasRecords get() = packages.isNotEmpty() || device != null

    val unassigned = device?.let { device ->
        listOf(
            device.totalWifiRxBytes - network.values.sumOf { it.wifiRxBytes },
            device.totalWifiTxBytes - network.values.sumOf { it.wifiTxBytes },
            device.totalMobileRxBytes - network.values.sumOf { it.mobileRxBytes },
            device.totalMobileTxBytes - network.values.sumOf { it.mobileTxBytes }
        ).map { it.coerceAtLeast(0L) }
    }.orEmpty()

    fun writeCsv(out: Writer) {
        for (pkg in packages) {
            val app = screen[pkg]
            val data = network[pkg]
            out.csvRow(date, pkg, app?.appLabel ?: data?.appLabel, app?.isRemoved == true || data?.isRemoved == true,
                app?.foregroundTimeMillis, app?.launchCount, data?.wifiRxBytes, data?.wifiTxBytes,
                data?.mobileRxBytes, data?.mobileTxBytes, app?.category, data?.isHotspot)
        }
        // Include unassigned traffic once, even if Android only provided a device reading.
        if (device != null && (unassigned.any { it > 0L } || packages.isEmpty())) {
            val (wifiRx, wifiTx, mobileRx, mobileTx) = unassigned
            out.csvRow(date, null, null, null, null, null, wifiRx, wifiTx, mobileRx, mobileTx, "UNASSIGNED", null)
        }
    }
}

internal fun Writer.historyHeader() = csvRow("date_ist", "package", "app", "removed", "screen_ms", "launches",
    "wifi_rx_bytes", "wifi_tx_bytes", "mobile_rx_bytes", "mobile_tx_bytes", "category", "hotspot")

internal data class DayTotals(val date: LocalDate, val time: Long?, val launches: Long, val bytes: Long?)

internal class AppTotals(var label: String) {
    var removed = false
    var time = 0L
    var launches = 0L
    var wifi = 0L
    var mobile = 0L
    val bytes get() = wifi + mobile
}

/** PDF memory grows with the number of dates and packages, not their product. */
internal class CombinedHistory {
    val days = mutableListOf<DayTotals>()
    var unassignedWifi = 0L
        private set
    var unassignedMobile = 0L
        private set
    val apps = linkedMapOf<String, AppTotals>()
    var wifi = 0L
        private set
    var mobile = 0L
        private set

    fun add(day: SavedDay) {
        if (!day.hasRecords) return
        days += DayTotals(day.date, day.time, day.launches, day.wifi?.plus(day.mobile ?: 0))
        wifi += day.wifi ?: 0
        mobile += day.mobile ?: 0
        if (day.unassigned.isNotEmpty()) {
            val (wifiRx, wifiTx, mobileRx, mobileTx) = day.unassigned
            unassignedWifi += wifiRx + wifiTx
            unassignedMobile += mobileRx + mobileTx
        }
        for (pkg in day.packages) {
            val app = day.screen[pkg]
            val data = day.network[pkg]
            val label = app?.appLabel ?: requireNotNull(data).appLabel
            val entry = apps.getOrPut(pkg) { AppTotals(label) }
            entry.label = label
            entry.removed = entry.removed || app?.isRemoved == true || data?.isRemoved == true
            entry.time += app?.foregroundTimeMillis ?: 0L
            entry.launches += app?.launchCount?.toLong() ?: 0L
            if (data != null) {
                entry.wifi += data.wifiRxBytes + data.wifiTxBytes
                entry.mobile += data.mobileRxBytes + data.mobileTxBytes
            }
        }
    }
}
