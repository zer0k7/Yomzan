package io.yomzan.app.data.repository

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import io.yomzan.app.core.util.PermissionHelper
import io.yomzan.app.domain.model.SessionDay
import io.yomzan.app.domain.model.SESSION_LOOKBACK_DAYS
import kotlinx.coroutines.ensureActive
import io.yomzan.app.core.util.AppIconHelper
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.data.local.dao.AppOverrideDao
import io.yomzan.app.data.local.dao.UsageDao
import io.yomzan.app.data.local.dao.MidnightRow
import io.yomzan.app.domain.model.NIGHT_STORAGE_DAYS
import io.yomzan.app.data.local.entity.AppOverrideEntity
import io.yomzan.app.data.local.entity.AppUsageEntity
import io.yomzan.app.data.local.entity.DailySummaryEntity
import io.yomzan.app.domain.model.AppCategory
import io.yomzan.app.domain.model.AppDetailInfo
import io.yomzan.app.domain.model.AppHabitLoop
import io.yomzan.app.domain.model.AppVisit
import io.yomzan.app.domain.model.AppUsageInfo
import io.yomzan.app.domain.model.BurnoutRisk
import io.yomzan.app.domain.model.ContinuousDoomscrollSession
import io.yomzan.app.domain.model.CustomAppOverride
import io.yomzan.app.domain.model.DailyUsageSummary
import io.yomzan.app.domain.model.DisciplineStreaks
import io.yomzan.app.domain.model.GhostOpensInsight
import io.yomzan.app.domain.model.HabitInsights
import io.yomzan.app.domain.model.HourlyUsageSlot
import io.yomzan.app.domain.model.LifeClockProjection
import io.yomzan.app.domain.model.LongestSession
import io.yomzan.app.domain.model.MorningDoomscroll
import io.yomzan.app.domain.model.PhantomUnlocks
import io.yomzan.app.domain.model.RangeUsageReport
import io.yomzan.app.domain.model.ReportHistory
import io.yomzan.app.domain.model.ReportSelection
import io.yomzan.app.domain.model.ScreenTimeForecast
import io.yomzan.app.domain.model.TimelineData
import io.yomzan.app.domain.model.TimelinePeriod
import io.yomzan.app.domain.model.TrendComparison
import io.yomzan.app.domain.model.WakingLifeImpact
import io.yomzan.app.domain.model.WeeklyExecutiveBriefing
import io.yomzan.app.domain.repository.UsageRepository
import kotlinx.coroutines.Dispatchers
import io.yomzan.app.domain.model.ForegroundSessions
import io.yomzan.app.domain.model.recordedGoals
import io.yomzan.app.data.local.preferences.UserPreferencesRepository
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock

