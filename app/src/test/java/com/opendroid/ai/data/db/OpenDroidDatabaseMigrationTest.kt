package com.opendroid.ai.data.db

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.opendroid.ai.data.db.entities.ChatSessionEntity
import com.opendroid.ai.data.db.entities.ConversationEntity
import com.opendroid.ai.di.DatabaseModule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Avoids [com.opendroid.ai.OpenDroidApp] so Robolectric does not need the
 * Android Keystore used by SecurePrefs during Application.onCreate.
 */
class MigrationTestApplication : Application()

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = MigrationTestApplication::class)
class OpenDroidDatabaseMigrationTest {

    // Consumes the exported schemas in app/schemas (wired into test assets in
    // app/build.gradle) and validates migrated databases against them.
    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        OpenDroidDatabase::class.java
    )

    // Room 2.7+ compares the open helper's configured name against the fully
    // resolved database path, so the helper must be addressed by absolute path.
    private val databasePath: String
        get() = ApplicationProvider.getApplicationContext<Context>()
            .getDatabasePath(TEST_DATABASE).absolutePath

    @Test
    fun `migration 6 to 7 preserves existing data and creates the exact crash log schema`() {
        // Creates a real version-6 database from the exported 6.json schema.
        helper.createDatabase(databasePath, 6).use { db ->
            db.execSQL(
                """
                INSERT INTO memories (`key`, `value`, `type`, `timestamp`, `ttlHours`, `category`)
                VALUES ('preferred-model', 'claude-sonnet', 'PREFERENCE', 1234, -1, 'FACT')
                """.trimIndent()
            )
        }

        // Validates the migrated schema (crash_logs columns and index included)
        // against the exported 7.json, table by table.
        val migrated = helper.runMigrationsAndValidate(
            databasePath, 7, true, OpenDroidDatabase.MIGRATION_6_7
        )

        migrated.query(
            "SELECT `value`, `timestamp` FROM memories WHERE `key` = 'preferred-model'"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("claude-sonnet", cursor.getString(0))
            assertEquals(1234L, cursor.getLong(1))
        }
    }

    @Test
    fun `migration 6 to 7 is safe to run against an existing crash_logs table`() {
        // Room wraps each migration in a transaction, so crash recovery does
        // not need the IF NOT EXISTS guards. They promise something narrower:
        // running the migration when crash_logs already exists and holds data
        // must neither throw nor clobber the table.
        val db = helper.createDatabase(databasePath, 7)
        db.execSQL(
            """
            INSERT INTO crash_logs (`timestamp`, `exceptionClass`, `message`, `threadName`, `stackTrace`,
                `appVersionName`, `appVersionCode`, `androidRelease`, `androidSdkInt`,
                `deviceManufacturer`, `deviceModel`)
            VALUES (1, 'java.lang.RuntimeException', 'boom', 'main', 'trace', '1.0.2', 3, '15', 35, 'Robolectric', 'JVM')
            """.trimIndent()
        )

        OpenDroidDatabase.MIGRATION_6_7.migrate(db)

        db.query("SELECT `message` FROM crash_logs").use { cursor ->
            assertEquals(1, cursor.count)
            assertTrue(cursor.moveToFirst())
            assertEquals("boom", cursor.getString(0))
        }
    }

    @Test
    fun `full migration chain from 1 to 7 produces the current schema and keeps data`() {
        createVersion1Database(TEST_DATABASE)

        // Runs every migration in sequence and validates the final schema
        // against the exported 7.json.
        val migrated = helper.runMigrationsAndValidate(
            databasePath, 7, true,
            OpenDroidDatabase.MIGRATION_1_2,
            OpenDroidDatabase.MIGRATION_2_3,
            OpenDroidDatabase.MIGRATION_3_4,
            OpenDroidDatabase.MIGRATION_4_5,
            OpenDroidDatabase.MIGRATION_5_6,
            OpenDroidDatabase.MIGRATION_6_7
        )

        // Pre-existing chat history survives and is attached to the session
        // backfilled by MIGRATION_5_6.
        migrated.query(
            "SELECT `text`, `sessionId` FROM conversations WHERE `id` = 'msg-1'"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("hello", cursor.getString(0))
            assertEquals("default_session", cursor.getString(1))
        }
        migrated.query(
            "SELECT `value` FROM memories WHERE `key` = 'preferred-model'"
        ).use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("claude-sonnet", cursor.getString(0))
        }
    }

    @Test
    fun `migration 8 to 9 preserves existing data and creates all 8 social tables`() {
        val db = helper.createDatabase(databasePath, 8)
        db.execSQL(
            """
            INSERT INTO memories (`key`, `value`, `type`, `timestamp`, `ttlHours`, `category`)
            VALUES ('social-test-key', 'social-test-val', 'SEMANTIC', 9999, -1, 'FACT')
            """.trimIndent()
        )

        OpenDroidDatabase.MIGRATION_8_9.migrate(db)

        // Verify pre-existing data survives
        db.query("SELECT `value` FROM memories WHERE `key` = 'social-test-key'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("social-test-val", cursor.getString(0))
        }

        // Verify all 8 social tables are queryable and functional
        db.execSQL(
            """
            INSERT INTO social_accounts (`id`, `platform`, `username`, `displayName`, `status`, `permissionsJson`, `connectedAt`)
            VALUES ('acc-1', 'x', 'testuser', 'Test User', 'CONNECTED', '["READ_POSTS"]', 1000)
            """.trimIndent()
        )

        db.query("SELECT `username`, `platform` FROM social_accounts WHERE `id` = 'acc-1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("testuser", cursor.getString(0))
            assertEquals("x", cursor.getString(1))
        }

        db.execSQL(
            """
            INSERT INTO social_posts (`id`, `accountId`, `platform`, `content`, `mediaUrlsJson`, `status`, `contentType`, `requiresApproval`, `likesCount`, `commentsCount`, `sharesCount`, `savesCount`, `viewsCount`, `reach`, `impressions`, `engagementRate`, `createdAt`, `updatedAt`)
            VALUES ('post-1', 'acc-1', 'x', 'Hello world', '[]', 'DRAFT', 'ANNOUNCEMENT', 1, 0, 0, 0, 0, 0, 0, 0, 0.0, 1000, 1000)
            """.trimIndent()
        )

        db.query("SELECT `content`, `requiresApproval` FROM social_posts WHERE `id` = 'post-1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Hello world", cursor.getString(0))
            assertEquals(1, cursor.getInt(1))
        }
    }

    @Test
    fun `migration 7 to 8 keeps existing data and matches the exported 8 schema`() {
        helper.createDatabase(databasePath, 7).use { db ->
            db.execSQL(
                """
                INSERT INTO memories (`key`, `value`, `type`, `timestamp`, `ttlHours`, `category`)
                VALUES ('preferred-model', 'claude-sonnet', 'PREFERENCE', 1234, -1, 'FACT')
                """.trimIndent()
            )
        }

        // Validates habit_events / habit_routines (columns and indices) against 8.json.
        val migrated = helper.runMigrationsAndValidate(
            databasePath, 8, true, OpenDroidDatabase.MIGRATION_7_8
        )

        migrated.query("SELECT `value` FROM memories WHERE `key` = 'preferred-model'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("claude-sonnet", cursor.getString(0))
        }
    }

    @Test
    fun `migration 8 to 9 matches the exported 9 schema`() {
        helper.createDatabase(databasePath, 8).close()

        // The data test above runs MIGRATION_8_9 directly; this one validates all
        // eight social tables (columns and indices) against 9.json.
        helper.runMigrationsAndValidate(databasePath, 9, true, OpenDroidDatabase.MIGRATION_8_9)
    }

    @Test
    fun `migration 9 to 10 keeps existing comments with no account and matches the exported 10 schema`() {
        helper.createDatabase(databasePath, 9).use { db ->
            db.execSQL(
                """
                INSERT INTO social_comments (`id`, `platformCommentId`, `platform`, `authorName`, `content`, `timestamp`, `isAnswered`, `replyStatus`, `sentiment`, `category`, `priority`)
                VALUES ('comment-1', '42', 'x', 'someone', 'a question', 1000, 0, 'NONE', 'NEUTRAL', 'GENERAL', 'NORMAL')
                """.trimIndent()
            )
        }

        val migrated = helper.runMigrationsAndValidate(databasePath, 10, true, OpenDroidDatabase.MIGRATION_9_10)

        migrated.query("SELECT `content`, `accountId` FROM social_comments WHERE `id` = 'comment-1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("a question", cursor.getString(0))
            assertTrue(cursor.isNull(1))
        }
    }

    @Test
    fun `migration 10 to 11 keeps analytics and inbox rows and matches the exported 11 schema`() {
        helper.createDatabase(databasePath, 10).use { db ->
            db.execSQL(
                """
                INSERT INTO social_analytics_snapshots (`id`, `accountId`, `platform`, `timestamp`, `followersCount`, `followingCount`, `postsCount`, `totalLikes`, `totalComments`, `totalShares`, `totalViews`, `reach`, `impressions`, `engagementRate`, `subscribersCount`, `profileVisits`, `linkClicks`, `periodLabel`)
                VALUES ('snap-1', 'acct', 'telegram', 1000, 1420, 0, 45, 0, 320, 0, 18400, 0, 0, 4.2, 0, 0, 0, 'SNAPSHOT_DAILY')
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO social_interactions (`id`, `platform`, `accountId`, `authorName`, `type`, `category`, `priority`, `content`, `timestamp`, `status`)
                VALUES ('tg_upd_1', 'telegram', 'acct', 'someone', 'DIRECT_MESSAGE', 'GENERAL', 'NORMAL', 'hi', 1000, 'RESOLVED')
                """.trimIndent()
            )
        }

        val migrated = helper.runMigrationsAndValidate(databasePath, 11, true, OpenDroidDatabase.MIGRATION_10_11)

        migrated.query("SELECT `followersCount`, `totalViews`, `engagementRate` FROM social_analytics_snapshots WHERE `id` = 'snap-1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(1420, cursor.getInt(0))
            assertEquals(18400, cursor.getInt(1))
            assertEquals(4.2f, cursor.getFloat(2), 0.001f)
        }
        migrated.execSQL("INSERT INTO social_analytics_snapshots (`id`, `accountId`, `platform`, `timestamp`, `periodLabel`) VALUES ('snap-2', 'acct', 'telegram', 2000, 'SNAPSHOT_DAILY')")
        migrated.query("SELECT `status`, `replyTargetId` FROM social_interactions WHERE `id` = 'tg_upd_1'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("RESOLVED", cursor.getString(0))
            assertTrue(cursor.isNull(1))
        }
    }

    @Test
    fun `migration 11 to 13 indexes history without changing existing rows`() {
        helper.createDatabase(databasePath, 11).use { db ->
            db.execSQL("INSERT INTO conversations (id, text, sender, timestamp, sessionId) VALUES ('a','hello','USER',7,'chat')")
            db.execSQL("""
                INSERT INTO notifications
                (packageName, appName, title, text, timestamp, category, isAutoReplied, isRead, contactName)
                VALUES ('app','App','title','message',9,'MESSAGE',0,0,'Alex')
            """)
            db.execSQL("""
                INSERT INTO task_history (stepId, planId, description, actionType, paramsJson, success, timestamp)
                VALUES ('step','plan','task','TEST','{}',1,8)
            """)
        }
        val db = helper.runMigrationsAndValidate(databasePath, 13, true, OpenDroidDatabase.MIGRATION_11_13)
        val queries = mapOf(
            "SELECT text FROM conversations WHERE sessionId='chat' ORDER BY timestamp DESC, rowid DESC LIMIT 1" to "hello",
            "SELECT text FROM notifications ORDER BY timestamp DESC LIMIT 1" to "message",
            "SELECT text FROM notifications WHERE packageName='app' AND contactName='Alex' ORDER BY timestamp DESC" to "message",
            "SELECT description FROM task_history WHERE planId='plan' ORDER BY timestamp, id" to "task"
        )
        for ((query, expected) in queries) {
            db.query(query).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals(expected, cursor.getString(0))
            }
            db.query("EXPLAIN QUERY PLAN $query").use { cursor ->
                val plan = buildList {
                    while (cursor.moveToNext()) add(cursor.getString(3))
                }.joinToString()
                assertTrue(plan, "USING INDEX" in plan && "TEMP B-TREE" !in plan)
            }
        }
    }

    @Test
    fun `migration from 12 restores the index for scoped tail deletes`() {
        helper.createDatabase(databasePath, 12).use { db ->
            db.execSQL("INSERT INTO conversations (id, text, sender, timestamp, sessionId) VALUES ('a','hello','USER',7,'chat')")
        }
        val db = helper.runMigrationsAndValidate(databasePath, 13, true, OpenDroidDatabase.MIGRATION_12_13)
        db.query("SELECT text FROM conversations WHERE sessionId='chat'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("hello", cursor.getString(0))
        }
        db.query("""
            EXPLAIN QUERY PLAN DELETE FROM conversations WHERE sessionId='chat'
            AND rowid >= (SELECT rowid FROM conversations WHERE id='a' AND sessionId='chat')
        """).use { cursor ->
            val plan = buildList { while (cursor.moveToNext()) add(cursor.getString(3)) }.joinToString()
            assertTrue(plan, "index_conversations_sessionId " in plan && "rowid>" in plan)
        }
    }

    @Test
    fun `session count includes inactive chats and distinguishes an empty database`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, OpenDroidDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val dao = database.chatSessionDao()
            assertEquals(0, dao.observeCount().first())
            dao.insert(ChatSessionEntity("a", "first", 1, 1, true))
            dao.insert(ChatSessionEntity("b", "second", 2, 2))
            assertEquals(2, dao.observeCount().first())
            dao.delete("a")
            assertEquals(1, dao.observeCount().first())
        } finally {
            database.close()
        }
    }

    @Test
    fun `recent chat keeps insertion order for timestamp ties and excludes other sessions`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, OpenDroidDatabase::class.java)
            .allowMainThreadQueries().build()
        try {
            val dao = database.conversationDao()
            val first = ConversationEntity("z", "one", "USER", 42, sessionId = "chat")
            dao.insertMessage(first)
            dao.insertMessage(first.copy(id = "a", text = "two"))
            dao.insertMessage(first.copy(id = "b", sessionId = "other", timestamp = 43))
            assertEquals(listOf("z", "a"), dao.getMessagesForSession("chat").first().map { it.id })
            assertEquals("a", dao.getLastMessagesForSession("chat", 1).single().id)
            assertTrue(dao.getLastMessagesForSession("chat", 0).isEmpty())
            dao.deleteMessageAndAfter("chat", "b")
            assertEquals(2, dao.getMessagesForSession("chat").first().size)
            dao.deleteMessageAndAfter("chat", "a")
            assertEquals("z", dao.getMessagesForSession("chat").first().single().id)
            assertEquals("b", dao.getMessagesForSession("other").first().single().id)
        } finally {
            database.close()
        }
    }

    @Test
    fun `the app's database builder upgrades a version 1 database without losing data`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        createVersion1Database(APP_DATABASE)

        // DatabaseModule is what the app ships: if a migration were missing from its
        // addMigrations list, or produced a schema that differs from the entities,
        // opening the database here would throw instead of upgrading it.
        val database = DatabaseModule.provideDatabase(context)
        try {
            val db = database.openHelper.writableDatabase
            assertEquals(13, db.version)
            db.query("SELECT `text`, `sessionId` FROM conversations WHERE `id` = 'msg-1'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("hello", cursor.getString(0))
                assertEquals("default_session", cursor.getString(1))
            }
            db.query("SELECT `value` FROM memories WHERE `key` = 'preferred-model'").use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("claude-sonnet", cursor.getString(0))
            }
        } finally {
            database.close()
            context.deleteDatabase(APP_DATABASE)
        }
    }

    /**
     * Version 1 predates schema export (app/schemas starts at 6.json), so the v1
     * database is created by hand: every table that no MIGRATION_* creates must
     * already have existed at version 1. Seeds one chat message and one memory.
     */
    private fun createVersion1Database(name: String) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase(name)
        FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(context.getDatabasePath(name).absolutePath)
                .callback(V1SchemaCallback())
                .build()
        ).writableDatabase.use { db ->
            db.execSQL(
                """
                INSERT INTO conversations (`id`, `text`, `sender`, `timestamp`, `modelBadge`)
                VALUES ('msg-1', 'hello', 'USER', 42, NULL)
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO memories (`key`, `value`, `type`, `timestamp`, `ttlHours`, `category`)
                VALUES ('preferred-model', 'claude-sonnet', 'PREFERENCE', 1234, -1, 'FACT')
                """.trimIndent()
            )
        }
    }

    private class V1SchemaCallback : SupportSQLiteOpenHelper.Callback(1) {
        override fun onCreate(db: SupportSQLiteDatabase) {
            V1_CREATE_STATEMENTS.forEach(db::execSQL)
        }

        override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }

    private companion object {
        const val TEST_DATABASE = "migration-test"

        /** The name [DatabaseModule.provideDatabase] opens. */
        const val APP_DATABASE = "opendroid_database"

        // The version-1 schema: the current schema minus everything the
        // migrations add (contactPickerData 1->2, notifications 2->3 with
        // senderEmail 3->4, models 4->5, chat_sessions + sessionId 5->6,
        // crash_logs 6->7).
        val V1_CREATE_STATEMENTS = listOf(
            "CREATE TABLE IF NOT EXISTS `conversations` (`id` TEXT NOT NULL, `text` TEXT NOT NULL, `sender` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, `modelBadge` TEXT, PRIMARY KEY(`id`))",
            "CREATE TABLE IF NOT EXISTS `plans` (`planId` TEXT NOT NULL, `goal` TEXT NOT NULL, `estimatedDuration` TEXT NOT NULL, `estimatedSteps` INTEGER NOT NULL, `stepsJson` TEXT NOT NULL, `status` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`planId`))",
            "CREATE TABLE IF NOT EXISTS `memories` (`key` TEXT NOT NULL, `value` TEXT NOT NULL, `type` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, `ttlHours` INTEGER NOT NULL, `category` TEXT NOT NULL, PRIMARY KEY(`key`))",
            "CREATE TABLE IF NOT EXISTS `task_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `stepId` TEXT NOT NULL, `planId` TEXT NOT NULL, `description` TEXT NOT NULL, `actionType` TEXT NOT NULL, `paramsJson` TEXT NOT NULL, `success` INTEGER NOT NULL, `resultData` TEXT, `errorMessage` TEXT, `timestamp` INTEGER NOT NULL)",
            "CREATE TABLE IF NOT EXISTS `macros` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `trigger` TEXT NOT NULL, `stepsJson` TEXT NOT NULL, `isSystem` INTEGER NOT NULL, `isEnabled` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            "CREATE TABLE IF NOT EXISTS `unknown_actions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `attemptedAction` TEXT NOT NULL, `goal` TEXT NOT NULL, `timestamp` INTEGER NOT NULL, `fixStatus` TEXT NOT NULL, `wasAutoFixed` INTEGER NOT NULL, `fixedWith` TEXT)"
        )
    }
}
