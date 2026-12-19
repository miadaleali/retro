package com.shahsara.segaclub

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal enum class InternetState { CHECKING, ONLINE, OFFLINE }
internal enum class ConnectionPrompt { NONE, CHECK_INTERNET, OFFLINE, SYNC_ROOM, SYNC_BANNER }

internal suspend fun hasInternet(route: Boolean, validated: Boolean, liveSession: Boolean, probe: suspend () -> Boolean): Boolean =
    route && (validated || liveSession || probe())

internal fun connectionPrompt(screen: AppScreen, internet: InternetState, roomReady: Boolean): ConnectionPrompt {
    if (internet == InternetState.CHECKING) return ConnectionPrompt.CHECK_INTERNET
    if (internet == InternetState.OFFLINE) return ConnectionPrompt.OFFLINE
    if (roomReady) return ConnectionPrompt.NONE
    return when (screen) {
        AppScreen.AUTH, AppScreen.PROFILE_ONBOARDING -> ConnectionPrompt.NONE
        AppScreen.ROOM_LOBBY, AppScreen.IN_GAME, AppScreen.HOKM_GAME, AppScreen.HOKM_WAITING_ROOM -> ConnectionPrompt.SYNC_ROOM
        else -> ConnectionPrompt.SYNC_BANNER
    }
}

internal class ClubConnection(context: Context, private val controller: SegaAppController) {
    private val manager = context.getSystemService(ConnectivityManager::class.java)
    private val http = OkHttpClient.Builder().callTimeout(5, TimeUnit.SECONDS).build()
    private val catalog = Request.Builder().url("${controller.baseUrl}/games").build()
    private val changed = Channel<Unit>(Channel.CONFLATED)
    private var monitoring: Job? = null
    var internet by mutableStateOf(InternetState.CHECKING)
        private set

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { changed.trySend(Unit) }
        override fun onLost(network: Network) {
            controller.scope.launch { controller.onClubNetworkLost(network); changed.trySend(Unit) }
        }
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { changed.trySend(Unit) }
    }

    fun retry() {
        changed.trySend(Unit)
        if (internet == InternetState.ONLINE) controller.retrySession()
    }

    fun start() {
        if (monitoring != null) return
        manager.registerDefaultNetworkCallback(callback)
        monitoring = controller.scope.launch {
            while (isActive) {
                val network = manager.activeNetwork
                val caps = manager.getNetworkCapabilities(network)
                val hasRoute = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                // Some networks can reach the game while Android's validation service is filtered.
                val online = hasInternet(hasRoute, caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
                    controller.roomConnectionReady && network == controller.sessionNetwork) {
                    withContext(Dispatchers.IO) {
                        runCatching { http.newCall(catalog).execute().use {
                            it.isSuccessful && JSONObject(it.body?.string().orEmpty()).has("games")
                        } }.getOrDefault(false)
                    }
                }
                if (network != manager.activeNetwork) continue
                val recovered = online && internet == InternetState.OFFLINE
                internet = if (online) InternetState.ONLINE else InternetState.OFFLINE
                controller.setClubConnection(online)
                if (online && controller.authToken.isNotBlank()) {
                    if (controller.currentUser == null && !controller.isLoading) controller.fetchMeAndConnect()
                    else if ((recovered || controller.sessionNetwork == null) && controller.currentUser != null) controller.connectWebSocket()
                }
                val sessionPending = controller.authToken.isNotBlank() && controller.currentUser == null
                withTimeoutOrNull(if (online && !sessionPending) 30000L else 3000L) { changed.receive() }
            }
        }
    }

    fun stop() {
        if (monitoring == null) return
        manager.unregisterNetworkCallback(callback)
        monitoring?.cancel()
        monitoring = null
    }
}
