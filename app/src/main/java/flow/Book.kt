package flow

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import com.google.i18n.phonenumbers.PhoneNumberUtil

data class Line(val raw: String, val label: String)
data class Person(val key: String, val name: String, val photo: String?, val lines: List<Line>) {
    private val index = clean(name) + "|" + lines.joinToString("|") { clean(it.raw) }
    fun matches(query: String) = matchesClean(clean(query))
    fun matchesClean(query: String) = query in index
    fun preferred(raw: String?) = if (raw == null) lines.singleOrNull() else lines.find { it.raw == raw }
}

fun clean(text: String) = text.lowercase().filter(Char::isLetterOrDigit)
fun international(raw: String, region: String): String? {
    if (!raw.matches(Regex("[+0-9 ().-]+"))) return null
    val util = PhoneNumberUtil.getInstance()
    return runCatching {
        val parsed = util.parse(raw, region)
        if (util.isValidNumber(parsed)) util.format(parsed, PhoneNumberUtil.PhoneNumberFormat.E164) else null
    }.getOrNull()
}

@Entity
data class Star(@PrimaryKey val key: String, val position: Int, val preferred: String? = null)
@Entity
data class Circle(@PrimaryKey(autoGenerate = true) val id: Long = 0, val title: String)
@Entity(primaryKeys = ["key", "groupId"])
data class Member(val key: String, val groupId: Long)

@Dao
abstract class Library {
    @Query("SELECT * FROM Star ORDER BY position") abstract fun stars(): Flow<List<Star>>
    @Query("SELECT * FROM Circle ORDER BY id") abstract fun groups(): Flow<List<Circle>>
    @Query("SELECT * FROM Member") abstract fun members(): Flow<List<Member>>
    @Query("SELECT * FROM Star WHERE `key`=:key") abstract suspend fun find(key: String): Star?
    @Query("SELECT COALESCE(MAX(position),-1)+1 FROM Star") abstract suspend fun next(): Int
    @Insert(onConflict = OnConflictStrategy.IGNORE) abstract suspend fun insert(row: Star)
    @Upsert abstract suspend fun save(group: Circle)
    @Upsert abstract suspend fun join(member: Member)
    @Delete abstract suspend fun leave(member: Member)
    @Query("DELETE FROM Member WHERE groupId=:id") abstract suspend fun clearGroup(id: Long)
    @Query("DELETE FROM Circle WHERE id=:id") abstract suspend fun deleteGroup(id: Long)
    @Transaction open suspend fun drop(id: Long) { clearGroup(id); deleteGroup(id) }
    @Query("DELETE FROM Member WHERE `key`=:key") abstract suspend fun clear(key: String)
    @Query("DELETE FROM Star WHERE `key`=:key") abstract suspend fun delete(key: String)
    @Transaction open suspend fun remove(key: String) { clear(key); delete(key) }
    @Transaction open suspend fun add(keys: List<String>) {
        var pos = next()
        keys.distinct().forEach { insert(Star(it, pos++)) }
    }
    @Query("UPDATE Star SET preferred=:number WHERE `key`=:key")
    abstract suspend fun prefer(key: String, number: String?)
    @Query("UPDATE Star SET position=:position WHERE `key`=:key")
    abstract suspend fun move(key: String, position: Int)
    @Transaction open suspend fun reorder(keys: List<String>) {
        keys.forEachIndexed { i, key -> move(key, i) }
    }
    @Transaction open suspend fun migrateKey(old: Star, updated: String) {
        if (find(old.key) == null) return
        insert(old.copy(key = updated))
        copyMembers(old.key, updated)
        remove(old.key)
    }
    @Query("INSERT OR IGNORE INTO Member SELECT :updated, groupId FROM Member WHERE `key`=:old")
    abstract suspend fun copyMembers(old: String, updated: String)
}

@Database(entities = [Star::class, Circle::class, Member::class], version = 1)
abstract class Book : RoomDatabase() {
    abstract fun library(): Library
    companion object {
        fun open(context: android.content.Context, name: String = "book.db") =
            Room.databaseBuilder(context, Book::class.java, name).addCallback(object : Callback() {
                override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    db.execSQL("INSERT INTO Circle(title) VALUES ('@family'),('@work'),('@friends')")
                }
            }).build()
    }
}
