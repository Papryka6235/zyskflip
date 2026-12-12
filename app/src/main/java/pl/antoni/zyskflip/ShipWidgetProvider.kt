package pl.antoni.zyskflip

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/**
 * Widzet "Do wysylki dzis/jutro" (v1.2). Czyta rzeczy z tych samych
 * SharedPreferences co aplikacja; odswiezany przy zmianie danych
 * i okresowo przez system (updatePeriodMillis).
 */
class ShipWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        for (id in ids) updateWidget(context, manager, id)
    }

    companion object {
        fun refreshAll(context: Context) {
            try {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(
                    ComponentName(context, ShipWidgetProvider::class.java))
                for (id in ids) updateWidget(context, manager, id)
            } catch (e: Exception) {
                // widzet jest dodatkiem - blad nie moze wywalic aplikacji
            }
        }

        private fun updateWidget(context: Context, manager: AppWidgetManager, id: Int) {
            val prefs = context.getSharedPreferences("zyskflip", Context.MODE_PRIVATE)
            // O6: gotowe podsumowanie zapisane przy zapisie magazynu;
            // dekodowanie calego JSON tylko jako fallback (stare dane).
            val savedLabel = prefs.getString("widget_label", null)
            val savedNames = prefs.getString("widget_names", null)
            val body: String
            val names: String
            if (savedLabel != null) {
                body = savedLabel
                names = if (savedNames.isNullOrBlank()) "Miłego dnia, sprzedawco!"
                    else savedNames
            } else {
                val raw = prefs.getString("items", null)
                val items = if (raw.isNullOrBlank()) emptyList()
                    else BackupJson.decode(raw) ?: emptyList()
                val summary = ShipWidget.summary(items)
                body = ShipWidget.label(summary)
                names = if (summary.firstNames.isEmpty()) "Miłego dnia, sprzedawco!"
                    else summary.firstNames.joinToString(", ")
            }

            val views = RemoteViews(context.packageName, R.layout.widget_ship)
            views.setTextViewText(R.id.widget_title, "ZyskFlip — do wysyłki")
            views.setTextViewText(R.id.widget_body, body)
            views.setTextViewText(R.id.widget_names, names)

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            views.setOnClickPendingIntent(
                R.id.widget_root,
                PendingIntent.getActivity(
                    context, 0, openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            val addIntent = Intent(context, MainActivity::class.java).apply {
                putExtra("action", "add_item")
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            views.setOnClickPendingIntent(
                R.id.widget_add,
                PendingIntent.getActivity(
                    context, 1, addIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            manager.updateAppWidget(id, views)
        }
    }
}
