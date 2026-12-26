package io.github.kusl.statequiz.data.history

import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.RoomDatabase
import androidx.room3.Transaction

@Entity(tableName = "answers")
data class AnswerRow(
    @PrimaryKey val id: String,
    val at: Long,
    val pool: String,
    val topic: String,
    val difficulty: String,
    val separation: Double,
    val first: String,
    val second: String,
    val chosen: String,
    val correct: String,
    val responseMillis: Long,
    val context: String?,
)

@Entity(tableName = "swipes")
data class SwipeRow(@PrimaryKey val id: String, val at: Long, val place: String, val liked: Boolean, val context: String?)

@Entity(tableName = "matches")
data class MatchRow(@PrimaryKey val id: String, val at: Long, val winner: String, val loser: String, val context: String?)

@Dao
abstract class HistoryDao {
    @Query("SELECT * FROM answers ORDER BY id")
    abstract suspend fun answers(): List<AnswerRow>

    @Query("SELECT * FROM swipes ORDER BY id")
    abstract suspend fun swipes(): List<SwipeRow>

    @Query("SELECT * FROM matches ORDER BY id")
    abstract suspend fun matches(): List<MatchRow>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun addAnswers(rows: List<AnswerRow>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun addSwipes(rows: List<SwipeRow>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun addMatches(rows: List<MatchRow>)

    @Query("UPDATE answers SET context = :context WHERE id = :id AND context IS NULL")
    abstract suspend fun attachToAnswer(id: String, context: String)

    @Query("UPDATE swipes SET context = :context WHERE id = :id AND context IS NULL")
    abstract suspend fun attachToSwipe(id: String, context: String)

    @Query("UPDATE matches SET context = :context WHERE id = :id AND context IS NULL")
    abstract suspend fun attachToMatch(id: String, context: String)

    @Query("DELETE FROM answers WHERE id = :id")
    abstract suspend fun deleteAnswer(id: String)

    @Query("DELETE FROM swipes WHERE id = :id")
    abstract suspend fun deleteSwipe(id: String)

    @Query("DELETE FROM matches WHERE id = :id")
    abstract suspend fun deleteMatch(id: String)

    @Query("DELETE FROM answers")
    abstract suspend fun deleteAnswers()

    @Query("DELETE FROM swipes")
    abstract suspend fun deleteSwipes()

    @Query("DELETE FROM matches")
    abstract suspend fun deleteMatches()

    @Transaction
    open suspend fun add(answers: List<AnswerRow>, swipes: List<SwipeRow>, matches: List<MatchRow>) {
        addAnswers(answers)
        addSwipes(swipes)
        addMatches(matches)
    }

    @Transaction
    open suspend fun remove(id: String) {
        deleteAnswer(id)
        deleteSwipe(id)
        deleteMatch(id)
    }

    @Transaction
    open suspend fun clear() {
        deleteAnswers()
        deleteSwipes()
        deleteMatches()
    }
}

@Database(entities = [AnswerRow::class, SwipeRow::class, MatchRow::class], version = 1, exportSchema = true)
abstract class HistoryDatabase : RoomDatabase() {
    abstract fun historyDao(): HistoryDao
}
