package com.gagyebu.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object Kind {
    const val EXPENSE = "EXPENSE"
    const val INCOME = "INCOME"
}

object PendingStatus {
    const val PENDING = "PENDING"
    const val SAVED = "SAVED"
    const val DISCARDED = "DISCARDED"
}

/** 카테고리. parentId가 있으면 소분류다. 지운 카테고리는 archived로 숨긴다(지난 내역 표시용). */
@Entity(tableName = "categories")
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val emoji: String,
    val kind: String,
    val parentId: Long? = null,
    val sortOrder: Int = 0,
    val archived: Boolean = false,
)

/** 저장된 수입·지출 한 건. 승인 취소는 음수 지출로 저장한다. */
@Entity(tableName = "ledger", indices = [Index("occurredAt"), Index("categoryId")])
data class LedgerItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val amount: Long,
    val categoryId: Long?,
    val merchant: String,
    val memo: String = "",
    val occurredAt: Long,
    val pendingId: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    /** 낸 카드 (PayCard.id). 모르면 null. 0.5.1에 추가 (DB 버전 2) */
    val cardId: Long? = null,
)

/** 알림에서 읽어 대기함에 들어온 결제. 저장하거나 버려도 기록은 남겨 중복 판정에 쓴다. */
@Entity(tableName = "pending", indices = [Index("status"), Index("occurredAt")])
data class PendingPayment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amount: Long,
    /** core.TxType 이름: EXPENSE, INCOME, CANCEL */
    val txType: String,
    val merchant: String,
    val occurredAt: Long,
    val issuer: String?,
    val cardLast4: String?,
    val sourcePackage: String,
    val sourceLabel: String,
    val rawText: String,
    val mergedCount: Int = 0,
    val mergedLabels: String = "",
    val suggestedCategoryId: Long? = null,
    val status: String = PendingStatus.PENDING,
    val receivedAt: Long = System.currentTimeMillis(),
    /** 버린 시각 (0.7.1). 버린 지 30일 지나면 저절로 지운다. 예전에 버린 것은 비어 있어 받은 시각으로 센다 */
    val discardedAt: Long? = null,
)

/** 가맹점 이름 -> 마지막으로 고른 카테고리. key는 MerchantKey.exact 또는 "b:" + MerchantKey.brand */
@Entity(tableName = "merchant_rules")
data class MerchantRule(
    @PrimaryKey val key: String,
    val categoryId: Long,
    val updatedAt: Long = System.currentTimeMillis(),
)

/** 결제 알림을 보낸 적 있는 앱. */
data class SourceApp(
    val sourcePackage: String,
    val sourceLabel: String,
    val count: Int,
)
