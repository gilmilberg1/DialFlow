package flow

import androidx.room.*
import kotlinx.coroutines.flow.Flow
import com.google.i18n.phonenumbers.PhoneNumberUtil

/** One number. [chat] is false when WhatsApp is known not to have it. */
data class Line(val raw: String, val label: String, val chat: Boolean = true)
data class Person(val key: String, val name: String, val photo: String?, val lines: List<Line>,
                  val starred: Boolean = false, val revision: Long = 0) {
    private val index = clean(name) + "|" + lines.joinToString("|") { clean(it.raw) }
    fun matches(query: String) = matchesClean(clean(query))
    fun matchesClean(query: String) = query in index
    /** Whether a WhatsApp chat may be offered at all. */
    val chats get() = lines.any { it.chat }
    /** The number for [action], or null when the user has to choose. A chat only goes to a number that WhatsApp has. */
    fun line(action: Action, preferred: String?): Line? {
        if (action != Action.Chat) return preferred(preferred)
        val able = lines.filter { it.chat }
        return able.find { it.raw == preferred } ?: able.singleOrNull()
    }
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
data class Star(@PrimaryKey val key: String, val position: Int, val preferred: String? = null,
                @ColumnInfo(defaultValue = "0") val automatic: Boolean = false,
                @ColumnInfo(defaultValue = "1") val active: Boolean = true,
                @ColumnInfo(defaultValue = "0") val hidden: Boolean = false)
@Entity
data class Circle(@PrimaryKey(autoGenerate = true) val id: Long = 0, val title: String)
@Entity(primaryKeys = ["key", "groupId"])
data class Member(val key: String, val groupId: Long)

@Dao
abstract class Library {
    @Query("SELECT * FROM Star WHERE active AND NOT hidden ORDER BY position") abstract fun stars(): Flow<List<Star>>
    @Query("SELECT * FROM Star ORDER BY position") abstract suspend fun records(): List<Star>
    @Update abstract suspend fun update(row: Star)

    // Only a complete, successful phone snapshot can retire a favorite.
    @Transaction open suspend fun reconcile(starred: Set<String>, present: Set<String>?) {
        val stored = records().associateBy { it.key }
        var position = next()
        for (key in starred) {
            val row = stored[key]
            if (row == null) insert(Star(key, position++, automatic = true))
            else if (!row.active) update(row.copy(active = true))
        }
        if (present == null) return
        for (row in stored.values) {
            if (row.key in starred) continue
            val available = row.key in present
            val active = available && !row.automatic
            if (row.hidden && available) remove(row.key)
            else if (active != row.active) update(row.copy(active = active))
        }
    }

    @Transaction open suspend fun unfavorite(key: String, system: Boolean) {
        if (!system) return remove(key)
        val row = find(key) ?: return
        clear(key)
        update(row.copy(hidden = true, automatic = true, preferred = null))
    }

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
        for (key in keys.distinct()) {
            val row = find(key)
            if (row == null) insert(Star(key, pos++))
            else if (row.hidden || !row.active) update(row.copy(hidden = false, automatic = false, active = true))
        }
    }
    @Query("UPDATE Star SET preferred=:number WHERE `key`=:key")
    abstract suspend fun prefer(key: String, number: String?)
    @Query("UPDATE Star SET position=:position WHERE `key`=:key")
    abstract suspend fun move(key: String, position: Int)
    @Transaction open suspend fun reorder(keys: List<String>) {
        val wanted = keys.toSet()
        val positions = records().filter { it.key in wanted }.map { it.position }
        if (positions.size == keys.size) keys.forEachIndexed { i, key -> move(key, positions[i]) }
    }
    @Transaction open suspend fun migrateKey(old: Star, updated: String) {
        val source = find(old.key) ?: return
        val target = find(updated)
        if (target == null) insert(source.copy(key = updated))
        else update(target.copy(automatic = source.automatic && target.automatic,
            hidden = source.hidden && target.hidden, preferred = target.preferred ?: source.preferred,
            position = minOf(source.position, target.position)))
        copyMembers(old.key, updated)
        remove(old.key)
    }
    @Query("INSERT OR IGNORE INTO Member SELECT :updated, groupId FROM Member WHERE `key`=:old")
    abstract suspend fun copyMembers(old: String, updated: String)
}

@Database(entities = [Star::class, Circle::class, Member::class], version = 2)
abstract class Book : RoomDatabase() {
    abstract fun library(): Library
    companion object {
        val upgrade = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE Star ADD COLUMN automatic INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE Star ADD COLUMN active INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE Star ADD COLUMN hidden INTEGER NOT NULL DEFAULT 0")
            }
        }
        fun open(context: android.content.Context, name: String = "book.db") =
            Room.databaseBuilder(context, Book::class.java, name).addMigrations(upgrade).addCallback(object : Callback() {
                override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    db.execSQL("INSERT INTO Circle(title) VALUES ('@family'),('@work'),('@friends')")
                }
            }).build()
    }
}
