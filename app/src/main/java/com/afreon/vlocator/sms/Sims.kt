package com.afreon.vlocator.sms

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager

/** The phone's SIMs, for choosing which one sends SMS on dual-SIM phones. */
object Sims {

    data class Sim(val subscriptionId: Int, val slot: Int, val name: String, val carrier: String) {
        /** "SIM 1 · Jio" */
        val label: String
            get() = buildString {
                append("SIM ${slot + 1}")
                val extra = listOf(name, carrier).map(String::trim).filter(String::isNotEmpty).distinct()
                if (extra.isNotEmpty()) append(" · ").append(extra.joinToString(" · "))
            }
    }

    /** True when the phone can hold more than one SIM. Needs no permission. */
    fun isMultiSim(context: Context): Boolean {
        val tm = context.getSystemService(TelephonyManager::class.java) ?: return false
        return if (Build.VERSION.SDK_INT >= 30) tm.activeModemCount > 1 else @Suppress("DEPRECATION") tm.phoneCount > 1
    }

    /** Listing SIMs needs READ_PHONE_STATE. Sending from a chosen SIM doesn't. */
    fun canList(context: Context) =
        context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED

    /** Active SIMs, by slot. Empty without READ_PHONE_STATE. */
    @SuppressLint("MissingPermission")
    fun active(context: Context): List<Sim> {
        if (!canList(context)) return emptyList()
        val sm = context.getSystemService(SubscriptionManager::class.java) ?: return emptyList()
        return (sm.activeSubscriptionInfoList ?: emptyList())
            .map { Sim(it.subscriptionId, it.simSlotIndex, it.displayName?.toString() ?: "", it.carrierName?.toString() ?: "") }
            .sortedBy { it.slot }
    }

    /** The SIM an incoming SMS arrived on, or null if Android didn't say. */
    fun fromIntent(intent: Intent): Int? {
        val id = intent.getIntExtra(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX,
            intent.getIntExtra("subscription", SubscriptionManager.INVALID_SUBSCRIPTION_ID))
        return id.takeIf { SubscriptionManager.isValidSubscriptionId(it) }
    }

    /**
     * Whether [subscriptionId] is still in the phone. Unknown (true) without the permission to list SIMs:
     * then a removed SIM shows up as a send failure instead.
     */
    fun isActive(context: Context, subscriptionId: Int): Boolean =
        !canList(context) || active(context).any { it.subscriptionId == subscriptionId }
}
