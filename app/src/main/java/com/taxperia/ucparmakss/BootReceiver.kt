package com.taxperia.ucparmakss

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Açılışta / güncellemede servisi başlatır; Shizuku başlatılınca kendiliğinden bağlanır. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> GestureService.start(context)
        }
    }
}
