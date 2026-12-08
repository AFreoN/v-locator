package com.afreon.vlocator

import android.app.Application
import android.content.Context
import com.afreon.vlocator.core.LocationSource
import com.afreon.vlocator.core.Messenger
import com.afreon.vlocator.core.Notifier
import com.afreon.vlocator.core.Requester
import com.afreon.vlocator.core.Responder
import com.afreon.vlocator.data.AppDatabase
import com.afreon.vlocator.data.KeyVault
import com.afreon.vlocator.data.Settings
import com.afreon.vlocator.sms.SmsTransport

class VlApp : Application() {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = AppGraph(this)
        Notifier.createChannels(this)
    }
}

/** Manual dependency wiring: a handful of singletons, no DI framework needed. */
class AppGraph(val context: Context) {
    val db = AppDatabase.create(context)
    val vault = KeyVault()
    val settings = Settings(context)
    val sms = SmsTransport(context)
    val location = LocationSource(context)
    val messenger = Messenger(db, vault, sms, onKeyMismatch = { Notifier.pairingMismatch(context, it.name) })
    val requester = Requester(context, db, messenger)
    val responder = Responder(context, db, settings, messenger, location)
}

val Context.graph: AppGraph get() = (applicationContext as VlApp).graph
