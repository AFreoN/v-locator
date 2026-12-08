package com.afreon.vlocator.data

import android.util.Log

/** Records something the app did on the owner's behalf, shown in the Activity screen. */
suspend fun AppDatabase.log(device: DeviceEntity?, kind: ActivityKind, detail: String, fallbackName: String = "") {
    Log.i("VLocator", "$kind ${device?.name ?: fallbackName}: $detail")
    activity().insert(
        ActivityEntity(
            time = System.currentTimeMillis(),
            deviceId = device?.id,
            deviceName = device?.name ?: fallbackName,
            kind = kind,
            detail = detail,
        )
    )
}
