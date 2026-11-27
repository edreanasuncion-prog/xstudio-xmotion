package com.xstudio.app.downloads

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.filled.Link
import androidx.compose.ui.unit.sp
import com.xstudio.app.core.designsystem.XCard
import com.xstudio.app.core.designsystem.XChip
import com.xstudio.app.core.designsystem.XKit
import com.xstudio.app.core.designsystem.XNotice
import com.xstudio.app.core.designsystem.XNoticeKind
import com.xstudio.app.core.designsystem.XScreen
import com.xstudio.app.core.designsystem.XSectionLabel
import com.xstudio.app.core.designsystem.XTextInput
import com.xstudio.app.core.designsystem.XCompatButton
import com.xstudio.app.core.designsystem.XVariant
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xstudio.app.BuildConfig
import com.xstudio.app.core.designsystem.XBlack
import com.xstudio.app.core.designsystem.XGlassBorder
import com.xstudio.app.core.designsystem.XWhite
import com.xstudio.app.core.designsystem.XWhiteMuted
import com.xstudio.app.core.designsystem.liquidGlass
import com.xstudio.app.network.SupabaseModule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

@Serializable
data class CobaltResponse(
    val status: String = "",
    val url: String? = null,
    val filename: String? = null
)

data class DownloadRow(
    val sourceUrl: String,
    val status: String,
    val downloadLink: String? = null,
    val filename: String? = null,
    val error: String? = null
)

@Composable
fun DownloadCenterScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var urlsText by remember { mutableStateOf("") }
    var selectedQuality by remember { mutableStateOf("1080") }
    var isWorking by remember { mutableStateOf(false) }
    val results = remember { mutableStateListOf<DownloadRow>() }

    val qualities = listOf("720", "1080", "1440", "2160", "max")

    XScreen(
        title = "Download Center",
        subtitle = "Save public media from YouTube, TikTok, Instagram, X and Reddit",
        onBack = onBack
    ) {
        XCard {
            XSectionLabel("Links", "up to 10")
            XTextInput(
                value = urlsText,
                onChange = { urlsText = it },
                placeholder = "Paste public links, one per line",
                leadingIcon = Icons.Default.Link,
                minHeight = 110.dp
            )
            XSectionLabel("Quality")
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                qualities.forEach { q ->
                    XChip(if (q == "max") "Max" else "${q}p", q == selectedQuality, { selectedQuality = q })
                }
            }
        }

        XCompatButton(
            onClick = {
                val urls = urlsText.split(Regex("\\s+")).filter { it.isNotBlank() }.take(10)
                if (urls.isEmpty()) return@XCompatButton
                scope.launch {
                    isWorking = true
                    results.clear()
                    urls.forEach { link ->
                        val row = withContext(Dispatchers.IO) {
                            runCatching {
                                val payload = SupabaseModule.json.encodeToString(
                                    buildJsonObject {
                                        put("url", link)
                                        put("videoQuality", selectedQuality)
                                        put("filenameStyle", "pretty")
                                    }
                                )
                                val raw = if (BuildConfig.XSTUDIO_API_BASE_URL.isNotBlank()) {
                                    SupabaseModule.postBackendJson("/api/cobalt-download", payload).second
                                } else {
                                    val req = Request.Builder()
                                        .url(BuildConfig.DEFAULT_COBALT_URL)
                                        .addHeader("Accept", "application/json")
                                        .addHeader("Content-Type", "application/json")
                                        .post(payload.toRequestBody("application/json".toMediaType()))
                                        .build()
                                    SupabaseModule.httpClient.newCall(req).execute().use { it.body?.string().orEmpty() }
                                }
                                val parsed = SupabaseModule.json.decodeFromString<CobaltResponse>(raw)
                                if ((parsed.status == "tunnel" || parsed.status == "redirect") && !parsed.url.isNullOrBlank()) {
                                    DownloadRow(sourceUrl = link, status = "ok", downloadLink = parsed.url, filename = parsed.filename)
                                } else {
                                    DownloadRow(sourceUrl = link, status = "error", error = parsed.status.ifBlank { "unsupported_link" })
                                }
                            }.getOrElse { e ->
                                DownloadRow(sourceUrl = link, status = "error", error = e.localizedMessage ?: "request_failed")
                            }
                        }
                        results.add(row)
                    }
                    isWorking = false
                }
            },
            enabled = !isWorking && urlsText.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
                variant = XVariant.Primary
            ) {
            Text(if (isWorking) "Working…" else "Get download", fontWeight = FontWeight.ExtraBold)
        }

        results.forEach { r ->
            XCard(radius = 22.dp) {
                Text(r.sourceUrl, color = XKit.Dim, fontSize = 12.sp, maxLines = 2)
                if (r.status == "ok" && r.downloadLink != null) {
                    XCompatButton(
                        onClick = {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(r.downloadLink)))
                        },
                        modifier = Modifier.fillMaxWidth(),
                        variant = XVariant.Accent
                    ) {
                        Text(
                            if (r.filename.isNullOrBlank()) "Download" else "Download ${r.filename}",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                } else {
                    XNotice("Could not fetch this link: ${r.error ?: "unknown error"}", XNoticeKind.Error)
                }
            }
        }
    }
}
