package com.adam.phone

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Handler
import android.os.Looper
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.InCallService
import android.telecom.VideoProfile

object Calls {
    var service: CallService? = null
    var changed: (() -> Unit)? = null
    val all: List<Call> get() = service?.calls?.filter { it.parent == null } ?: emptyList()
    val current: Call? get() = all.firstOrNull { it.state == Call.STATE_RINGING }
        ?: all.firstOrNull { it.state != Call.STATE_HOLDING && it.state != Call.STATE_DISCONNECTED }
        ?: all.firstOrNull()
}

class CallService : InCallService() {
    private val callback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) { update() }
        override fun onDetailsChanged(call: Call, details: Call.Details) { update() }
        override fun onParentChanged(call: Call, parent: Call?) { update() }
    }
    private val manager get() = getSystemService(NotificationManager::class.java)

    override fun onCallAdded(call: Call) {
        Calls.service = this
        call.registerCallback(callback)
        update()
        if (!Banner.shown && (call.state != Call.STATE_RINGING || !manager.areNotificationsEnabled()))
            startActivity(Intent(this, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    override fun onCallRemoved(call: Call) { call.unregisterCallback(callback); announced.remove(call); update() }
    override fun onCallAudioStateChanged(audioState: CallAudioState?) { Calls.changed?.invoke() }
    override fun onDestroy() { handler.removeCallbacks(announce); Voice.stop(); Ringer.stop(); Banner.hide(); manager.cancel(1); Calls.service = null; Calls.changed?.invoke(); super.onDestroy() }

    override fun onSilenceRinger() { Ringer.silence() }

    private val handler = Handler(Looper.getMainLooper())
    private val announced = HashSet<Call>()
    private val announce = object : Runnable {
        override fun run() {
            val c = Calls.current ?: return
            if (c.state != Call.STATE_RINGING) return
            Voice.say(this@CallService, Voice.title(this@CallService, c.details.handle?.schemeSpecificPart ?: ""), true)
            handler.postDelayed(this, 6000)
        }
    }
    private var announcing = false

    private fun speakNames(call: Call?, incoming: Boolean) {
        if (incoming) {
            if (!announcing) { announcing = true; handler.removeCallbacks(announce); handler.postDelayed(announce, 700) }
        } else {
            if (announcing) { announcing = false; handler.removeCallbacks(announce); Voice.stop() }
            // مكالمة صادرة: انطق اسم الشخص مرة واحدة عند بدء الاتصال
            if (call != null && (call.state == Call.STATE_DIALING || call.state == Call.STATE_CONNECTING) && announced.add(call))
                Voice.say(this, Voice.title(this, call.details.handle?.schemeSpecificPart ?: ""), false)
        }
    }

    private fun update() {
        val call = Calls.current
        val incoming = call != null && call.state == Call.STATE_RINGING
        speakNames(call, incoming && Calls.all.size == 1)
        if (incoming && Calls.all.size == 1) Ringer.start(this) else Ringer.stop()
        val banner = call != null && incoming && Banner.show(this, call)
        if (!banner) Banner.hide()
        if (call == null) manager.cancel(1) else notify(call, banner)
        Calls.changed?.invoke()
    }

    private fun notify(call: Call, banner: Boolean) {
        val c = localized()
        val incoming = call.state == Call.STATE_RINGING
        val ringing = incoming && !banner
        val id = if (ringing) "incoming" else "ongoing"
        val channel = NotificationChannel(id, if (ringing) c.t("مكالمات واردة", "Incoming calls") else c.t("مكالمة جارية", "Ongoing call"),
            if (ringing) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_LOW)
        channel.setSound(null, null)
        manager.createNotificationChannel(channel)
        val number = call.details.handle?.schemeSpecificPart ?: ""
        val screen = PendingIntent.getActivity(this, 0, Intent(this, CallActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        fun action(name: String, text: String) = Notification.Action.Builder(null as Icon?, text,
            PendingIntent.getBroadcast(this, name.hashCode(), Intent(this, ActionReceiver::class.java).setAction(name), PendingIntent.FLAG_IMMUTABLE)).build()
        val b = Notification.Builder(this, id).setSmallIcon(android.R.drawable.sym_action_call)
            .setContentTitle(person(number).first ?: number)
            .setContentText(if (ringing) c.t("مكالمة واردة", "Incoming call") else c.t("مكالمة", "Call"))
            .setContentIntent(screen).setOngoing(true).setCategory(Notification.CATEGORY_CALL)
        if (ringing) b.setFullScreenIntent(screen, true)
        if (incoming) b.addAction(action("answer", c.t("رد", "Answer")))
        b.addAction(action("end", if (incoming) c.t("رفض", "Decline") else c.t("إنهاء", "End")))
        manager.notify(1, b.build())
    }
}

class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val call = Calls.current ?: return
        if (intent.action == "answer") {
            call.answer(VideoProfile.STATE_AUDIO_ONLY)
            context.startActivity(Intent(context, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } else if (call.state == Call.STATE_RINGING) call.reject(false, null) else call.disconnect()
    }
}
