package studio.aurelia.data

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import studio.aurelia.domain.Task
import studio.aurelia.domain.Entry
import studio.aurelia.domain.demoTasks

@Entity(tableName = "tasks", primaryKeys = ["id"])
data class TaskRecord(@Embedded val task: Task)
@Entity(tableName="history",primaryKeys=["key"])
data class HistoryRecord(@Embedded val entry:Entry)

@Dao
interface TaskDao {
    @Query("SELECT * FROM tasks ORDER BY createdAt DESC, id") fun observe(): Flow<List<Task>>
    @Query("SELECT * FROM tasks ORDER BY createdAt DESC, id") suspend fun all(): List<Task>
    @Query("SELECT * FROM tasks WHERE done=0 AND archived=0 AND (reminderAt IS NOT NULL OR (recurrence!='None' AND alert!='Off'))")
    suspend fun pendingAlerts():List<Task>
    @Query("SELECT * FROM tasks WHERE id = :id") suspend fun find(id: String): Task?
    @Insert suspend fun insert(row: TaskRecord)
    @Update suspend fun update(row: TaskRecord)
    @Query("UPDATE tasks SET focusedMinutes = focusedMinutes + :minutes, creditedSession = :session, lastCompletion = CASE WHEN done=1 THEN lastCompletion ELSE NULL END WHERE id = :id AND (creditedSession IS NULL OR creditedSession != :session)")
    suspend fun credit(id: String, minutes: Int, session: Long)
    @Query("DELETE FROM tasks WHERE id = :id") suspend fun delete(id: String)
    @Query("DELETE FROM tasks") suspend fun clear()
    @Query("SELECT * FROM tasks WHERE seriesId=:id AND completedAt=:stamp") suspend fun occurrence(id:String,stamp:Long):Task?
    @Query("SELECT * FROM tasks WHERE seriesId=:id AND dueAt=:due AND done=1 ORDER BY completedAt DESC LIMIT 1")
    suspend fun completedOccurrence(id:String,due:Long):Task?
    @Query("SELECT * FROM history ORDER BY stamp DESC") fun history(): Flow<List<Entry>>
    @Insert(onConflict=OnConflictStrategy.REPLACE) suspend fun log(entry:HistoryRecord)
    @Insert(onConflict=OnConflictStrategy.IGNORE) suspend fun recordOnce(entry:HistoryRecord):Long
    @Query("SELECT * FROM history WHERE `key`=:key") suspend fun entry(key:String):Entry?
    @Query("DELETE FROM history") suspend fun clearHistory()
    @Query("UPDATE tasks SET pinnedDay=NULL, lastCompletion=NULL WHERE pinnedDay=:day AND done=0") suspend fun unpin(day:Long)
    @Query("UPDATE tasks SET pinnedDay=:day, lastCompletion=NULL WHERE id IN (:ids) AND done=0 AND archived=0") suspend fun pin(ids:List<String>,day:Long)
    @Query("UPDATE tasks SET lastCompletion=NULL WHERE id=:id AND lastCompletion=:stamp")
    suspend fun invalidateUndo(id:String,stamp:Long)
    @Query("SELECT COUNT(*) FROM tasks WHERE shortcut='Document' AND destination=:destination")
    suspend fun documentUses(destination:String):Int
}

@Database(entities = [TaskRecord::class,HistoryRecord::class], version = 2, exportSchema = true)
abstract class JournalDatabase : RoomDatabase() {
    abstract fun tasks(): TaskDao

    companion object {
        val upgrade = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                for (name in listOf("dueAt","completedAt","creditedSession","pinnedDay","deliveredAt","lastCompletion"))
                    db.execSQL("ALTER TABLE tasks ADD COLUMN $name INTEGER")
                for (name in listOf("allDay","monthDay","inbox","archived","focusedMinutes","habit","intervalDays"))
                    db.execSQL("ALTER TABLE tasks ADD COLUMN $name INTEGER NOT NULL DEFAULT ${if (name=="intervalDays") 2 else 0}")
                for ((key,value) in mapOf("notes" to "", "steps" to "", "recurrence" to "None", "alert" to "Off", "energy" to "Normal",
                    "shortcut" to "None","destination" to "","importance" to "Gentle"))
                    db.execSQL("ALTER TABLE tasks ADD COLUMN $key TEXT NOT NULL DEFAULT '$value'")
                db.execSQL("ALTER TABLE tasks ADD COLUMN estimate INTEGER NOT NULL DEFAULT 15")
                db.execSQL("ALTER TABLE tasks ADD COLUMN leadMinutes INTEGER NOT NULL DEFAULT 30")
                db.execSQL("ALTER TABLE tasks ADD COLUMN seriesId TEXT")
                db.execSQL("CREATE TABLE history (`key` TEXT NOT NULL PRIMARY KEY, kind TEXT NOT NULL, stamp INTEGER NOT NULL, subject TEXT NOT NULL, detail TEXT NOT NULL, minutes INTEGER NOT NULL)")
                db.execSQL("UPDATE tasks SET dueAt=reminderAt, alert='At' WHERE reminderAt IS NOT NULL")
                db.execSQL("UPDATE tasks SET category='Other' WHERE category='Creative'")
            }
        }
        fun open(context: Context) = Room.databaseBuilder(context, JournalDatabase::class.java, "journal.db")
            .addMigrations(upgrade)
            .addCallback(object : Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    demoTasks().forEach {
                        db.execSQL(
                            """INSERT INTO tasks (id,title,category,priority,reminderAt,done,createdAt,
                               notes,dueAt,allDay,recurrence,intervalDays,monthDay,alert,energy,steps,inbox,archived,focusedMinutes,habit,
                               estimate,leadMinutes,importance,shortcut,destination)
                               VALUES (?,?,?,?,?,0,?,'',?,0,'None',2,0,?,'Normal','',?,0,0,0,?,30,'Gentle','None','')""",
                            arrayOf(it.id,it.title,it.category.name,it.priority.name,it.reminderAt,it.createdAt,
                                it.dueAt,it.alert.name,if (it.inbox) 1 else 0,it.estimate)
                        )
                    }
                }
            }).build()
    }
}
