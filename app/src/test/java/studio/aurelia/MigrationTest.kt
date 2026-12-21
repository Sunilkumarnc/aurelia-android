package studio.aurelia

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import studio.aurelia.data.JournalDatabase
import studio.aurelia.domain.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34])
class MigrationTest {
    @Test fun versionOneTasksSurviveUpgradeWithoutSampleRows() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        context.openOrCreateDatabase("journal.db",Context.MODE_PRIVATE,null).use {old->
            old.execSQL("""
                CREATE TABLE tasks (id TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL,
                category TEXT NOT NULL, priority TEXT NOT NULL, reminderAt INTEGER,
                done INTEGER NOT NULL, createdAt INTEGER NOT NULL)
            """.trimIndent())
            old.execSQL("INSERT INTO tasks VALUES ('old','Make prints','Creative','Important',1710000000000,0,1600000000000)")
            old.execSQL("INSERT INTO tasks VALUES ('done','Finish notes','Study','Soft',NULL,1,1590000000000)")
            old.version=1
        }
        val database=JournalDatabase.open(context)
        try {
            val entries=runBlocking {database.tasks().all()}
            assertEquals(2,entries.size)
            assertEquals("Make prints",entries.first().title)
            assertEquals(Category.Other,entries.first().category)
            assertEquals(1710000000000L,entries.first().dueAt)
            assertEquals(Alert.At,entries.first().alert)
            assertEquals(Priority.Important,entries.first().priority)
            assertEquals(Repeat.None,entries.first().recurrence)
            assertEquals(Alert.Off,entries.last().alert)
            assertTrue(entries.last().done)
        } finally { database.close() }
    }
}
