package dev.fvlocator

import android.app.Application
import android.content.Context
import dev.fvlocator.core.LocationSource
import dev.fvlocator.core.Messenger
import dev.fvlocator.core.Notifier
import dev.fvlocator.core.Requester
import dev.fvlocator.core.Responder
import dev.fvlocator.data.AppDatabase
import dev.fvlocator.data.KeyVault
import dev.fvlocator.data.Settings
import dev.fvlocator.sms.SmsTransport

class FvlApp : Application() {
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

val Context.graph: AppGraph get() = (applicationContext as FvlApp).graph
