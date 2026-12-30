package com.shahsara.segaclub

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

internal object ClubAlerts {
    private const val JOB_ID = 7321
    private const val API = "https://shahsara.com/sega-api/alerts"
    private val http = OkHttpClient()
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private fun prefs(c: Context) = c.getSharedPreferences("club_alerts", Context.MODE_PRIVATE)
    private fun jwt(c: Context) = SessionStorage.read(c.getSharedPreferences("sega_club_prefs", Context.MODE_PRIVATE), "jwt_token")

    fun createChannels(c: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = c.getSystemService(NotificationManager::class.java)
            for ((id, name) in listOf("invitations" to "دعوت به بازی", "friends" to "درخواست دوستی", "messages" to "پیام خصوصی")) {
                manager.createNotificationChannel(NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH))
            }
        }
    }

    @Synchronized fun signedIn(c: Context, userId: String) {
        if (userId.isBlank()) return
        prefs(c).edit().putString("recipient", userId).apply()
        val jobs = c.getSystemService(JobScheduler::class.java)
        if (jobs.getPendingJob(JOB_ID) == null) {
            jobs.schedule(JobInfo.Builder(JOB_ID, ComponentName(c, ClubAlertJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true)
                .setPeriodic(15 * 60 * 1000L).build())
        }
        io.launch { runCatching { registerDevice(c) } }
    }

    @Synchronized fun signedOut(c: Context) {
        val p = prefs(c)
        val push = SessionStorage.read(p, "push").takeIf { it.isNotBlank() }
        val previous = jwt(c)
        if (push != null && previous.isNotBlank() && p.contains("recipient")) {
            io.launch {
                val body = JSONObject().put("token", push).toString().toRequestBody("application/json".toMediaType())
                val request = Request.Builder().url("$API/device").header("Authorization", "Bearer $previous").delete(body).build()
                runCatching { http.newCall(request).execute().close() }
            }
        }
        p.edit().remove("recipient").remove("registered").apply()
        c.getSystemService(JobScheduler::class.java).cancel(JOB_ID)
        c.getSystemService(NotificationManager::class.java).cancelAll()
    }

    fun tokenChanged(c: Context, token: String) {
        SessionStorage.write(prefs(c), "push", token)
        io.launch { runCatching { registerDevice(c) } }
    }

    private fun registerDevice(c: Context) {
        val p = prefs(c)
        val user = p.getString("recipient", null) ?: return
        val push = SessionStorage.read(p, "push").takeIf { it.isNotBlank() } ?: return
        val key = java.security.MessageDigest.getInstance("SHA-256").digest("$user/$push".toByteArray()).joinToString("") { "%02x".format(it) }
        if (p.getString("registered", null) == key) return
        val auth = jwt(c)
        if (auth.isBlank()) return
        val body = JSONObject().put("token", push).toString().toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url("$API/device").header("Authorization", "Bearer $auth").post(body).build()
        http.newCall(request).execute().use {
            if (it.isSuccessful && p.getString("recipient", null) == user) p.edit().putString("registered", key).apply()
        }
    }

    @Synchronized fun show(c: Context, alert: JSONObject): Boolean {
        val p = prefs(c)
        val user = p.getString("recipient", null) ?: return false
        if (alert.optString("recipient") != user || jwt(c).isBlank()) return false
        val id = alert.optString("id")
        if (!id.matches(Regex("[a-f0-9]{24}")) || alert.optLong("expires") <= System.currentTimeMillis()) return true
        val seen = p.getString("seen/$user", "").orEmpty().split(',').filter { it.isNotEmpty() }
        if (id in seen) return true
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        val channel = when (alert.optString("kind")) {
            "room_invitation", "hokm_room_invitation" -> "invitations"
            "friend_request" -> "friends"
            "private_chat_message" -> "messages"
            else -> return true
        }
        createChannels(c)
        val intent = Intent(c, MainActivity::class.java).setAction("club.alert.$id").putExtra("club_alert", id)
        val tap = PendingIntent.getActivity(c, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = NotificationCompat.Builder(c, channel)
            .setSmallIcon(android.R.drawable.ic_dialog_email).setContentTitle(alert.optString("title"))
            .setContentText(alert.optString("body")).setContentIntent(tap).setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setDefaults(NotificationCompat.DEFAULT_ALL).build()
        c.getSystemService(NotificationManager::class.java).notify(id, 1, notification)
        p.edit().putString("seen/$user", (seen.takeLast(511) + id).joinToString(",")).apply()
        return true
    }

    suspend fun poll(c: Context) = withContext(Dispatchers.IO) {
        val p = prefs(c)
        val user = p.getString("recipient", null) ?: return@withContext
        val auth = jwt(c)
        if (auth.isBlank()) return@withContext
        registerDevice(c)
        do {
            ensureActive()
            if (p.getString("recipient", null) != user) return@withContext
            val after = p.getString("cursor/$user", "").orEmpty()
            val request = Request.Builder().url(if (after.isBlank()) API else "$API?after=$after")
                .header("Authorization", "Bearer $auth").build()
            val events = http.newCall(request).execute().use {
                if (!it.isSuccessful) return@withContext
                JSONObject(it.body!!.string()).getJSONArray("alerts")
            }
            for (i in 0 until events.length()) {
                ensureActive()
                val event = events.getJSONObject(i)
                if (!show(c, event)) return@withContext
                p.edit().putString("cursor/$user", event.getString("id")).apply()
            }
        } while (events.length() == 50)
    }
}

class ClubAlertJob : JobService() {
    private var task: Job? = null
    override fun onStartJob(params: JobParameters): Boolean {
        task = CoroutineScope(Dispatchers.Main).launch {
            try { ClubAlerts.poll(applicationContext) } catch (_: java.io.IOException) { }
            catch (_: org.json.JSONException) { }
            if (isActive) jobFinished(params, false)
        }
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean {
        task?.cancel()
        return false
    }
}
