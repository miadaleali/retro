package com.shahsara.segaclub

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal data class AppUpdate(val code: Int, val name: String, val changes: List<String>)

internal fun parseUpdate(json: JSONObject, installed: Long): AppUpdate? {
    val code = json.optInt("versionCode")
    val name = json.optString("versionName").trim()
    val notes = json.optJSONArray("changes") ?: return null
    if (code <= installed || name.isBlank()) return null
    val changes = (0 until notes.length()).map { notes.optString(it).trim() }.filter { it.isNotBlank() }
    return if (changes.isEmpty()) null else AppUpdate(code, name, changes)
}

private fun fetchUpdate(installed: Long): AppUpdate? {
    val connection = URL("https://shahsara.com/sega-update.json").openConnection() as HttpsURLConnection
    return try {
        connection.connectTimeout = 5000
        connection.readTimeout = 5000
        connection.instanceFollowRedirects = false
        connection.useCaches = false
        if (connection.responseCode != 200) return null
        connection.inputStream.bufferedReader().use { reader ->
            val text = StringBuilder()
            val block = CharArray(2048)
            while (true) {
                val n = reader.read(block)
                if (n < 0) break
                if (text.length + n > 65536) return null
                text.append(block,0,n)
            }
            parseUpdate(JSONObject(text.toString()), installed)
        }
    } finally {
        connection.disconnect()
    }
}

@Composable
internal fun UpdateNotice(screen: AppScreen) {
    val context = LocalContext.current
    var dismissed by rememberSaveable { mutableStateOf(false) }
    if (dismissed) return
    val update by produceState<AppUpdate?>(null) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val info = context.packageManager.getPackageInfo(context.packageName, 0)
                fetchUpdate(PackageInfoCompat.getLongVersionCode(info))
            }.getOrNull()
        }
    }
    val release = update ?: return
    if (screen != AppScreen.AUTH && screen != AppScreen.CONSOLE_HUB) return
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        AlertDialog(
            onDismissRequest = { dismissed = true },
            title = { Text("نسخهٔ ${release.name} آمادهٔ دانلود است") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    release.changes.forEach { Text("• $it") }
                }
            },
            dismissButton = { TextButton(onClick = { dismissed = true }) { Text("بعداً") } },
            confirmButton = {
                TextButton(onClick = {
                    val url = Uri.parse("https://shahsara.com/sega-club.apk?v=${release.code}")
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, url))
                        dismissed = true
                    } catch (_: ActivityNotFoundException) {
                        Toast.makeText(context, "مرورگری برای دانلود پیدا نشد.", Toast.LENGTH_LONG).show()
                    }
                }) { Text("دانلود به‌روزرسانی") }
            }
        )
    }
}
