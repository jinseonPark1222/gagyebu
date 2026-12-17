package com.gagyebu.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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

    @Query("SELECT * FROM categories")
    suspend fun all(): List<Category>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(list: List<Category>)

    @Query("DELETE FROM categories")
    suspend fun deleteAll()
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

    @Query("SELECT * FROM ledger WHERE occurredAt >= :from AND occurredAt < :to")
    suspend fun rangeList(from: Long, to: Long): List<LedgerItem>

    @Query("SELECT * FROM ledger")
    suspend fun all(): List<LedgerItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(list: List<LedgerItem>)

    @Query("DELETE FROM ledger")
    suspend fun deleteAll()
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

    @Query("SELECT * FROM pending WHERE id = :id")
    suspend fun get(id: Long): PendingPayment?

    @Query("SELECT * FROM pending")
    suspend fun all(): List<PendingPayment>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(list: List<PendingPayment>)

    @Query("DELETE FROM pending")
    suspend fun deleteAll()
}

@Dao
interface MerchantRuleDao {
    @Query("SELECT * FROM merchant_rules WHERE `key` = :key")
    suspend fun get(key: String): MerchantRule?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(rule: MerchantRule)

    @Query("DELETE FROM merchant_rules WHERE `key` = :key")
    suspend fun delete(key: String)

    @Query("SELECT * FROM merchant_rules")
    suspend fun all(): List<MerchantRule>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(list: List<MerchantRule>)

    @Query("DELETE FROM merchant_rules")
    suspend fun deleteAll()
}

@Database(
    entities = [Category::class, LedgerItem::class, PendingPayment::class, MerchantRule::class],
    version = 2,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun categories(): CategoryDao
    abstract fun ledger(): LedgerDao
    abstract fun pending(): PendingDao
    abstract fun rules(): MerchantRuleDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "gagyebu.db")
                .addMigrations(MIGRATION_1_2)
                .build()

        /** 0.5.1: 내역에 '낸 카드' 칸 추가. 기존 내역은 그대로 두고 카드는 비워 둔다 */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE ledger ADD COLUMN cardId INTEGER")
            }
        }
    }
}
