package com.bhullikakhta.app

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.*

// ---- Helpers (all money stored in paise as Long) ----
const val DAY = 86_400_000L
fun now() = System.currentTimeMillis()
fun uid() = UUID.randomUUID().toString()
fun dayStart(t: Long = now()): Long = Calendar.getInstance().apply {
    timeInMillis = t; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis
fun monthStart(): Long = Calendar.getInstance().apply { timeInMillis = dayStart(); set(Calendar.DAY_OF_MONTH, 1) }.timeInMillis
fun money(p: Long): String = (if (p < 0) "-\u20B9" else "\u20B9") + "%,.2f".format(Math.abs(p) / 100.0)
fun parsePaise(s: String): Long? =
    s.trim().toBigDecimalOrNull()?.multiply(BigDecimal(100))?.setScale(0, RoundingMode.HALF_UP)?.toLong()
fun fmtDate(t: Long): String = SimpleDateFormat("dd-MM-yyyy", Locale.US).format(Date(t))
fun parseDate(s: String): Long? {
    val f = SimpleDateFormat("dd-MM-yyyy", Locale.US).apply { isLenient = false }
    val d = try { f.parse(s.trim()) } catch (e: Exception) { null } ?: return null
    return if (dayStart(d.time) == dayStart()) now() else d.time + 12 * 3600_000L
}

// ---- Entities ----
@Entity(tableName = "customers")
data class Customer(
    @PrimaryKey val id: String = uid(), val name: String, val mobile: String = "", val address: String = "",
    val openingBalance: Long = 0, val notes: String = "", val archived: Boolean = false,
    val createdAt: Long = now(), val updatedAt: Long = now(), val syncStatus: String = "PENDING"
)

/** type: UDHAAR, PAYMENT, REV_UDHAAR, REV_PAYMENT. History is never deleted; mistakes are reversed. */
@Entity(tableName = "transactions", indices = [Index("customerId")])
data class Txn(
    @PrimaryKey val id: String = uid(), val customerId: String, val type: String, val amount: Long, val date: Long,
    val method: String = "", val reference: String = "", val note: String = "", val saleId: String? = null,
    val reversed: Boolean = false, val reversalOf: String? = null,
    val createdAt: Long = now(), val updatedAt: Long = now(), val syncStatus: String = "PENDING"
)

@Entity(tableName = "sales")
data class Sale(
    @PrimaryKey val id: String = uid(), val customerId: String?, val description: String, val quantity: Double,
    val unitPrice: Long, val discount: Long, val total: Long, val paymentType: String, val date: Long, val notes: String = "",
    val createdAt: Long = now(), val updatedAt: Long = now(), val syncStatus: String = "PENDING"
)

/** kind: EXPENSE or INCOME */
@Entity(tableName = "money_entries")
data class MoneyEntry(
    @PrimaryKey val id: String = uid(), val kind: String, val category: String, val amount: Long, val date: Long,
    val description: String = "", val method: String = "", val notes: String = "",
    val createdAt: Long = now(), val updatedAt: Long = now(), val syncStatus: String = "PENDING"
)

@Entity(tableName = "audit_logs")
data class AuditLog(@PrimaryKey(autoGenerate = true) val id: Long = 0, val action: String, val entity: String, val entityId: String, val at: Long)

@Dao
interface AppDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putCustomer(c: Customer)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putTxn(t: Txn)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSale(s: Sale)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putEntry(e: MoneyEntry)
    @Insert suspend fun log(a: AuditLog)
    @Query("SELECT * FROM customers WHERE archived=0 ORDER BY name") fun customers(): Flow<List<Customer>>
    @Query("SELECT * FROM transactions ORDER BY date DESC, createdAt DESC") fun txns(): Flow<List<Txn>>
    @Query("SELECT * FROM sales ORDER BY date DESC") fun sales(): Flow<List<Sale>>
    @Query("SELECT * FROM money_entries ORDER BY date DESC") fun entries(): Flow<List<MoneyEntry>>
    @Query("SELECT COUNT(*) FROM audit_logs") fun auditCount(): Flow<Int>
}

