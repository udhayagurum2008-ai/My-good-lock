package com.example

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RoomMigrationTest {

    @Test
    fun migrateFromVersion1ThroughVersion5PreservesUserDataAndCreatesFaultLogs() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dbName = "migration_test_v1_to_v5.db"
        context.deleteDatabase(dbName)

        val callback = object : SupportSQLiteOpenHelper.Callback(1) {
            override fun onCreate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `module_states` (
                        `moduleId` TEXT NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `lastError` TEXT,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`moduleId`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `saved_system_settings` (
                        `settingNamespace` TEXT NOT NULL,
                        `settingKey` TEXT NOT NULL,
                        `originalValue` TEXT,
                        `isNullOriginal` INTEGER NOT NULL,
                        `savedByModule` TEXT NOT NULL,
                        `savedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`settingNamespace`, `settingKey`)
                    )
                    """.trimIndent(),
                )
            }

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }

        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(callback)
                .build(),
        )

        val db = helper.writableDatabase
        try {
            db.execSQL(
                "INSERT INTO module_states (moduleId, enabled, lastError, updatedAt) VALUES ('edge_gestures', 1, NULL, 12345)",
            )
            db.execSQL(
                "INSERT INTO saved_system_settings (settingNamespace, settingKey, originalValue, isNullOriginal, savedByModule, savedAt) VALUES ('system', 'screen_brightness', '80', 0, 'sound_modes', 12346)",
            )

            AppDatabase.ALL_MIGRATIONS.forEach { migration ->
                migration.migrate(db)
            }

            db.query("SELECT enabled, updatedAt FROM module_states WHERE moduleId = 'edge_gestures'").use { c ->
                assertTrue("Expected migrated module_states row", c.moveToFirst())
                assertEquals(1, c.getInt(0))
                assertEquals(12345L, c.getLong(1))
            }

            db.query("SELECT originalValue FROM saved_system_settings WHERE settingNamespace = 'system' AND settingKey = 'screen_brightness'").use { c ->
                assertTrue("Expected migrated saved_system_settings row", c.moveToFirst())
                assertEquals("80", c.getString(0))
            }

            // Confirm v5 module_fault_logs table accepts inserts and queries
            db.execSQL(
                "INSERT INTO module_fault_logs (moduleId, errorType, message, timestamp) VALUES ('edge_glow', 'IllegalStateException', 'boom', 99999)",
            )
            db.query("SELECT moduleId, errorType, message, timestamp FROM module_fault_logs").use { c ->
                assertTrue("Expected inserted module_fault_logs row", c.moveToFirst())
                assertEquals("edge_glow", c.getString(0))
                assertEquals("IllegalStateException", c.getString(1))
                assertEquals("boom", c.getString(2))
                assertEquals(99999L, c.getLong(3))
            }

            // Confirm intermediate tables from migrations 1->2, 2->3, 3->4 exist
            val expectedTables = setOf(
                "gesture_bindings",
                "hidden_gesture_apps",
                "side_panel_items",
                "notification_history",
                "excluded_notification_apps",
                "edge_glow_apps",
                "phone_log_events",
                "sound_mode_profiles",
                "sound_snapshot",
                "edge_touch_guard_apps",
                "module_fault_logs",
            )
            val actualTables = mutableSetOf<String>()
            db.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { c ->
                while (c.moveToNext()) actualTables.add(c.getString(0))
            }
            assertTrue(
                "Missing tables after migrations: ${expectedTables - actualTables}",
                actualTables.containsAll(expectedTables),
            )
        } finally {
            db.close()
            helper.close()
            context.deleteDatabase(dbName)
        }
    }
}
