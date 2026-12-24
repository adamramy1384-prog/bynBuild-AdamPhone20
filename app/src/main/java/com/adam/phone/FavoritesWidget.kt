package com.adam.phone

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.view.View
import android.net.Uri
import android.widget.RemoteViews

class FavoritesWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = refresh(c)

    companion object {
        private fun avatar(c: Context, uri: String?): Bitmap? = try {
            uri?.let { u ->
                c.contentResolver.openInputStream(Uri.parse(u))?.use { BitmapFactory.decodeStream(it) }?.let { src ->
                    val out = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(out)
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                    canvas.drawCircle(48f, 48f, 48f, paint)
                    paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
                    canvas.drawBitmap(src, null, Rect(0, 0, 96, 96), paint)
                    out
                }
            }
        } catch (e: Exception) { null }

        fun refresh(c: Context) {
            val favs = try { c.contacts("").filter { it.starred }.take(8) } catch (e: Exception) { emptyList<Item>() }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val v = RemoteViews(c.packageName, R.layout.widget)
            v.removeAllViews(R.id.row1); v.removeAllViews(R.id.row2)
            favs.forEachIndexed { i, f ->
                val cell = RemoteViews(c.packageName, R.layout.widget_item)
                cell.setTextViewText(R.id.letter, f.title.take(1))
                cell.setTextViewText(R.id.name, f.title.substringBefore(' '))
                avatar(c, f.photo)?.let {
                    cell.setImageViewBitmap(R.id.photo, it)
                    cell.setViewVisibility(R.id.photo, View.VISIBLE)
                }
                val call = Intent(Intent.ACTION_CALL, Uri.fromParts("tel", f.number, null))
                cell.setOnClickPendingIntent(R.id.cell, PendingIntent.getActivity(c, i, call, flags))
                v.addView(if (i < 4) R.id.row1 else R.id.row2, cell)
            }
            v.setOnClickPendingIntent(R.id.title, PendingIntent.getActivity(c, 99, Intent(c, MainActivity::class.java), flags))
            AppWidgetManager.getInstance(c).updateAppWidget(ComponentName(c, FavoritesWidget::class.java), v)
        }
    }
}
