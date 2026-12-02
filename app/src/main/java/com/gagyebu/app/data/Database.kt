package com.gagyebu.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY kind, sortOrder, id")
    fun observeAll(): Flow<List<Category>>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun get(id: Long): Category?

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun count(): Int

    @Query("SELECT COALESCE(MAX(sortOrder), 0) FROM categories WHERE kind = :kind")
    suspend fun maxOrder(kind: String): Int

    @Insert
    suspend fun insert(category: Category): Long

    @Update
    suspend fun update(category: Category)
}

@Dao
interface LedgerDao {
    @Query("SELECT * FROM ledger WHERE occurredAt >= :from AND occurredAt < :to ORDER BY occurredAt DESC")
    fun observeRange(from: Long, to: Long): Flow<List<LedgerItem>>

    @Query("SELECT * FROM ledger ORDER BY occurredAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<LedgerItem>>

    @Query("SELECT * FROM ledger WHERE id = :id")
    suspend fun get(id: Long): LedgerItem?

    @Query("SELECT COALESCE(SUM(amount), 0) FROM ledger WHERE kind = 'EXPENSE' AND occurredAt >= :from AND occurredAt < :to")
    suspend fun sumExpense(from: Long, to: Long): Long

    @Insert
    suspend fun insert(item: LedgerItem): Long

    @Update
    suspend fun update(item: LedgerItem)

    @Query("DELETE FROM ledger WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface PendingDao {
    @Query("SELECT * FROM pending WHERE status = :status ORDER BY occurredAt DESC")
    fun observeByStatus(status: String): Flow<List<PendingPayment>>

    @Query("SELECT COUNT(*) FROM pending WHERE status = 'PENDING'")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM pending WHERE status = 'PENDING'")
    suspend fun countPending(): Int

    @Query("SELECT * FROM pending WHERE occurredAt BETWEEN :from AND :to")
    suspend fun inWindow(from: Long, to: Long): List<PendingPayment>

    @Query("SELECT * FROM pending WHERE status = 'PENDING' ORDER BY occurredAt DESC")
    suspend fun allPending(): List<PendingPayment>

    @Query(
        "SELECT sourcePackage, MAX(sourceLabel) AS sourceLabel, COUNT(*) AS count " +
            "FROM pending GROUP BY sourcePackage ORDER BY count DESC"
    )
    fun observeSources(): Flow<List<SourceApp>>

    @Insert
    suspend fun insert(p: PendingPayment): Long

    @Update
    suspend fun update(p: PendingPayment)
}

@Dao
interface MerchantRuleDao {
    @Query("SELECT * FROM merchant_rules WHERE `key` = :key")
    suspend fun get(key: String): MerchantRule?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(rule: MerchantRule)
}

@Database(
    entities = [Category::class, LedgerItem::class, PendingPayment::class, MerchantRule::class],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun categories(): CategoryDao
    abstract fun ledger(): LedgerDao
    abstract fun pending(): PendingDao
    abstract fun rules(): MerchantRuleDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "gagyebu.db").build()
    }
}
