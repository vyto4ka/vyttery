package uwu.vyto4ka.vyttery.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import uwu.vyto4ka.vyttery.widget.VytteryAppWidgetProvider

class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                BatteryTrackerService.startOrRefresh(context, forceRefresh = true)
                VytteryAppWidgetProvider.updateAllWidgets(context)
            }
        }
    }
}
