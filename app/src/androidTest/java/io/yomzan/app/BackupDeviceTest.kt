package io.yomzan.app

import androidx.core.content.FileProvider
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import io.yomzan.app.core.util.DateTimeUtils
import io.yomzan.app.data.backup.*
import io.yomzan.app.data.local.YomzanDatabase
import io.yomzan.app.data.local.entity.*
import io.yomzan.app.data.local.preferences.UserPreferencesRepository
import io.yomzan.app.domain.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.util.UUID

/** Real Room, Android crypto and content URI round trip. Never opens the user's database. */
class BackupDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun restoreIncludesAllTablesAndRollsBackOnLateFailure() = runBlocking(Dispatchers.IO) {
        val db = Room.inMemoryDatabaseBuilder(context, YomzanDatabase::class.java).build()
        val folder = File(context.cacheDir, "reports").apply { mkdirs() }
        val file = File.createTempFile("backup-test-", ".yomzan", folder)
        val password = UUID.randomUUID().toString().toCharArray()
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val preferences = UserPreferencesRepository(context, db)
            val repository = BackupRepository(context, db, preferences)
            val day = DateTimeUtils.getStartOfDay(1_800_000_000_000L)
            val plan = BillingPlan(LocalDate.of(2026, 1, 31), BillingInterval.EVERY_28_DAYS, 70)
            val user = UserSettings(ThemeMode.AMOLED, AccentColorPreset.AMBER, true, 85, 0, plan, true)
            db.settingsDao().initialize(SettingsEntity.from(user, day))
            val usage = AppUsageEntity(1, day, "old.app", "Old", 1200, 3, day, true)
            val screen = DailySummaryEntity(day, 1200, "old.app", "Old", 1, day, true)
            db.usageDao().upsertDayUsageAndSummary(listOf(usage), screen)
            val traffic = AppDataUsageEntity(2, day, "system.uid.tethering", "Hotspot", 0, 0, 60, 40, false, true)
            val network = DailyDataUsageEntity(day, 1, 2, 3, 60, 40, 100, 100, 103, day)
            db.networkUsageDao().saveFullDailyDataUsage(network, listOf(traffic))
            val rule = AppOverrideEntity("old.app", "OTHER", true, 30, true, day)
            db.appOverrideDao().upsertOverride(rule)
            repository.save(uri, password)
            db.eraseHistory()
            assertEquals(user, preferences.userSettingsFlow.first())
            preferences.updateDailyGoalMinutes(222)
            val fresh = rule.copy(packageName = "fresh")
            db.appOverrideDao().upsertOverride(fresh)
            repository.inspect(uri, password).use { pending ->
                assertEquals(1, pending.info.appGoals)
                assertEquals(222, preferences.userSettingsFlow.first().dailyGoalMinutes)
                val raw = db.openHelper.writableDatabase
                raw.execSQL("CREATE TRIGGER stop_restore BEFORE INSERT ON app_custom_overrides BEGIN SELECT RAISE(ABORT, 'stop'); END")
                assertTrue(runCatching { repository.restore(pending, password) }.isFailure)
                raw.execSQL("DROP TRIGGER stop_restore")
                assertEquals(listOf(fresh), db.appOverrideDao().getAllOverridesDirect())
                assertEquals(222, preferences.userSettingsFlow.first().dailyGoalMinutes)
                assertNull(db.usageDao().getSummaryForDate(day))
                repository.restore(pending, password)
            }
            assertEquals(user, preferences.userSettingsFlow.first())
            assertEquals(day, preferences.lastCycleAlertAt())
            assertEquals(listOf(rule), db.appOverrideDao().getAllOverridesDirect())
            assertEquals(screen, db.usageDao().getSummaryForDate(day))
            assertEquals(listOf(usage), db.usageDao().getUsageForDateDirect(day))
            assertEquals(network, db.networkUsageDao().getDailySummary(day).first())
            assertEquals(listOf(traffic), db.networkUsageDao().getAppUsagesForDate(day).first())
        } finally {
            password.fill('\u0000')
            file.delete()
            db.close()
        }
    }
}
