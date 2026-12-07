package com.motoplay.app.phone

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.Telephony
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import androidx.core.app.NotificationCompat
import com.motoplay.app.MainActivity
import com.motoplay.app.R
import com.motoplay.app.data.Store
import com.motoplay.app.ride.RideRepo
import com.motoplay.app.ride.RideService
import com.motoplay.app.util.Sms
import com.motoplay.app.util.Speaker
import com.motoplay.app.util.has
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class IncomingCall(val number: String?, val name: String?, val since: Long = System.currentTimeMillis())

/** Gelen arama kartı ve otomatik yanıtlar. */
object PhoneHub {
    private val _call = MutableStateFlow<IncomingCall?>(null)
    val call: StateFlow<IncomingCall?> = _call.asStateFlow()

    private var wasRinging = false
    private var answered = false
    private var lastNumber: String? = null
    private val repliedAt = HashMap<String, Long>()

    fun contactName(ctx: Context, number: String?): String? {
        if (number.isNullOrBlank() || !ctx.has(Manifest.permission.READ_CONTACTS)) return null
        return runCatching {
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
            ctx.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }

    fun onPhoneState(ctx: Context, state: String?, number: String?) {
        val st = Store.settings.value
        when (state) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                wasRinging = true; answered = false
                if (number != null) lastNumber = number
                val name = contactName(ctx, lastNumber)
                if (st.callCard) _call.value = IncomingCall(lastNumber, name)
                if (RideRepo.state.value.recording && st.voiceAlerts) Speaker.say("Arayan: ${name ?: lastNumber ?: "bilinmeyen numara"}")
            }
            TelephonyManager.EXTRA_STATE_OFFHOOK -> { if (wasRinging) answered = true; _call.value = null }
            TelephonyManager.EXTRA_STATE_IDLE -> {
                _call.value = null
                if (wasRinging && !answered) maybeAutoReply(ctx, lastNumber)
                wasRinging = false; answered = false; lastNumber = null
            }
        }
    }

    fun maybeAutoReply(ctx: Context, number: String?) {
        val st = Store.settings.value
        if (!st.autoReply || number.isNullOrBlank() || !RideRepo.state.value.recording) return
        val now = System.currentTimeMillis()
        if (now - (repliedAt[number] ?: 0L) < 15 * 60_000) return
        repliedAt[number] = now
        Sms.send(ctx, number, st.autoReplyText)
    }

    @SuppressLint("MissingPermission")
    fun answer(ctx: Context) {
        runCatching {
            if (Build.VERSION.SDK_INT >= 26 && ctx.has(Manifest.permission.ANSWER_PHONE_CALLS)) {
                ctx.getSystemService(TelecomManager::class.java).acceptRingingCall()
            }
        }
        _call.value = null
    }

    @SuppressLint("MissingPermission")
    fun decline(ctx: Context) {
        runCatching {
            if (Build.VERSION.SDK_INT >= 28 && ctx.has(Manifest.permission.ANSWER_PHONE_CALLS)) {
                ctx.getSystemService(TelecomManager::class.java).endCall()
            }
        }
        _call.value = null
    }

    fun dismiss() { _call.value = null }
}

class CallReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        Store.init(ctx)
        Speaker.init(ctx)
        @Suppress("DEPRECATION")
        val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
        PhoneHub.onPhoneState(ctx, intent.getStringExtra(TelephonyManager.EXTRA_STATE), number)
    }
}

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        Store.init(ctx)
        val msgs = runCatching { Telephony.Sms.Intents.getMessagesFromIntent(intent) }.getOrNull() ?: return
        if (msgs.isEmpty()) return
        val from = msgs[0].originatingAddress
        val body = msgs.joinToString("") { it.messageBody ?: "" }
        val st = Store.settings.value
        if (RideRepo.state.value.recording) {
            if (st.readMessages) {
                Speaker.init(ctx)
                val name = PhoneHub.contactName(ctx, from) ?: from ?: "Bilinmeyen"
                Speaker.say("$name mesaj gönderdi: $body", force = true)
            }
            PhoneHub.maybeAutoReply(ctx, from)
        }
    }
}

/** Seçilen Bluetooth cihazına (kask interkomu vb.) bağlanınca MotoPlay'i açmayı önerir. */
class BluetoothReceiver : BroadcastReceiver() {
    @SuppressLint("MissingPermission")
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != BluetoothDevice.ACTION_ACL_CONNECTED) return
        Store.init(ctx)
        val st = Store.settings.value
        if (!st.btAutoOpen || st.btDeviceAddress == null) return
        val dev: BluetoothDevice? = if (Build.VERSION.SDK_INT >= 33)
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        else intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
        if (dev?.address != st.btDeviceAddress) return

        RideService.createChannels(ctx)
        val open = Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pi = PendingIntent.getActivity(ctx, 5, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, RideService.CH_ALERT)
            .setSmallIcon(R.drawable.ic_stat_moto)
            .setContentTitle("${st.btDeviceName ?: "Bluetooth"} bağlandı")
            .setContentText("MotoPlay'i açmak için dokun")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pi)
            .setFullScreenIntent(pi, true)
            .setAutoCancel(true)
            .build()
        runCatching { ctx.getSystemService(NotificationManager::class.java).notify(91, n) }
        runCatching { ctx.startActivity(open) }
    }
}
