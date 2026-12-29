package io.yomzan.app.domain.model

import io.yomzan.app.core.util.DateTimeUtils

internal fun mergeNetworkApps(apps: List<DataUsageInfo>): List<DataUsageInfo> =
    apps.groupBy { it.packageName }.map { (pkg, records) ->
        DataUsageInfo(
            packageName = pkg,
            appLabel = records.last().appLabel,
            wifiRxBytes = records.sumOf { it.wifiRxBytes },
            wifiTxBytes = records.sumOf { it.wifiTxBytes },
            mobileRxBytes = records.sumOf { it.mobileRxBytes },
            mobileTxBytes = records.sumOf { it.mobileTxBytes },
            isHotspot = records.any { it.isHotspot },
            isRemoved = records.any { it.isRemoved },
            isWifiPreferred = records.any { it.isWifiPreferred },
            category = records.last().category
        )
    }

internal fun aggregateDays(start: Long, days: List<DailyDataUsageSummary>): DailyDataUsageSummary {
    val apps = mergeNetworkApps(days.flatMap { it.appUsageList })
    return DailyDataUsageSummary(
        dateEpochMillis = start,
        totalWifiRxBytes = days.sumOf { it.totalWifiRxBytes },
        totalWifiTxBytes = days.sumOf { it.totalWifiTxBytes },
        totalMobileRxBytes = days.sumOf { it.totalMobileRxBytes },
        totalMobileTxBytes = days.sumOf { it.totalMobileTxBytes },
        totalHotspotBytes = days.sumOf { it.totalHotspotBytes },
        appUsageList = apps,
        incomplete = days.any { it.incomplete },
        multiDayDataPoints = days.map {
            DailyDataPoint(it.dateEpochMillis, DateTimeUtils.formatShortDate(it.dateEpochMillis),
                it.totalWifiBytes, it.totalMobileBytes)
        }
    )
}

internal fun DailyDataUsageSummary.withVisibleApps(
    apps: List<DataUsageInfo>,
    filter: DataFilter
): DailyDataUsageSummary {
    // Android may include system traffic in device counters without assigning it to an app.
    val useDevice = filter.searchQuery.isBlank() && filter.networkType != NetworkTypeFilter.HOTSPOT
    val wifi = useDevice && filter.networkType != NetworkTypeFilter.MOBILE
    val mobile = useDevice && filter.networkType != NetworkTypeFilter.WIFI
    val visible = if (useDevice && filter.networkType == NetworkTypeFilter.ALL) this else DailyDataUsageSummary(
        dateEpochMillis = dateEpochMillis,
        totalWifiRxBytes = if (wifi) totalWifiRxBytes else apps.sumOf { it.wifiRxBytes },
        totalWifiTxBytes = if (wifi) totalWifiTxBytes else apps.sumOf { it.wifiTxBytes },
        totalMobileRxBytes = if (mobile) totalMobileRxBytes else apps.sumOf { it.mobileRxBytes },
        totalMobileTxBytes = if (mobile) totalMobileTxBytes else apps.sumOf { it.mobileTxBytes },
        totalHotspotBytes = apps.filter { it.isHotspot }.sumOf { it.totalBytes },
        incomplete = incomplete
    )
    return visible.copy(
        appUsageList = apps,
        topWifiApp = apps.filter { it.wifiTotalBytes > 0 }.maxByOrNull { it.wifiTotalBytes },
        topMobileApp = apps.filter { it.mobileTotalBytes > 0 }.maxByOrNull { it.mobileTotalBytes },
        categoryShares = apps.groupBy { it.category }.map { (category, group) ->
            val bytes = group.sumOf { it.totalBytes }
            CategoryDataShare(category, bytes, 100f * bytes / visible.grandTotalBytes.coerceAtLeast(1L))
        }.sortedByDescending { it.totalBytes }
    )
}

internal fun DailyDataUsageSummary.filtered(filter: DataFilter): DailyDataUsageSummary {
    var filteredList = appUsageList.filter { app ->
        when (filter.networkType) {
            NetworkTypeFilter.ALL -> app.totalBytes > 0
            NetworkTypeFilter.MOBILE -> app.mobileTotalBytes > 0
            NetworkTypeFilter.WIFI -> app.wifiTotalBytes > 0
            NetworkTypeFilter.HOTSPOT -> app.isHotspot
        }
    }

    filteredList = filteredList.map { app ->
        when (filter.networkType) {
            NetworkTypeFilter.MOBILE -> app.copy(wifiRxBytes = 0, wifiTxBytes = 0,
                wifiTotalBytes = 0, totalBytes = app.mobileTotalBytes)
            NetworkTypeFilter.WIFI -> app.copy(mobileRxBytes = 0, mobileTxBytes = 0,
                mobileTotalBytes = 0, totalBytes = app.wifiTotalBytes)
            else -> app
        }
    }

    // Filter search query
    if (filter.searchQuery.isNotBlank()) {
        val query = filter.searchQuery.trim().lowercase()
        filteredList = filteredList.filter {
            it.appLabel.lowercase().contains(query) || it.packageName.lowercase().contains(query)
        }
    }

    // Apply sorting
    filteredList = when (filter.sortOrder) {
        DataSortOrder.TOTAL_DESC -> filteredList.sortedByDescending { it.totalBytes }
        DataSortOrder.MOBILE_DESC -> filteredList.sortedByDescending { it.mobileTotalBytes }
        DataSortOrder.WIFI_DESC -> filteredList.sortedByDescending { it.wifiTotalBytes }
        DataSortOrder.NAME_ASC -> filteredList.sortedBy { it.appLabel.lowercase() }
    }

    return withVisibleApps(filteredList, filter)
}
