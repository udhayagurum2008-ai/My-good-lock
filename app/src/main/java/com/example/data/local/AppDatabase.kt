package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ModuleStateEntity::class,
        SavedSystemSettingEntity::class,
        GestureBindingEntity::class,
        HiddenGestureAppEntity::class,
        SidePanelItemEntity::class,
        NotificationHistoryEntity::class,
        ExcludedNotificationAppEntity::class,
        EdgeGlowAppEntity::class,
        PhoneLogEventEntity::class,
        SoundModeProfileEntity::class,
        SoundSnapshotEntity::class,
        EdgeTouchGuardAppEntity::class,
        ModuleFaultLogEntity::class,
    ],
    version = 5,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun moduleStateDao(): ModuleStateDao
    abstract fun savedSystemSettingDao(): SavedSystemSettingDao
    abstract fun gestureBindingDao(): GestureBindingDao
    abstract fun hiddenGestureAppDao(): HiddenGestureAppDao
    abstract fun sidePanelItemDao(): SidePanelItemDao
    abstract fun notificationHistoryDao(): NotificationHistoryDao
    abstract fun excludedNotificationAppDao(): ExcludedNotificationAppDao
    abstract fun edgeGlowAppDao(): EdgeGlowAppDao
    abstract fun phoneLogDao(): PhoneLogDao
    abstract fun soundModeProfileDao(): SoundModeProfileDao
    abstract fun soundSnapshotDao(): SoundSnapshotDao
    abstract fun edgeTouchGuardAppDao(): EdgeTouchGuardAppDao
    abstract fun moduleFaultLogDao(): ModuleFaultLogDao

    companion object {
        const val DB_NAME = "my_good_lock.db"

        /**
         * Phase 0 -> Phase 1 migration. Preserves module_states and saved_system_settings.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `gesture_bindings` (
                        `side` TEXT NOT NULL,
                        `swipeType` TEXT NOT NULL,
                        `actionType` TEXT NOT NULL,
                        `targetPackage` TEXT,
                        `targetLabel` TEXT,
                        PRIMARY KEY(`side`, `swipeType`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `hidden_gesture_apps` (
                        `packageName` TEXT NOT NULL,
                        `appLabel` TEXT NOT NULL,
                        PRIMARY KEY(`packageName`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `side_panel_items` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `actionType` TEXT,
                        `packageName` TEXT,
                        `label` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        /**
         * Phase 1 -> Phase 2 migration. Adds Notification History, exclusions,
         * Edge Glow app filter, and Phone Log tables without touching existing rows.
         */
        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `notification_history` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `notificationKey` TEXT NOT NULL,
                        `packageName` TEXT NOT NULL,
                        `appLabel` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `text` TEXT NOT NULL,
                        `postedAt` INTEGER NOT NULL,
                        `removedAt` INTEGER,
                        `wasDismissed` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_notification_history_postedAt` ON `notification_history` (`postedAt`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_notification_history_packageName` ON `notification_history` (`packageName`)",
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `excluded_notification_apps` (
                        `packageName` TEXT NOT NULL,
                        `appLabel` TEXT NOT NULL,
                        `addedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`packageName`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `edge_glow_apps` (
                        `packageName` TEXT NOT NULL,
                        `appLabel` TEXT NOT NULL,
                        PRIMARY KEY(`packageName`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `phone_log_events` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `eventType` TEXT NOT NULL,
                        `summary` TEXT NOT NULL,
                        `packageName` TEXT,
                        `appLabel` TEXT,
                        `likelyCause` TEXT,
                        `timestamp` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_phone_log_events_timestamp` ON `phone_log_events` (`timestamp`)",
                )
            }
        }

        /**
         * Phase 2 -> Phase 3 migration. Adds Sound Mode profiles, reversible sound
         * snapshot, and Edge Touch Guard app exclusion tables.
         */
        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sound_mode_profiles` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `iconKey` TEXT NOT NULL,
                        `mediaPercent` INTEGER NOT NULL,
                        `ringPercent` INTEGER NOT NULL,
                        `notificationPercent` INTEGER NOT NULL,
                        `alarmPercent` INTEGER NOT NULL,
                        `ringerMode` INTEGER NOT NULL,
                        `isBuiltIn` INTEGER NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sound_snapshot` (
                        `id` INTEGER NOT NULL,
                        `mediaVolume` INTEGER NOT NULL,
                        `ringVolume` INTEGER NOT NULL,
                        `notificationVolume` INTEGER NOT NULL,
                        `alarmVolume` INTEGER NOT NULL,
                        `ringerMode` INTEGER NOT NULL,
                        `appliedModeId` TEXT NOT NULL,
                        `capturedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `edge_touch_guard_apps` (
                        `packageName` TEXT NOT NULL,
                        `appLabel` TEXT NOT NULL,
                        PRIMARY KEY(`packageName`)
                    )
                    """.trimIndent(),
                )
            }
        }

        /**
         * v4 -> v5 migration. Adds local fault-boundary audit log table without touching user data.
         */
        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `module_fault_logs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `moduleId` TEXT NOT NULL,
                        `errorType` TEXT NOT NULL,
                        `message` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_module_fault_logs_timestamp` ON `module_fault_logs` (`timestamp`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_module_fault_logs_moduleId` ON `module_fault_logs` (`moduleId`)",
                )
            }
        }

        val ALL_MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
        )

        fun build(context: Context): AppDatabase {
            return Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                DB_NAME,
            )
                .addMigrations(*ALL_MIGRATIONS)
                .build()
        }
    }
}
