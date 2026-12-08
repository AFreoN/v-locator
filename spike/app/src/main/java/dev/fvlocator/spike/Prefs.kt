package dev.fvlocator.spike

import android.content.Context
import androidx.core.content.edit

/** Plain SharedPreferences: fine for a throwaway spike, not for the real app. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("spike", Context.MODE_PRIVATE)

    var autoRespond: Boolean
        get() = sp.getBoolean("auto_respond", true)
        set(v) = sp.edit { putBoolean("auto_respond", v) }

    /** Comma-separated phone numbers allowed to request this phone's location. */
    var allowedNumbers: String
        get() = sp.getString("allowed_numbers", "") ?: ""
        set(v) = sp.edit { putString("allowed_numbers", v) }

    var targetNumber: String
        get() = sp.getString("target_number", "") ?: ""
        set(v) = sp.edit { putString("target_number", v) }

    fun isAllowed(sender: String): Boolean =
        allowedNumbers.split(',').any { it.isNotBlank() && samePhone(it, sender) }

    /** Returns true the first time a sender+id pair is seen; false for duplicates and replays. */
    fun firstTimeSeen(sender: String, id: String): Boolean {
        val key = "seen_${sender.filter(Char::isDigit).takeLast(9)}_$id"
        if (sp.contains(key)) return false
        sp.edit(commit = true) { putLong(key, System.currentTimeMillis()) }
        return true
    }

    fun markSent(id: String, at: Long) = sp.edit { putLong("sent_$id", at) }

    fun sentAt(id: String): Long? = sp.getLong("sent_$id", -1).takeIf { it > 0 }

    companion object {
        /** Loose match on the last 9 digits so "+91 98765 43210" == "09876543210". Spike only. */
        fun samePhone(a: String, b: String): Boolean {
            val da = a.filter(Char::isDigit)
            val db = b.filter(Char::isDigit)
            if (da.isEmpty() || db.isEmpty()) return false
            val n = minOf(9, da.length, db.length)
            return da.takeLast(n) == db.takeLast(n)
        }
    }
}