@Database(entities = [Customer::class, Txn::class, Sale::class, MoneyEntry::class, AuditLog::class], version = 1, exportSchema = false)
abstract class Db : RoomDatabase() {
    abstract fun dao(): AppDao
    companion object {
        @Volatile private var i: Db? = null
        fun get(c: Context): Db = i ?: synchronized(this) {
            i ?: Room.databaseBuilder(c.applicationContext, Db::class.java, "bhulli.db").build().also { i = it }
        }
    }
}

class Repo(val db: Db) {
    val dao = db.dao()
    private suspend fun log(a: String, e: String, id: String) = dao.log(AuditLog(action = a, entity = e, entityId = id, at = now()))
    suspend fun saveCustomer(c: Customer) = db.withTransaction { dao.putCustomer(c.copy(updatedAt = now(), syncStatus = "PENDING")); log("SAVE", "customer", c.id) }
    suspend fun archive(c: Customer) = db.withTransaction { dao.putCustomer(c.copy(archived = true, updatedAt = now(), syncStatus = "PENDING")); log("ARCHIVE", "customer", c.id) }
    suspend fun addTxn(t: Txn) = db.withTransaction { dao.putTxn(t); log("ADD", t.type, t.id) }
    suspend fun reverse(t: Txn) = db.withTransaction {
        if (t.reversed || t.reversalOf != null) return@withTransaction
        dao.putTxn(t.copy(reversed = true, updatedAt = now(), syncStatus = "PENDING"))
        dao.putTxn(Txn(customerId = t.customerId, type = if (t.type == "UDHAAR") "REV_UDHAAR" else "REV_PAYMENT",
            amount = t.amount, date = now(), note = "Reversal", reversalOf = t.id))
        log("REVERSE", t.type, t.id)
    }
    /** Credit sale also posts ONE udhaar in the ledger; reports count the sale only once (via sales table). */
    suspend fun addSale(s: Sale) = db.withTransaction {
        dao.putSale(s)
        if (s.paymentType == "Credit" && s.customerId != null)
            dao.putTxn(Txn(customerId = s.customerId, type = "UDHAAR", amount = s.total, date = s.date, note = "Sale: " + s.description, saleId = s.id))
        log("ADD", "sale", s.id)
    }
    suspend fun addEntry(e: MoneyEntry) = db.withTransaction { dao.putEntry(e); log("ADD", e.kind, e.id) }
}

// ---- Accounting ----
fun bal(c: Customer, ts: List<Txn>): Long = c.openingBalance + ts.filter { it.customerId == c.id }.sumOf {
    when (it.type) { "UDHAAR" -> it.amount; "PAYMENT" -> -it.amount; "REV_UDHAAR" -> -it.amount; else -> it.amount }
}

data class Sum(val sales: Long, val cashSales: Long, val creditSales: Long, val collections: Long, val expenses: Long, val income: Long, val profit: Long)
fun summarize(from: Long, to: Long, sales: List<Sale>, txns: List<Txn>, es: List<MoneyEntry>): Sum {
    val s = sales.filter { it.date in from until to }
    val col = txns.filter { it.date in from until to }.sumOf { when (it.type) { "PAYMENT" -> it.amount; "REV_PAYMENT" -> -it.amount; else -> 0L } }
    val ex = es.filter { it.kind == "EXPENSE" && it.date in from until to }.sumOf { it.amount }
    val inc = es.filter { it.kind == "INCOME" && it.date in from until to }.sumOf { it.amount }
    val total = s.sumOf { it.total }
    return Sum(total, s.filter { it.paymentType == "Cash" }.sumOf { it.total }, s.filter { it.paymentType == "Credit" }.sumOf { it.total }, col, ex, inc, total - ex + inc)
}
