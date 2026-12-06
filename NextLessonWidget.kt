package com.nextlesson

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import java.time.LocalDateTime
import java.time.ZoneId

class NextLessonWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        refresh(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action != AppWidgetManager.ACTION_APPWIDGET_UPDATE) refresh(context)
    }

    private fun refresh(context: Context) {
        val mgr = AppWidgetManager.getInstance(context)
        val ids = mgr.getAppWidgetIds(ComponentName(context, NextLessonWidget::class.java))
        if (ids.isEmpty()) return
        val now = LocalDateTime.now()
        val (views, nextAt) = render(context, now)
        mgr.updateAppWidget(ids, views)
        schedule(context, nextAt)
    }

    private fun schedule(context: Context, at: LocalDateTime) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = PendingIntent.getBroadcast(
            context, 0,
            Intent(context, NextLessonWidget::class.java).setAction("com.nextlesson.REFRESH"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val ms = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        am.set(AlarmManager.RTC, ms, pi) // неточный будильник, разрешения не нужны
    }

    private fun gradient(c1: Int, c2: Int): Bitmap {
        val w = 640; val h = 320
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), c1, c2, Shader.TileMode.CLAMP)
        Canvas(bmp).drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), 56f, 56f, p)
        return bmp
    }

    private fun render(context: Context, now: LocalDateTime): Pair<RemoteViews, LocalDateTime> {
        val v = RemoteViews(context.packageName, R.layout.widget)
        val found = Schedule.findNext(now)
        val retry = now.plusMinutes(30)

        if (found == null) {
            val st = Schedule.styleFor("")
            v.setImageViewBitmap(R.id.bg, gradient(st.second, st.third))
            v.setTextViewText(R.id.head, "")
            v.setTextViewText(R.id.emoji, "🎉")
            v.setTextViewText(R.id.name, "Уроков нет")
            v.setTextViewTextSize(R.id.name, TypedValue.COMPLEX_UNIT_SP, 16f)
            for (id in listOf(R.id.room, R.id.time, R.id.day, R.id.dots, R.id.panel))
                v.setViewVisibility(id, View.GONE)
            return v to retry
        }

        val cur = found.list[0]
        val rest = found.list.drop(1).take(3)
        val ongoing = found.off == 0 && !cur.start.isAfter(now)
        val (emoji, c1, c2) = Schedule.styleFor(cur.subject)

        v.setImageViewBitmap(R.id.bg, gradient(c1, c2))
        v.setTextViewText(R.id.head, if (ongoing) "СЕЙЧАС УРОК" else "СЛЕДУЮЩИЙ УРОК")
        v.setTextViewText(R.id.emoji, emoji)
        v.setTextViewText(R.id.name, cur.subject)
        v.setTextViewTextSize(R.id.name, TypedValue.COMPLEX_UNIT_SP, if (cur.subject.length > 14) 12f else 15f)
        v.setViewVisibility(R.id.room, if (cur.room.isEmpty()) View.GONE else View.VISIBLE)
        v.setTextViewText(R.id.room, "каб. " + cur.room)
        v.setViewVisibility(R.id.time, View.VISIBLE)
        v.setTextViewText(R.id.time, "${cur.startStr} – ${cur.endStr}")
        v.setViewVisibility(R.id.day, View.VISIBLE)
        v.setTextViewText(
            R.id.day,
            when {
                ongoing -> "Идёт сейчас"
                found.off == 0 -> "Сегодня"
                found.off == 1 -> "Завтра"
                else -> Schedule.DAY_NAMES[Schedule.dow(found.day)]
            },
        )
        val active = Schedule.dow(found.day) - 1
        v.setViewVisibility(R.id.dots, View.VISIBLE)
        v.setTextViewText(R.id.dots, (0..5).joinToString(" ") { if (it == active) "●" else "○" })

        v.setViewVisibility(R.id.panel, if (rest.isEmpty()) View.GONE else View.VISIBLE)
        val names = listOf(R.id.r1n, R.id.r2n, R.id.r3n)
        val times = listOf(R.id.r1t, R.id.r2t, R.id.r3t)
        for (i in 0..2) {
            val l = rest.getOrNull(i)
            val vis = if (l == null) View.GONE else View.VISIBLE
            v.setViewVisibility(names[i], vis)
            v.setViewVisibility(times[i], vis)
            if (l != null) {
                v.setTextViewText(names[i], Schedule.styleFor(l.subject).first + " " + l.subject)
                v.setTextViewText(times[i], l.startStr + if (l.room.isNotEmpty()) " · каб. ${l.room}" else "")
            }
        }

        val next = when {
            ongoing -> cur.end
            found.off == 0 -> cur.start
            else -> retry
        }
        return v to (if (next.isAfter(now)) next else now.plusMinutes(1))
    }
}
