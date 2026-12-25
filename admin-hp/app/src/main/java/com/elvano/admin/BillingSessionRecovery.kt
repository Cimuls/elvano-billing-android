package com.elvano.admin

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.Handler
import android.os.Looper
import org.json.JSONArray

/**
 * Keeps absolute session deadlines alive independently from MainActivity.
 * A unique session_id makes expiry finalization safe to retry after process death.
 */
class BillingSessionRecovery(context: Context) : Runnable {
    private val app = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val database = RecoveryDatabase(app)

    fun start() {
        handler.removeCallbacks(this)
        handler.post(this)
    }

    fun stop() {
        handler.removeCallbacks(this)
        database.close()
    }

    override fun run() {
        recoverExpiredSessions()
        handler.postDelayed(this, 1000L)
    }

    private fun recoverExpiredSessions() {
        val prefs = app.getSharedPreferences("sessions", Context.MODE_PRIVATE)
        val raw = prefs.getString("data", null) ?: return
        try {
            val sessions = JSONArray(raw)
            var changed = false
            for (index in 0 until sessions.length()) {
                val item = sessions.getJSONObject(index)
                if (!item.optBoolean("running")) continue
                if (item.optString("sessionId").isBlank()) {
                    item.put("sessionId", ("legacy-" + item.optInt("id") + "-" + item.optLong("end") + "-" + item.optLong("billed")))
                    changed = true
                }
                if (item.optBoolean("paused")) continue
                val endAt = item.optLong("end")
                if (endAt <= 0L || System.currentTimeMillis() < endAt) continue
                val unitId = item.optInt("id")
                val unit = UnitCatalog.defaults.firstOrNull { it.id == unitId } ?: continue
                val sessionId = item.optString("sessionId")
                val billedSeconds = item.optLong("billed")
                val amount = PricingCalculator.calculate(unit.hourlyRate, billedSeconds)
                database.insertOnce(
                    sessionId, unitId, unit.displayLabel, item.optString("name", "Player"),
                    billedSeconds, amount
                )
                item.put("running", false)
                item.put("paused", false)
                item.put("name", "")
                item.put("remaining", 0L)
                item.put("billed", 0L)
                item.put("end", 0L)
                item.put("sessionId", "")
                BillingRuntime.sendAction(unitId, "STOP")
                changed = true
            }
            if (changed) prefs.edit().putString("data", sessions.toString()).commit()
        } catch (_: Exception) {
            // Keep monitoring; the next tick retries after transient or malformed data.
        }
    }

    private class RecoveryDatabase(context: Context) :
        SQLiteOpenHelper(context, "elvano_billing.db", null, 2) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("""CREATE TABLE transactions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                session_id TEXT NOT NULL UNIQUE,
                unit_id INTEGER NOT NULL, unit_label TEXT NOT NULL,
                customer TEXT NOT NULL, billed_seconds INTEGER NOT NULL,
                amount INTEGER NOT NULL, reason TEXT NOT NULL, created_at INTEGER NOT NULL
            )""")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (oldVersion < 2) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN session_id TEXT")
                db.execSQL("UPDATE transactions SET session_id = 'legacy-' || id WHERE session_id IS NULL")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_transactions_session_id ON transactions(session_id)")
            }
        }

        fun insertOnce(sessionId: String, unitId: Int, label: String, customer: String,
                       seconds: Long, amount: Long): Boolean {
            val values = ContentValues().apply {
                put("session_id", sessionId)
                put("unit_id", unitId)
                put("unit_label", label)
                put("customer", customer.ifBlank { "Player" })
                put("billed_seconds", seconds)
                put("amount", amount)
                put("reason", "Waktu habis")
                put("created_at", System.currentTimeMillis())
            }
            return writableDatabase.insertWithOnConflict(
                "transactions", null, values, SQLiteDatabase.CONFLICT_IGNORE
            ) != -1L
        }
    }
}