class UsageStatsRepositoryImpl(
    private val context: Context,
    private val usageDao: UsageDao,
    private val appOverrideDao: AppOverrideDao,
    private val appIconHelper: AppIconHelper,
    private val preferences: UserPreferencesRepository
) : UsageRepository {

    private val usageStatsManager: UsageStatsManager? =
        context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager

    override suspend fun syncUsageForDate(dateStartEpochMillis: Long) = withContext(Dispatchers.IO) {
        val startOfDay = DateTimeUtils.getStartOfDay(dateStartEpochMillis)
        val endOfDay = DateTimeUtils.getEndOfDay(dateStartEpochMillis)
        val now = System.currentTimeMillis()
        val queryEnd = if (endOfDay > now) now else endOfDay

        if (startOfDay >= queryEnd) {
            return@withContext false
        }

        if (!PermissionHelper.hasUsageStatsPermission(context)) return@withContext false
        val fresh = HistoryWrites.screen.withLock { saveDay(startOfDay, queryEnd) }
        if (startOfDay == DateTimeUtils.getStartOfDay()) detectAndMarkRemovedApps()
        fresh
    }

    private suspend fun saveDay(startOfDay: Long, queryEnd: Long): Boolean {
        val result = aggregateDayData(startOfDay, queryEnd)
        val usageMap = result.appUsageMap

        // An empty or unavailable event stream cannot refresh the timestamp of an older record.
        if (usageMap.isEmpty()) return false
        val existingRecords = usageDao.getUsageForDateDirect(startOfDay).associateBy { it.packageName }
        val overrides = appOverrideDao.getAllOverridesDirect().associateBy { it.packageName }
        val entities = mutableListOf<AppUsageEntity>()

        for ((pkgName, metrics) in usageMap) {
            if (metrics.totalForegroundMillis <= 0 && metrics.launchCount == 0) continue

            val previous = existingRecords[pkgName]
            val isInstalled = appIconHelper.isAppInstalled(pkgName)
            val label = appIconHelper.getAppLabel(pkgName, existingRecords[pkgName]?.appLabel)
            val override = overrides[pkgName]
            val category = when {
                !isInstalled -> AppCategory.REMOVED.name
                override?.customCategory != null -> override.customCategory
                else -> appIconHelper.getAppCategory(pkgName).name
            }

            entities.add(
                AppUsageEntity(
                    id = existingRecords[pkgName]?.id ?: 0,
                    dateStartEpochMillis = startOfDay,
                    packageName = pkgName,
                    appLabel = label,
                    foregroundTimeMillis = maxOf(metrics.totalForegroundMillis, previous?.foregroundTimeMillis ?: 0),
                    launchCount = maxOf(metrics.launchCount, previous?.launchCount ?: 0),
                    lastTimeUsedMillis = maxOf(metrics.lastTimeUsedMillis, previous?.lastTimeUsedMillis ?: 0),
                    isRemoved = !isInstalled,
                    category = category
                )
            )
        }

        // Android may return only the tail of a day, or no events after retention expires.
        val refreshed = entities.mapTo(hashSetOf()) { it.packageName }
        entities.addAll(existingRecords.values.filterNot { it.packageName in refreshed })

        val totalScreenTime = entities.sumOf { it.foregroundTimeMillis }
        val topApp = entities.maxByOrNull { it.foregroundTimeMillis }

        // Keep coverage once older events expire. Never promote a partial day on a failed read.
        val covered = (queryEnd == DateTimeUtils.getEndOfDay(startOfDay) &&
            result.sawEarlierActivity) ||
            usageDao.getSummaryForDate(startOfDay)?.hasFullEventWindow == true
        val summary = DailySummaryEntity(
            dateStartEpochMillis = startOfDay,
            totalScreenTimeMillis = totalScreenTime,
            topPackageName = topApp?.packageName,
            topAppLabel = topApp?.appLabel,
            activeAppsCount = entities.size,
            lastUpdatedEpochMillis = System.currentTimeMillis(),
            hasFullEventWindow = covered
        )

        // A retained coverage flag from an older sync cannot vouch for this event stream.
        val midnight = if (result.sawEarlierActivity && queryEnd == DateTimeUtils.getEndOfDay(startOfDay) &&
            DateTimeUtils.toZonedDateTime(startOfDay).toLocalDate() >=
                DateTimeUtils.nowInIst().toLocalDate().minusDays(NIGHT_STORAGE_DAYS.toLong()) &&
            result.hourlySlots.sumOf { it.totalDurationMillis } == totalScreenTime &&
            result.hourlySlots.size == HOURS_PER_DAY) {
            MidnightRow(startOfDay, result.hourlySlots.first().totalDurationMillis,
                result.hourlySlots.last().totalDurationMillis, totalScreenTime)
        } else null
        usageDao.upsertDayUsageAndSummary(entities, summary, midnight)
        return refreshed.isNotEmpty()
    }

    override suspend fun syncUsageForRange(
        startDateEpochMillis: Long,
        endDateEpochMillis: Long
    ) = withContext(Dispatchers.IO) {
        val days = DateTimeUtils.getDaysInRange(startDateEpochMillis, endDateEpochMillis)
        for (day in days) {
            val dayStart = day.atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()
            syncUsageForDate(dayStart)
        }
    }

    override fun getDailyUsage(dateStartEpochMillis: Long): Flow<DailyUsageSummary> {
        val startOfDay = DateTimeUtils.getStartOfDay(dateStartEpochMillis)
        val endOfDay = DateTimeUtils.getEndOfDay(dateStartEpochMillis)
        return combine(
            usageDao.getUsageForDate(startOfDay),
            appOverrideDao.getAllOverrides(),
            preferences.userSettingsFlow.map { it.dailyGoalMinutes }.distinctUntilChanged()
        ) { entities, overridesList, goal ->
            val overridesMap = overridesList.associateBy { it.packageName }
            val totalTime = entities.sumOf { it.foregroundTimeMillis }
            val top = entities.maxByOrNull { it.foregroundTimeMillis }
            val domainApps = entities.map { it.toDomain(appIconHelper, overridesMap[it.packageName]) }

            val analyticsResult = aggregateDayData(startOfDay, minOf(endOfDay, System.currentTimeMillis()))

            val previousDayStart = DateTimeUtils.toZonedDateTime(startOfDay).minusDays(1).toInstant().toEpochMilli()
            val previousDaySummary = usageDao.getSummaryForDate(previousDayStart)
            val previousDuration = previousDaySummary?.totalScreenTimeMillis ?: 0L
            val trend = calculateTrend(totalTime, previousDuration)

            val streaks = if (goal > 0) calculateStreaksFromSummaries(
                usageDao.getAllSummariesDirect(), goal, minOf(endOfDay, DateTimeUtils.getStartOfDay())
            ) else null
            val habitWithStreaks = analyticsResult.habitInsights.copy(disciplineStreaks = streaks)

            DailyUsageSummary(
                dateEpochMillis = startOfDay,
                totalScreenTimeMillis = totalTime,
                topAppPackage = top?.packageName,
                topAppLabel = top?.appLabel,
                appCount = domainApps.size,
                apps = domainApps,
                hourlySlots = analyticsResult.hourlySlots,
                habitInsights = habitWithStreaks,
                trendComparison = trend
            )
        }.flowOn(Dispatchers.IO)
    }

    override fun getRangeUsage(
        startDateEpochMillis: Long,
        endDateEpochMillis: Long
    ): Flow<List<AppUsageInfo>> {
        val start = DateTimeUtils.getStartOfDay(startDateEpochMillis)
        val end = DateTimeUtils.getEndOfDay(endDateEpochMillis)
        return combine(
            usageDao.getUsageForRange(start, end),
            appOverrideDao.getAllOverrides()
        ) { entities, overridesList ->
            val overridesMap = overridesList.associateBy { it.packageName }
            entities.groupBy { it.packageName }.map { (pkg, list) ->
                val totalTime = list.sumOf { it.foregroundTimeMillis }
                val totalLaunches = list.sumOf { it.launchCount }
                val lastUsed = list.maxOfOrNull { it.lastTimeUsedMillis } ?: 0L
                val isRemoved = list.any { it.isRemoved } || !appIconHelper.isAppInstalled(pkg)
                val label = list.firstOrNull()?.appLabel ?: appIconHelper.getAppLabel(pkg)
                val override = overridesMap[pkg]
                val category = when {
                    isRemoved -> AppCategory.REMOVED
                    override?.customCategory != null -> try {
                        AppCategory.valueOf(override.customCategory)
                    } catch (_: Exception) {
                        appIconHelper.getAppCategory(pkg)
                    }
                    else -> appIconHelper.getAppCategory(pkg)
                }

                AppUsageInfo(
                    packageName = pkg,
                    appLabel = label,
                    totalTimeForegroundMillis = totalTime,
                    launchCount = totalLaunches,
                    lastTimeUsedMillis = lastUsed,
                    avgSessionDurationMillis = if (totalLaunches > 0) totalTime / totalLaunches else 0L,
                    isRemoved = isRemoved,
                    category = category,
                    dailyLimitMinutes = override?.dailyLimitMinutes,
                    isWifiPreferred = override?.isWifiPreferred ?: false,
                    isDistraction = override?.isDistraction ?: false
                )
            }.sortedByDescending { it.totalTimeForegroundMillis }
        }.flowOn(Dispatchers.IO)
    }

    override fun getTimelineData(
        period: TimelinePeriod,
        referenceEpochMillis: Long
    ): Flow<TimelineData> {
        val (start, end) = when (period) {
            TimelinePeriod.DAY -> Pair(
                DateTimeUtils.getStartOfDay(referenceEpochMillis),
                DateTimeUtils.getEndOfDay(referenceEpochMillis)
            )
            TimelinePeriod.WEEK -> Pair(
                DateTimeUtils.getStartOfWeek(referenceEpochMillis),
                DateTimeUtils.getEndOfWeek(referenceEpochMillis)
            )
            TimelinePeriod.MONTH -> Pair(
                DateTimeUtils.getStartOfMonth(referenceEpochMillis),
                DateTimeUtils.getEndOfMonth(referenceEpochMillis)
            )
            TimelinePeriod.YEAR -> Pair(
                DateTimeUtils.getStartOfYear(referenceEpochMillis),
                DateTimeUtils.getEndOfYear(referenceEpochMillis)
            )
        }

        return combine(
            usageDao.getUsageForRange(start, end).distinctUntilChanged(),
            appOverrideDao.getAllOverrides()
        ) { entities, overridesList ->
            val overridesMap = overridesList.associateBy { it.packageName }
            val totalDuration = entities.sumOf { it.foregroundTimeMillis }

            val dailySummaries = entities.groupBy { it.dateStartEpochMillis }
                .map { (dayStart, dayEntities) ->
                    val dayTotal = dayEntities.sumOf { it.foregroundTimeMillis }
                    val dayTop = dayEntities.maxByOrNull { it.foregroundTimeMillis }
                    DailyUsageSummary(
                        dateEpochMillis = dayStart,
                        totalScreenTimeMillis = dayTotal,
                        topAppPackage = dayTop?.packageName,
                        topAppLabel = dayTop?.appLabel,
                        appCount = dayEntities.size
                    )
                }.sortedBy { it.dateEpochMillis }

            val topApps = entities.groupBy { it.packageName }.map { (pkg, list) ->
                val time = list.sumOf { it.foregroundTimeMillis }
                val launches = list.sumOf { it.launchCount }
                val isRemoved = list.any { it.isRemoved } || !appIconHelper.isAppInstalled(pkg)
                val label = list.firstOrNull()?.appLabel ?: appIconHelper.getAppLabel(pkg)
                val override = overridesMap[pkg]
                val category = when {
                    isRemoved -> AppCategory.REMOVED
                    override?.customCategory != null -> try {
                        AppCategory.valueOf(override.customCategory)
                    } catch (_: Exception) {
                        appIconHelper.getAppCategory(pkg)
                    }
                    else -> appIconHelper.getAppCategory(pkg)
                }

                AppUsageInfo(
                    packageName = pkg,
                    appLabel = label,
                    totalTimeForegroundMillis = time,
                    launchCount = launches,
                    lastTimeUsedMillis = list.maxOfOrNull { it.lastTimeUsedMillis } ?: 0L,
                    avgSessionDurationMillis = if (launches > 0) time / launches else 0L,
                    isRemoved = isRemoved,
                    category = category,
                    dailyLimitMinutes = override?.dailyLimitMinutes,
                    isWifiPreferred = override?.isWifiPreferred ?: false,
                    isDistraction = override?.isDistraction ?: false
                )
            }.sortedByDescending { it.totalTimeForegroundMillis }

            val (prevStart, prevEnd) = getPreviousPeriodRange(period, referenceEpochMillis)
            val prevDuration = usageDao.getSummariesInRangeDirect(prevStart, prevEnd)
                .sumOf { it.totalScreenTimeMillis }
            val trend = calculateTrend(totalDuration, prevDuration)

            val dayAnalytics = if (period == TimelinePeriod.DAY) {
                val now = System.currentTimeMillis()
                val queryEnd = if (end > now) now else end
                aggregateDayData(start, queryEnd)
            } else null

            val byPackage = topApps.associateBy { it.packageName }
            val slots = dayAnalytics?.hourlySlots.orEmpty().map { slot ->
                slot.copy(appBreakdown = slot.appBreakdown.map { app ->
                    val saved = byPackage[app.packageName]
                    if (saved == null) app else app.copy(
                        appLabel = saved.appLabel,
                        isRemoved = saved.isRemoved,
                        category = saved.category,
                        dailyLimitMinutes = saved.dailyLimitMinutes,
                        isWifiPreferred = saved.isWifiPreferred,
                        isDistraction = saved.isDistraction
                    )
                })
            }

            TimelineData(
                period = period,
                startEpochMillis = start,
                endEpochMillis = end,
                totalDurationMillis = totalDuration,
                activeAppCount = topApps.size,
                dailySummaries = dailySummaries,
                topApps = topApps,
                hourlySlots = slots,
                habitInsights = dayAnalytics?.habitInsights,
                visits = dayAnalytics?.recordedSessions.orEmpty(),
                trendComparison = trend
            )
        }.flowOn(Dispatchers.IO)
    }

    override fun getRemovedAppsUsage(): Flow<List<AppUsageInfo>> {
        return usageDao.getRemovedAppsUsage().map { entities ->
            entities.groupBy { it.packageName }.map { (pkg, list) ->
                AppUsageInfo(
                    packageName = pkg,
                    appLabel = list.firstOrNull()?.appLabel ?: appIconHelper.getAppLabel(pkg),
                    totalTimeForegroundMillis = list.sumOf { it.foregroundTimeMillis },
                    launchCount = list.sumOf { it.launchCount },
                    lastTimeUsedMillis = list.maxOfOrNull { it.lastTimeUsedMillis } ?: 0L,
                    avgSessionDurationMillis = 0L,
                    isRemoved = true,
                    category = AppCategory.REMOVED
                )
            }.sortedByDescending { it.totalTimeForegroundMillis }
        }.flowOn(Dispatchers.IO)
    }

    override suspend fun detectAndMarkRemovedApps() = withContext(Dispatchers.IO) {
        val recordedPackages = usageDao.getAllRecordedPackageNames()
        for (pkg in recordedPackages) {
            if (!appIconHelper.isAppInstalled(pkg)) {
                usageDao.markAppAsRemoved(pkg)
            }
        }
    }

    override suspend fun getTodayTotalScreenTimeMillis(): Long = withContext(Dispatchers.IO) {
        val todayStart = DateTimeUtils.getStartOfDay()
        syncUsageForDate(todayStart)
        val summary = usageDao.getSummaryForDate(todayStart)
        summary?.totalScreenTimeMillis ?: 0L
    }

    override suspend fun getTodaySummary(): DailyUsageSummary = withContext(Dispatchers.IO) {
        val todayStart = DateTimeUtils.getStartOfDay()
        val endOfDay = DateTimeUtils.getEndOfDay(todayStart)
        val now = System.currentTimeMillis()
        val queryEnd = if (endOfDay > now) now else endOfDay

        syncUsageForDate(todayStart)
        val records = usageDao.getUsageForDateDirect(todayStart)
        val overrides = appOverrideDao.getAllOverridesDirect().associateBy { it.packageName }
        val totalTime = records.sumOf { it.foregroundTimeMillis }
        val top = records.maxByOrNull { it.foregroundTimeMillis }
        val domainApps = records.map { it.toDomain(appIconHelper, overrides[it.packageName]) }

        val analytics = aggregateDayData(todayStart, queryEnd)

        val forecast = computeForecast(totalTime, todayStart, domainApps)
        val doomscrollSessions = computeDoomscrollSessions(domainApps)
        val habitLoops = computeHabitLoops(analytics.recordedSessions)

        DailyUsageSummary(
            dateEpochMillis = todayStart,
            totalScreenTimeMillis = totalTime,
            topAppPackage = top?.packageName,
            topAppLabel = top?.appLabel,
            appCount = domainApps.size,
            apps = domainApps,
            hourlySlots = analytics.hourlySlots,
            habitInsights = analytics.habitInsights,
            forecast = forecast,
            doomscrollSessions = doomscrollSessions,
            habitLoops = habitLoops
        )
    }

    override fun getReportHistory(selection: ReportSelection): Flow<ReportHistory> = combine(
        usageDao.getUsageForRange(selection.previous.start, selection.window.end).distinctUntilChanged(),
        appOverrideDao.getAllOverrides()
    ) { rows, overrides ->
        val byPackage = overrides.associateBy { it.packageName }
        val removed = rows.asSequence().map { it.packageName }.distinct()
            .filterNot { appIconHelper.isAppInstalled(it) }.toSet()
        val records = rows.groupBy { it.dateStartEpochMillis }.mapKeys {
            DateTimeUtils.toZonedDateTime(it.key).toLocalDate()
        }.mapValues { (_, day) ->
            day.map { row ->
                val app = row.toDomain(appIconHelper, byPackage[row.packageName])
                if (row.packageName in removed) app.copy(isRemoved = true, category = AppCategory.REMOVED) else app
            }
        }
        ReportHistory(selection, records)
    }.flowOn(Dispatchers.IO)

    override fun getRangeReport(
        startDateEpochMillis: Long,
        endDateEpochMillis: Long
    ): Flow<RangeUsageReport> {
        val start = DateTimeUtils.getStartOfDay(startDateEpochMillis)
        val end = DateTimeUtils.getEndOfDay(endDateEpochMillis)

        return combine(
            usageDao.getUsageForRange(start, end),
            appOverrideDao.getAllOverrides()
        ) { entities, overridesList ->
            val overridesMap = overridesList.associateBy { it.packageName }
            val totalTime = entities.sumOf { it.foregroundTimeMillis }
            val dailySummariesEntities = usageDao.getSummariesInRangeDirect(start, end)
            val daysCount = maxOf(1, dailySummariesEntities.size)
            val dailyAverage = totalTime / daysCount

            val appList = entities.groupBy { it.packageName }.map { (pkg, list) ->
                val appTotal = list.sumOf { it.foregroundTimeMillis }
                val launches = list.sumOf { it.launchCount }
                val isRemoved = list.any { it.isRemoved } || !appIconHelper.isAppInstalled(pkg)
                val override = overridesMap[pkg]
                val category = when {
                    isRemoved -> AppCategory.REMOVED
                    override?.customCategory != null -> try {
                        AppCategory.valueOf(override.customCategory)
                    } catch (_: Exception) {
                        appIconHelper.getAppCategory(pkg)
                    }
                    else -> appIconHelper.getAppCategory(pkg)
                }

                AppUsageInfo(
                    packageName = pkg,
                    appLabel = list.firstOrNull()?.appLabel ?: appIconHelper.getAppLabel(pkg),
                    totalTimeForegroundMillis = appTotal,
                    launchCount = launches,
                    lastTimeUsedMillis = list.maxOfOrNull { it.lastTimeUsedMillis } ?: 0L,
                    avgSessionDurationMillis = if (launches > 0) appTotal / launches else 0L,
                    isRemoved = isRemoved,
                    category = category,
                    dailyLimitMinutes = override?.dailyLimitMinutes,
                    isWifiPreferred = override?.isWifiPreferred ?: false,
                    isDistraction = override?.isDistraction ?: false
                )
            }.sortedByDescending { it.totalTimeForegroundMillis }

            val catMap = mutableMapOf<AppCategory, Long>()
            for (app in appList) {
                catMap[app.category] = (catMap[app.category] ?: 0L) + app.totalTimeForegroundMillis
            }

            val summaries = dailySummariesEntities.map { s ->
                DailyUsageSummary(
                    dateEpochMillis = s.dateStartEpochMillis,
                    totalScreenTimeMillis = s.totalScreenTimeMillis,
                    topAppPackage = s.topPackageName,
                    topAppLabel = s.topAppLabel,
                    appCount = s.activeAppsCount
                )
            }

            val yearsLost = (dailyAverage.toDouble() / (24.0 * 3600.0 * 1000.0)) * 50.0
            val consciousPct = ((dailyAverage.toDouble() / (16.0 * 3600.0 * 1000.0)) * 100.0).coerceIn(0.0, 100.0)
            val lifeClock = LifeClockProjection(dailyAverage, yearsLost, consciousPct)

            val executiveBriefing = computeExecutiveBriefing(summaries, appList)

            RangeUsageReport(
                startDateEpochMillis = start,
                endDateEpochMillis = end,
                totalScreenTimeMillis = totalTime,
                dailyAverageMillis = dailyAverage,
                daysCount = daysCount,
                totalUnlocks = 0,
                topApps = appList,
                categoryBreakdown = catMap,
                dailySummaries = summaries,
                lifeClock = lifeClock,
                executiveBriefing = executiveBriefing
            )
        }.flowOn(Dispatchers.IO)
    }

    override suspend fun getEarliestRecordedDate(): Long? = withContext(Dispatchers.IO) {
        usageDao.getEarliestRecordedDate()
    }

    override suspend fun getTotalDaysTracked(): Int = withContext(Dispatchers.IO) {
        usageDao.getTotalDaysTracked()
    }

    override fun getAppDetail(
        packageName: String,
        dateStartEpochMillis: Long
    ): Flow<AppDetailInfo> = flow {
        val startOfDay = DateTimeUtils.getStartOfDay(dateStartEpochMillis)
        val endOfDay = DateTimeUtils.getEndOfDay(dateStartEpochMillis)
        val now = System.currentTimeMillis()
        val queryEnd = if (endOfDay > now) now else endOfDay

        val isInstalled = appIconHelper.isAppInstalled(packageName)
        val override = appOverrideDao.getOverrideDirect(packageName)

        val resolvedCategory = when {
            !isInstalled -> AppCategory.REMOVED
            override?.customCategory != null -> try {
                AppCategory.valueOf(override.customCategory)
            } catch (_: Exception) {
                appIconHelper.getAppCategory(packageName)
            }
            else -> appIconHelper.getAppCategory(packageName)
        }

        // Aggregate 24 hourly slots specifically for this app
        val day = aggregateDayData(startOfDay, queryEnd)
        val singleAppHourlySlots = day.hourlySlots.map { slot ->
            val app = slot.appBreakdown.firstOrNull { it.packageName == packageName }
            HourlyUsageSlot(slot.hour, app?.totalTimeForegroundMillis ?: 0L)
        }
        val todayRecord = usageDao.getUsageForDateDirect(startOfDay).find { it.packageName == packageName }
        val totalDailyScreenTime = usageDao.getSummaryForDate(startOfDay)?.totalScreenTimeMillis ?: 1L

        val todayTime = todayRecord?.foregroundTimeMillis ?: 0L
        val todayLaunches = todayRecord?.launchCount ?: 0
        val todayAvgSession = if (todayLaunches > 0) todayTime / todayLaunches else 0L
        val pctTotal = if (totalDailyScreenTime > 0) {
            (todayTime.toFloat() / totalDailyScreenTime.toFloat()).coerceIn(0f, 1f)
        } else 0f

        // Query past 7 days history for this specific app
        val sevenDaysAgo = DateTimeUtils.toZonedDateTime(startOfDay).minusDays(6).toInstant().toEpochMilli()
        val rangeRecords = usageDao.getUsageForRangeDirect(sevenDaysAgo, endOfDay)
            .filter { it.packageName == packageName }
            .associateBy { it.dateStartEpochMillis }

        val recentDaysUsage = mutableListOf<Pair<Long, Long>>()
        for (i in 6 downTo 0) {
            val d = DateTimeUtils.toZonedDateTime(startOfDay).minusDays(i.toLong()).toInstant().toEpochMilli()
            val dayStart = DateTimeUtils.getStartOfDay(d)
            val time = rangeRecords[dayStart]?.foregroundTimeMillis ?: 0L
            recentDaysUsage.add(Pair(dayStart, time))
        }

        // Count ghost reflex opens (<30s) for this app today
        val ghostOpens = day.recordedSessions.count { it.pkg == packageName && it.duration <= SHORT_OPEN_MS }

        emit(
            AppDetailInfo(
                packageName = packageName,
                appLabel = appIconHelper.getAppLabel(packageName, todayRecord?.appLabel),
                category = resolvedCategory,
                isRemoved = !isInstalled,
                isDistraction = override?.isDistraction ?: false,
                isWifiPreferred = override?.isWifiPreferred ?: false,
                dailyLimitMinutes = override?.dailyLimitMinutes,
                todayForegroundMillis = todayTime,
                todayLaunchCount = todayLaunches,
                todayAvgSessionMillis = todayAvgSession,
                percentageOfTotalDaily = pctTotal,
                hourlySlots = singleAppHourlySlots,
                recentDaysUsage = recentDaysUsage,
                ghostOpensCount = ghostOpens
            )
        )
    }.flowOn(Dispatchers.IO)

    override fun getDisciplineStreaks(goalMinutes: Int): Flow<DisciplineStreaks> = flow {
        val allSummaries = usageDao.getAllSummariesDirect()
        emit(calculateStreaksFromSummaries(allSummaries, goalMinutes))
    }.flowOn(Dispatchers.IO)

    override suspend fun saveAppOverride(override: CustomAppOverride) = withContext(Dispatchers.IO) {
        appOverrideDao.upsertOverride(
            AppOverrideEntity(
                packageName = override.packageName,
                customCategory = override.customCategory?.name,
                isDistraction = override.isDistraction,
                isWifiPreferred = override.isWifiPreferred,
                dailyLimitMinutes = override.dailyLimitMinutes,
                updatedAtEpochMillis = System.currentTimeMillis()
            )
        )
    }

    override fun getAppOverride(packageName: String): Flow<CustomAppOverride?> {
        return appOverrideDao.getOverride(packageName).map { entity ->
            entity?.let {
                CustomAppOverride(
                    packageName = it.packageName,
                    customCategory = it.customCategory?.let { catStr ->
                        try { AppCategory.valueOf(catStr) } catch (_: Exception) { null }
                    },
                    isDistraction = it.isDistraction,
                    isWifiPreferred = it.isWifiPreferred,
                    dailyLimitMinutes = it.dailyLimitMinutes
                )
            }
        }.flowOn(Dispatchers.IO)
    }

    override fun getAllAppOverrides(): Flow<List<CustomAppOverride>> {
        return appOverrideDao.getAllOverrides().map { list ->
            list.map { entity ->
                CustomAppOverride(
                    packageName = entity.packageName,
                    customCategory = entity.customCategory?.let { catStr ->
                        try { AppCategory.valueOf(catStr) } catch (_: Exception) { null }
                    },
                    isDistraction = entity.isDistraction,
                    isWifiPreferred = entity.isWifiPreferred,
                    dailyLimitMinutes = entity.dailyLimitMinutes
                )
            }
        }.flowOn(Dispatchers.IO)
    }

    private fun calculateStreaksFromSummaries(
        summaries: List<DailySummaryEntity>,
        goalMinutes: Int,
        end: Long = DateTimeUtils.getStartOfDay()
    ) = recordedGoals(
        goalMinutes,
        DateTimeUtils.toZonedDateTime(end).toLocalDate(),
        summaries.associate { DateTimeUtils.toZonedDateTime(it.dateStartEpochMillis).toLocalDate() to it.totalScreenTimeMillis }
    )

    private companion object {
        const val SHORT_OPEN_MS = 30_000L
        const val HOURS_PER_DAY = 24
    }

    private data class ParsedUsage(
        var totalForegroundMillis: Long = 0L,
        var launchCount: Int = 0,
        var lastTimeUsedMillis: Long = 0L,
        var sessionCount: Int = 0,
        var shortSessionsCount: Int = 0
    )

    private data class DayAnalyticsResult(
        val appUsageMap: Map<String, ParsedUsage>,
        val hourlySlots: List<HourlyUsageSlot>,
        val habitInsights: HabitInsights,
        val recordedSessions: List<AppVisit> = emptyList(),
        val sawEarlierActivity: Boolean = false
    )

    override suspend fun recentSessionDays(): List<SessionDay> = withContext(Dispatchers.IO) {
        check(PermissionHelper.hasUsageStatsPermission(context))
        val today = DateTimeUtils.nowInIst().toLocalDate()
        val end = today.atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()
        val start = today.minusDays(SESSION_LOOKBACK_DAYS.toLong())
            .atStartOfDay(DateTimeUtils.IST_ZONE_ID).toInstant().toEpochMilli()
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            .resolveActivity(context.packageManager)?.packageName
        val ignored = listOfNotNull(home, "com.android.systemui", "android").toSet()
        val days = mutableListOf<SessionDay>()
        for (summary in usageDao.getSummariesInRangeDirect(start, end)) {
            ensureActive()
            if (!summary.hasFullEventWindow || summary.totalScreenTimeMillis <= 0) continue
            val day = summary.dateStartEpochMillis
            val until = DateTimeUtils.getEndOfDay(day)
            val reading = aggregateDayData(day, until, visitsOnly = true)
            val visits = reading.recordedSessions
            if (!reading.sawEarlierActivity || visits.sumOf { it.duration } != summary.totalScreenTimeMillis) continue
            val apps = usageDao.getUsageForDateDirect(day)
            val durations = visits.groupingBy { it.pkg }.fold(0L) { sum, visit -> sum + visit.duration }
            if (apps.size != summary.activeAppsCount ||
                apps.any { (durations[it.packageName] ?: 0L) != it.foregroundTimeMillis } ||
                apps.sumOf { it.foregroundTimeMillis } != summary.totalScreenTimeMillis) continue
            days.add(SessionDay(day, until, visits.filterNot { it.pkg in ignored },
                apps.associate { it.packageName to it.appLabel }))
        }
        check(PermissionHelper.hasUsageStatsPermission(context))
        days
    }

    private fun aggregateDayData(startTime: Long, queryEnd: Long, visitsOnly: Boolean = false): DayAnalyticsResult {
        val manager = usageStatsManager ?: return DayAnalyticsResult(emptyMap(), emptyList(), HabitInsights())
        val usageMap = mutableMapOf<String, ParsedUsage>()

        val hourlyDurations = LongArray(24) { 0L }
        val hourlyAppBreakdown = Array(24) { mutableMapOf<String, Long>() }

        val queryBufferStart = maxOf(0L, startTime - (24 * 3600 * 1000L))
        val events = try {
            manager.queryEvents(queryBufferStart, queryEnd)
        } catch (_: SecurityException) {
            null
        } ?: return DayAnalyticsResult(emptyMap(), emptyList(), HabitInsights())

        val event = UsageEvents.Event()
        var sawEarlierActivity = false
        var pickups = 0

        var deviceUnlocks = 0
        var firstUnlockTimestamp: Long? = null
        var morningUnlock: Long? = null
        var lastLockTimestamp: Long? = null
        val fourAmStart = startTime + (4 * 3600 * 1000L)

        fun distributeSessionToHourlySlots(pkg: String, sessionStart: Long, sessionEnd: Long) {
            val effStart = maxOf(sessionStart, startTime)
            val effEnd = minOf(sessionEnd, queryEnd)
            if (effEnd <= effStart) return

            var cursor = effStart
            while (cursor < effEnd) {
                val hourIndex = (((cursor - startTime) / (3600 * 1000L)).toInt()).coerceIn(0, 23)
                val slotEnd = startTime + ((hourIndex + 1) * 3600 * 1000L)
                val chunkEnd = minOf(effEnd, slotEnd)
                val chunkDuration = chunkEnd - cursor

                if (chunkDuration > 0) {
                    hourlyDurations[hourIndex] += chunkDuration
                    val hourMap = hourlyAppBreakdown[hourIndex]
                    hourMap[pkg] = (hourMap[pkg] ?: 0L) + chunkDuration
                }
                cursor = chunkEnd
            }
        }

        var maxSessionDuration = 0L
        var maxSessionPkg: String? = null
        var maxSessionStart = 0L
        var maxSessionEnd = 0L

        val hourlyUnlocks = IntArray(24) { 0 }
        val ghostOpensCount = mutableMapOf<String, Int>()
        val recordedSessions = mutableListOf<AppVisit>()
        var screenBlock = 0

        val sessions = ForegroundSessions(startTime, queryEnd) { pkg, effectiveStart, effectiveEnd ->
            recordedSessions.add(AppVisit(pkg, effectiveStart, effectiveEnd, screenBlock))
            if (visitsOnly) return@ForegroundSessions
            val duration = effectiveEnd - effectiveStart
            val parsed = usageMap.getOrPut(pkg) { ParsedUsage() }
            parsed.totalForegroundMillis += duration
            parsed.sessionCount++
            if (duration < 120_000L) {
                parsed.shortSessionsCount++
            }
            if (duration <= SHORT_OPEN_MS) {
                ghostOpensCount[pkg] = (ghostOpensCount[pkg] ?: 0) + 1
            }
            if (effectiveEnd > parsed.lastTimeUsedMillis) {
                parsed.lastTimeUsedMillis = effectiveEnd
            }

            if (duration > maxSessionDuration) {
                maxSessionDuration = duration
                maxSessionPkg = pkg
                maxSessionStart = effectiveStart
                maxSessionEnd = effectiveEnd
            }

            distributeSessionToHourlySlots(pkg, effectiveStart, effectiveEnd)
        }

        var lastUnlockForPhantom: Long? = null
        var appsLaunchedDuringUnlock = 0
        var phantomUnlocksCount = 0
        var totalQuickChecksCount = 0

        while (events.hasNextEvent()) {
            if (!events.getNextEvent(event)) return DayAnalyticsResult(emptyMap(), emptyList(), HabitInsights())
            val time = event.timeStamp
            if (time >= queryEnd) break
            when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    val pkg = event.packageName ?: continue
                    if (time < startTime) sawEarlierActivity = true
                    if (sessions.resume(pkg, event.className, time) && !visitsOnly) {
                        appsLaunchedDuringUnlock++
                        val parsed = usageMap.getOrPut(pkg) { ParsedUsage() }
                        parsed.launchCount++
                        parsed.lastTimeUsedMillis = time
                    }
                }
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> {
                    sessions.pause(event.packageName ?: continue, event.className, time)
                }
                UsageEvents.Event.SCREEN_INTERACTIVE -> {
                    if (sessions.wake() && time >= startTime) pickups++
                }
                UsageEvents.Event.KEYGUARD_HIDDEN -> {
                    if (sessions.wake() && time >= startTime) pickups++
                    if (sessions.unlock() && time >= startTime) {
                        deviceUnlocks++
                        lastUnlockForPhantom = time
                        appsLaunchedDuringUnlock = 0
                        val hourIdx = (((time - startTime) / (3600 * 1000L)).toInt()).coerceIn(0, 23)
                        hourlyUnlocks[hourIdx]++
                        if (firstUnlockTimestamp == null) firstUnlockTimestamp = time
                        if (time >= fourAmStart && morningUnlock == null) morningUnlock = time
                    }
                }

                UsageEvents.Event.SCREEN_NON_INTERACTIVE,
                UsageEvents.Event.KEYGUARD_SHOWN,
                UsageEvents.Event.DEVICE_SHUTDOWN -> {
                    if (time in startTime..queryEnd) {
                        lastLockTimestamp = time
                        if (lastUnlockForPhantom != null) {
                            val unlockDuration = time - lastUnlockForPhantom!!
                            if (unlockDuration in 1..10_000L && appsLaunchedDuringUnlock == 0) {
                                phantomUnlocksCount++
                            }
                            if (unlockDuration in 1..15_000L) {
                                totalQuickChecksCount++
                            }
                            lastUnlockForPhantom = null
                        }
                    }
                    sessions.lock(time, keyguard = event.eventType == UsageEvents.Event.KEYGUARD_SHOWN)
                    screenBlock++
                }
                UsageEvents.Event.DEVICE_STARTUP -> {
                    sessions.finish(time)
                    screenBlock++
                    sessions.wake()
                }
            }
        }
        sessions.finish(queryEnd)
        if (visitsOnly) return DayAnalyticsResult(usageMap, emptyList(), HabitInsights(),
            recordedSessions, sawEarlierActivity)

        val hourlySlots = (0..23).map { h ->
            val slotTotal = hourlyDurations[h]
            val breakdownMap = hourlyAppBreakdown[h]
            val topSlotApp = breakdownMap.maxByOrNull { it.value }
            val breakdownList = breakdownMap.map { (p, t) ->
                AppUsageInfo(
                    packageName = p,
                    appLabel = appIconHelper.getAppLabel(p),
                    totalTimeForegroundMillis = t,
                    category = appIconHelper.getAppCategory(p)
                )
            }.sortedByDescending { it.totalTimeForegroundMillis }

            HourlyUsageSlot(
                hour = h,
                totalDurationMillis = slotTotal,
                topAppPackage = topSlotApp?.key,
                topAppLabel = topSlotApp?.key?.let { appIconHelper.getAppLabel(it) },
                appBreakdown = breakdownList
            )
        }

        val totalForegroundSum = usageMap.values.sumOf { it.totalForegroundMillis }

        val shortSessions = usageMap.values.sumOf { it.shortSessionsCount }
        val totalSessions = usageMap.values.sumOf { it.sessionCount }
        val avgSessionDuration = if (totalSessions > 0) totalForegroundSum / totalSessions else 0L
        val fragmentationScore = if (totalSessions > 0) {
            ((shortSessions.toDouble() / totalSessions.toDouble()) * 100.0).toInt().coerceIn(0, 100)
        } else 0

        val categoryBreakdown = mutableMapOf<AppCategory, Long>()
        for ((pkg, usage) in usageMap) {
            val cat = appIconHelper.getAppCategory(pkg)
            categoryBreakdown[cat] = (categoryBreakdown[cat] ?: 0L) + usage.totalForegroundMillis
        }

        val productiveMillis = categoryBreakdown[AppCategory.PRODUCTIVITY] ?: 0L
        val communicationMillis = categoryBreakdown[AppCategory.COMMUNICATION] ?: 0L
        val utilitiesMillis = categoryBreakdown[AppCategory.UTILITIES] ?: 0L
        val distractingMillis = (categoryBreakdown[AppCategory.GAMES] ?: 0L) +
                (categoryBreakdown[AppCategory.SOCIAL] ?: 0L) +
                (categoryBreakdown[AppCategory.ENTERTAINMENT] ?: 0L)

        val positiveTime = productiveMillis + (communicationMillis / 2) + utilitiesMillis
        val productivityScore = if (totalForegroundSum > 0) {
            val ratio = (positiveTime.toDouble() - (distractingMillis * 0.3)) / totalForegroundSum.toDouble()
            (ratio * 100.0).toInt().coerceIn(0, 100)
        } else 0

        var bedtimeUsage = 0L
        lastLockTimestamp?.let { lockTime ->
            val bedtimeWindowStart = lockTime - (3600 * 1000L)
            for (sess in recordedSessions) {
                if (sess.end >= bedtimeWindowStart && sess.start <= lockTime) {
                    val overlapStart = maxOf(sess.start, bedtimeWindowStart)
                    val overlapEnd = minOf(sess.end, lockTime)
                    if (overlapEnd > overlapStart) {
                        bedtimeUsage += (overlapEnd - overlapStart)
                    }
                }
            }
        }

        val longestSession = if (maxSessionDuration > 0 && maxSessionPkg != null) {
            LongestSession(
                packageName = maxSessionPkg!!,
                appLabel = appIconHelper.getAppLabel(maxSessionPkg!!),
                durationMillis = maxSessionDuration,
                startEpochMillis = maxSessionStart,
                endEpochMillis = maxSessionEnd
            )
        } else null

        var peakHourIndex = 0
        var peakCount = 0
        for (h in 0..23) {
            if (hourlyUnlocks[h] > peakCount) {
                peakCount = hourlyUnlocks[h]
                peakHourIndex = h
            }
        }

        val totalGhostOpens = ghostOpensCount.values.sum()
        val topGhostEntry = ghostOpensCount.maxByOrNull { it.value }
        val ghostInsight = if (totalGhostOpens > 0) {
            GhostOpensInsight(
                totalGhostOpens = totalGhostOpens,
                topGhostAppLabel = topGhostEntry?.key?.let { appIconHelper.getAppLabel(it) },
                topGhostAppOpens = topGhostEntry?.value ?: 0
            )
        } else null

        var morningDoomscrollMillis = 0L
        var topMorningAppPkg: String? = null
        var maxMorningAppTime = 0L

        morningUnlock?.let { wakeTime ->
            val morningWindowEnd = wakeTime + (45 * 60 * 1000L)
            val morningAppTimes = mutableMapOf<String, Long>()
            for (sess in recordedSessions) {
                if (sess.start <= morningWindowEnd && sess.end >= wakeTime) {
                    val cat = appIconHelper.getAppCategory(sess.pkg)
                    if (cat == AppCategory.SOCIAL || cat == AppCategory.GAMES || cat == AppCategory.ENTERTAINMENT) {
                        val overlapStart = maxOf(sess.start, wakeTime)
                        val overlapEnd = minOf(sess.end, morningWindowEnd)
                        if (overlapEnd > overlapStart) {
                            val duration = overlapEnd - overlapStart
                            morningDoomscrollMillis += duration
                            morningAppTimes[sess.pkg] = (morningAppTimes[sess.pkg] ?: 0L) + duration
                        }
                    }
                }
            }
            val topMorning = morningAppTimes.maxByOrNull { it.value }
            topMorningAppPkg = topMorning?.key
            maxMorningAppTime = topMorning?.value ?: 0L
        }

        val morningDoomscrollInsight = if (morningDoomscrollMillis > 0) {
            MorningDoomscroll(
                durationMillis = morningDoomscrollMillis,
                topAppLabel = topMorningAppPkg?.let { appIconHelper.getAppLabel(it) }
            )
        } else null

        val wakingPercentage = if (totalForegroundSum > 0) {
            ((totalForegroundSum.toDouble() / (16.0 * 3600.0 * 1000.0)) * 100.0).coerceIn(0.0, 100.0)
        } else 0.0

        val annualDays = if (totalForegroundSum > 0) {
            val dailyHours = totalForegroundSum.toDouble() / (3600.0 * 1000.0)
            ((dailyHours * 365.0) / 24.0).toInt()
        } else 0

        val wakingLifeImpact = if (totalForegroundSum > 0) {
            WakingLifeImpact(
                wakingPercentage = wakingPercentage,
                annualProjectedDays = annualDays
            )
        } else null

        val yearsLostBy75 = if (totalForegroundSum > 0) {
            val dailyProportion = totalForegroundSum.toDouble() / (24.0 * 3600.0 * 1000.0)
            dailyProportion * 50.0
        } else 0.0

        val lifeClock = if (totalForegroundSum > 0) {
            LifeClockProjection(
                dailyAverageMillis = totalForegroundSum,
                yearsLostBy75 = yearsLostBy75,
                consciousPercentage = wakingPercentage
            )
        } else null

        val phantomInsight = if (phantomUnlocksCount > 0 || totalQuickChecksCount > 0) {
            PhantomUnlocks(
                count = phantomUnlocksCount,
                totalQuickChecks = totalQuickChecksCount
            )
        } else null

        val habitInsights = HabitInsights(
            deviceUnlocks = deviceUnlocks,
            totalPickups = pickups,
            ghostOpensCount = totalGhostOpens,
            pickupFrequencyMinutes = if (pickups > 0) ((queryEnd - startTime) / 60_000L / pickups).toInt() else 0,
            firstUnlockEpochMillis = firstUnlockTimestamp,
            lastLockEpochMillis = lastLockTimestamp,
            bedtimeUsageMillis = bedtimeUsage,
            avgSessionDurationMillis = avgSessionDuration,
            fragmentationScore = fragmentationScore,
            productivityScore = productivityScore,
            categoryBreakdown = categoryBreakdown,
            longestSession = longestSession,
            peakUnlockHour = if (peakCount > 0) peakHourIndex else null,
            peakUnlockCount = peakCount,
            hourlyUnlocks = hourlyUnlocks.toList(),
            ghostOpens = ghostInsight,
            morningDoomscroll = morningDoomscrollInsight,
            wakingLifeImpact = wakingLifeImpact,
            lifeClock = lifeClock,
            phantomUnlocks = phantomInsight
        )

        return DayAnalyticsResult(
            appUsageMap = usageMap,
            hourlySlots = hourlySlots,
            habitInsights = habitInsights,
            recordedSessions = recordedSessions,
            sawEarlierActivity = sawEarlierActivity
        )
    }

    private fun calculateTrend(currentDuration: Long, previousDuration: Long): TrendComparison {
        val delta = currentDuration - previousDuration
        val percentage = if (previousDuration > 0) {
            ((delta.toDouble() / previousDuration) * 100.0)
        } else {
            0.0
        }
        return TrendComparison(
            previousPeriodDurationMillis = previousDuration,
            deltaDurationMillis = delta,
            percentageChange = percentage
        )
    }

    private fun getPreviousPeriodRange(period: TimelinePeriod, referenceEpochMillis: Long): Pair<Long, Long> {
        val currentZdt = DateTimeUtils.toZonedDateTime(referenceEpochMillis)
        return when (period) {
            TimelinePeriod.DAY -> {
                val prev = currentZdt.minusDays(1).toInstant().toEpochMilli()
                Pair(DateTimeUtils.getStartOfDay(prev), DateTimeUtils.getEndOfDay(prev))
            }
            TimelinePeriod.WEEK -> {
                val prev = currentZdt.minusWeeks(1).toInstant().toEpochMilli()
                Pair(DateTimeUtils.getStartOfWeek(prev), DateTimeUtils.getEndOfWeek(prev))
            }
            TimelinePeriod.MONTH -> {
                val prev = currentZdt.minusMonths(1).toInstant().toEpochMilli()
                Pair(DateTimeUtils.getStartOfMonth(prev), DateTimeUtils.getEndOfMonth(prev))
            }
            TimelinePeriod.YEAR -> {
                val prev = currentZdt.minusYears(1).toInstant().toEpochMilli()
                Pair(DateTimeUtils.getStartOfYear(prev), DateTimeUtils.getEndOfYear(prev))
            }
        }
    }

    private fun AppUsageEntity.toDomain(
        iconHelper: AppIconHelper,
        override: AppOverrideEntity? = null
    ): AppUsageInfo {
        val resolvedCategory = when {
            this.isRemoved -> AppCategory.REMOVED
            override?.customCategory != null -> try {
                AppCategory.valueOf(override.customCategory)
            } catch (_: Exception) {
                iconHelper.getAppCategory(this.packageName)
            }
            else -> try {
                AppCategory.valueOf(this.category)
            } catch (_: Exception) {
                iconHelper.getAppCategory(this.packageName)
            }
        }

        val avgSession = if (this.launchCount > 0) this.foregroundTimeMillis / this.launchCount else 0L

        return AppUsageInfo(
            packageName = this.packageName,
            appLabel = this.appLabel,
            totalTimeForegroundMillis = this.foregroundTimeMillis,
            launchCount = this.launchCount,
            lastTimeUsedMillis = this.lastTimeUsedMillis,
            avgSessionDurationMillis = avgSession,
            isRemoved = this.isRemoved,
            category = resolvedCategory,
            dailyLimitMinutes = override?.dailyLimitMinutes,
            isWifiPreferred = override?.isWifiPreferred ?: false,
            isDistraction = override?.isDistraction ?: false
        )
    }

    private fun computeForecast(totalTimeMillis: Long, dayStart: Long, apps: List<AppUsageInfo>): ScreenTimeForecast {
        val now = System.currentTimeMillis()
        val elapsedHours = maxOf(1f, (now - dayStart).toFloat() / 3600000f)
        val velocity = (totalTimeMillis.toFloat() / 60000f) / elapsedHours
        val remainingHours = (24f - elapsedHours).coerceAtLeast(0f)
        val projected = totalTimeMillis + (velocity * remainingHours * 60000f).toLong()

        val totalLaunches = apps.sumOf { it.launchCount }
        val switchingFrequency = if (elapsedHours > 0) totalLaunches / elapsedHours else 0f

        val burnoutScore = ((velocity / 60f * 50f) + (switchingFrequency * 2.5f)).toInt().coerceIn(0, 100)
        val risk = when {
            burnoutScore < 30 -> BurnoutRisk.LOW
            burnoutScore < 60 -> BurnoutRisk.MODERATE
            burnoutScore < 80 -> BurnoutRisk.ELEVATED
            else -> BurnoutRisk.HIGH
        }

        val reason = when (risk) {
            BurnoutRisk.LOW -> "Sustainable screen engagement with healthy intervals."
            BurnoutRisk.MODERATE -> "Moderate digital stimulation with steady application pacing."
            BurnoutRisk.ELEVATED -> "Elevated app switching frequency indicates potential focus fragmentation."
            BurnoutRisk.HIGH -> "High velocity and rapid switching signal cognitive strain. Consider a digital fast."
        }

        return ScreenTimeForecast(
            projectedMillis = projected,
            currentVelocityMinutesPerHour = velocity,
            burnoutRisk = risk,
            burnoutScore = burnoutScore,
            reason = reason
        )
    }

    private fun computeDoomscrollSessions(apps: List<AppUsageInfo>): List<ContinuousDoomscrollSession> {
        return apps.filter {
            (it.category == AppCategory.SOCIAL || it.category == AppCategory.ENTERTAINMENT || it.category == AppCategory.GAMING) &&
            it.totalTimeForegroundMillis >= 30 * 60 * 1000L
        }.map {
            ContinuousDoomscrollSession(
                packageName = it.packageName,
                appLabel = it.appLabel,
                continuousMillis = it.totalTimeForegroundMillis,
                category = it.category
            )
        }
    }

    private fun computeHabitLoops(sessions: List<AppVisit>): List<AppHabitLoop> {
        val transitions = mutableMapOf<Pair<String, String>, MutableList<Long>>()
        val sorted = sessions.sortedBy { it.start }
        for (i in 0 until sorted.size - 1) {
            val curr = sorted[i]
            val next = sorted[i + 1]
            if (curr.pkg != next.pkg && next.follows(curr)) {
                transitions.getOrPut(Pair(curr.pkg, next.pkg)) { mutableListOf() }.add(next.duration)
            }
        }
        return transitions.map { (pair, durations) ->
            val triggerLabel = appIconHelper.getAppLabel(pair.first)
            val targetLabel = appIconHelper.getAppLabel(pair.second)
            val avgTime = durations.average().toLong()
            AppHabitLoop(
                triggerPackage = pair.first,
                triggerLabel = triggerLabel,
                targetPackage = pair.second,
                targetLabel = targetLabel,
                transitionCount = durations.size,
                averageTargetTimeMillis = avgTime
            )
        }.sortedByDescending { it.transitionCount }
    }

    private fun computeExecutiveBriefing(summaries: List<DailyUsageSummary>, topApps: List<AppUsageInfo>): WeeklyExecutiveBriefing {
        val totalTime = summaries.sumOf { it.totalScreenTimeMillis }
        val daysCount = maxOf(1, summaries.size)
        val dailyAvg = totalTime / daysCount
        val consciousReclaimed = (daysCount * 16 * 3600000L) - totalTime
        val topDistraction = topApps.find { it.isDistraction }?.appLabel

        val score = ((1.0 - (dailyAvg.toDouble() / (16.0 * 3600000.0))) * 100.0).toInt().coerceIn(10, 100)
        val risk = when {
            score >= 80 -> BurnoutRisk.LOW
            score >= 60 -> BurnoutRisk.MODERATE
            score >= 40 -> BurnoutRisk.ELEVATED
            else -> BurnoutRisk.HIGH
        }

        return WeeklyExecutiveBriefing(
            totalScreenTimeMillis = totalTime,
            dailyAverageMillis = dailyAvg,
            consciousReclaimedMillis = maxOf(0L, consciousReclaimed),
            topDistractionApp = topDistraction,
            lowestDailyUsageMillis = summaries.minOfOrNull { it.totalScreenTimeMillis } ?: 0L,
            burnoutRisk = risk,
            efficiencyScore = score
        )
    }
}
