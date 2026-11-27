package com.xstudio.app.network

import io.github.jan.supabase.auth.auth
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.BufferedSink
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max

/**
 * Data layer for X Social. It talks to the EXISTING Supabase project exactly like the website
 * (src/social/db.ts): same RPC names/arguments, same tables, same buckets. Nothing here changes the schema.
 * Requests are authenticated with the signed-in user's JWT, so Row Level Security stays in force.
 */
object SocialApi {
    const val B_PUBLIC = SupabaseModule.BUCKET_PUBLIC
    const val B_MEDIA = SupabaseModule.BUCKET_MEDIA
    const val B_DM = SupabaseModule.BUCKET_DM

    class SocialException(message: String, val code: String = "other") : Exception(message)

    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        encodeDefaults = true
    }

    private val JSON_MT = "application/json".toMediaType()
    private val http get() = SupabaseModule.httpClient
    private val uploadHttp by lazy {
        SupabaseModule.httpClient.newBuilder()
            .readTimeout(180, TimeUnit.SECONDS)
            .writeTimeout(180, TimeUnit.SECONDS)
            .build()
    }
    private val bg = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun enc(path: String): String =
        path.split("/").joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

    // ---------------------------------------------------------------- auth + raw requests

    suspend fun currentUserId(): String? = withContext(Dispatchers.IO) {
        runCatching { SupabaseModule.client.auth.currentSessionOrNull()?.user?.id }.getOrNull()
    }

    private suspend fun token(): String? = withContext(Dispatchers.IO) {
        runCatching { SupabaseModule.client.auth.currentSessionOrNull()?.accessToken }.getOrNull()
    }

    suspend fun accessToken(): String? = token()

    private suspend fun refresh(): Boolean = runCatching {
        SupabaseModule.client.auth.refreshCurrentSession()
        true
    }.getOrDefault(false)

    private suspend fun execute(
        method: String,
        path: String,
        body: String?,
        headers: Map<String, String>,
        tok: String
    ): Pair<Int, String> = withContext(Dispatchers.IO) {
        try {
            val rb = body?.toRequestBody(JSON_MT)
            val b = Request.Builder()
                .url(SupabaseModule.supabaseUrl + path)
                .header("apikey", SupabaseModule.supabaseAnonKey)
                .header("Authorization", "Bearer $tok")
            headers.forEach { (k, v) -> b.header(k, v) }
            when (method) {
                "GET" -> b.get()
                "POST" -> b.post(rb ?: "".toRequestBody(JSON_MT))
                "PATCH" -> b.patch(rb ?: "".toRequestBody(JSON_MT))
                else -> if (rb != null) b.delete(rb) else b.delete()
            }
            http.newCall(b.build()).execute().use { it.code to it.body?.string().orEmpty() }
        } catch (e: IOException) {
            throw SocialException("No connection. Check your internet and try again.", "network")
        }
    }

    private suspend fun request(
        method: String,
        path: String,
        body: String? = null,
        headers: Map<String, String> = emptyMap()
    ): Pair<Int, String> {
        var attempt = 0
        while (true) {
            val tok = token() ?: throw SocialException("Please sign in again.", "auth")
            val result = execute(method, path, body, headers, tok)
            if (result.first == 401 && attempt == 0 && refresh()) {
                attempt++
                continue
            }
            return result
        }
    }

    private fun fail(status: Int, text: String): SocialException {
        var pg = ""
        var msg = ""
        runCatching {
            val o = json.parseToJsonElement(text).jsonObject
            pg = (o["code"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            msg = (o["message"] as? JsonPrimitive)?.contentOrNull
                ?: (o["error"] as? JsonPrimitive)?.contentOrNull
                ?: (o["msg"] as? JsonPrimitive)?.contentOrNull
                ?: ""
        }
        if (msg.isBlank()) msg = "Something went wrong."
        return when {
            pg in setOf("PGRST202", "PGRST205", "42P01", "42883") || msg.contains("schema cache", true) ->
                SocialException("X Social is not set up yet.", "not_setup")
            pg == "28000" || pg == "PGRST301" || msg.contains("jwt", true) || status == 401 ->
                SocialException("Please sign in again.", "auth")
            pg == "42501" -> SocialException(
                if (Regex("row-level security|permission denied", RegexOption.IGNORE_CASE).containsMatchIn(msg))
                    "You are not allowed to do that." else msg,
                "denied"
            )
            pg == "23505" -> SocialException("That already exists.", "duplicate")
            pg == "23514" -> SocialException("That value is not allowed.", "invalid")
            else -> SocialException(msg, if (pg == "P0002") "missing" else "other")
        }
    }

    // ---------------------------------------------------------------- RPC

    fun args(vararg p: Pair<String, Any?>): JsonObject = buildJsonObject {
        p.forEach { (k, v) -> put(k, toJson(v)) }
    }

    private fun toJson(v: Any?): JsonElement = when (v) {
        null -> JsonNull
        is JsonElement -> v
        is String -> JsonPrimitive(v)
        is Boolean -> JsonPrimitive(v)
        is Int -> JsonPrimitive(v)
        is Long -> JsonPrimitive(v)
        is Number -> JsonPrimitive(v)
        is List<*> -> JsonArray(v.map { toJson(it) })
        else -> JsonPrimitive(v.toString())
    }

    suspend fun rpcRaw(fn: String, a: JsonObject = JsonObject(emptyMap())): JsonElement {
        val (code, text) = request("POST", "/rest/v1/rpc/$fn", a.toString())
        if (code !in 200..299) throw fail(code, text)
        return if (text.isBlank()) JsonNull else json.parseToJsonElement(text)
    }

    suspend inline fun <reified T> rpc(fn: String, a: JsonObject = JsonObject(emptyMap())): T =
        json.decodeFromJsonElement<T>(rpcRaw(fn, a))

    suspend inline fun <reified T> rpcList(fn: String, a: JsonObject = JsonObject(emptyMap())): List<T> {
        val el = rpcRaw(fn, a)
        return if (el is JsonArray) json.decodeFromJsonElement<List<T>>(el) else emptyList()
    }

    suspend inline fun <reified T : Any> rpcOrNull(fn: String, a: JsonObject = JsonObject(emptyMap())): T? {
        val el = rpcRaw(fn, a)
        return if (el is JsonNull || el !is JsonObject) null else json.decodeFromJsonElement<T>(el)
    }

    suspend fun rpcString(fn: String, a: JsonObject): String =
        (rpcRaw(fn, a) as? JsonPrimitive)?.contentOrNull.orEmpty()

    // ---------------------------------------------------------------- table operations (rules live in the database)

    private suspend fun table(method: String, path: String, body: String?, prefer: String): String {
        val (code, text) = request(method, "/rest/v1/$path", body, mapOf("Prefer" to prefer))
        if (code !in 200..299) throw fail(code, text)
        return text
    }

    private suspend fun ignoreDuplicate(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: SocialException) {
            if (e.code != "duplicate") throw e
        }
    }

    suspend fun setLike(postId: String, me: String, on: Boolean) {
        if (on) ignoreDuplicate { table("POST", "social_likes", args("post_id" to postId).toString(), "return=minimal") }
        else table("DELETE", "social_likes?post_id=eq.$postId&user_id=eq.$me", null, "return=minimal")
    }

    suspend fun setCommentLike(commentId: String, me: String, on: Boolean) {
        if (on) ignoreDuplicate { table("POST", "social_comment_likes", args("comment_id" to commentId).toString(), "return=minimal") }
        else table("DELETE", "social_comment_likes?comment_id=eq.$commentId&user_id=eq.$me", null, "return=minimal")
    }

    suspend fun setSaved(postId: String, me: String, on: Boolean) {
        if (on) ignoreDuplicate { table("POST", "social_saved_posts", args("post_id" to postId).toString(), "return=minimal") }
        else table("DELETE", "social_saved_posts?post_id=eq.$postId&user_id=eq.$me", null, "return=minimal")
    }

    /** Returns "accepted" or "pending". */
    suspend fun followUser(userId: String): String {
        val text = table("POST", "social_follows", args("followee_id" to userId).toString(), "return=representation")
        val first = runCatching { json.parseToJsonElement(text).jsonArray.firstOrNull()?.jsonObject }.getOrNull()
        return (first?.get("status") as? JsonPrimitive)?.contentOrNull ?: "accepted"
    }

    suspend fun unfollowUser(me: String, userId: String) {
        table("DELETE", "social_follows?follower_id=eq.$me&followee_id=eq.$userId", null, "return=minimal")
    }

    suspend fun removeFollower(me: String, followerId: String) {
        table("DELETE", "social_follows?follower_id=eq.$followerId&followee_id=eq.$me", null, "return=minimal")
    }

    suspend fun blockUser(userId: String) {
        table("POST", "social_blocks", args("blocked_id" to userId).toString(), "return=minimal")
    }

    suspend fun unblockUser(me: String, userId: String) {
        table("DELETE", "social_blocks?blocker_id=eq.$me&blocked_id=eq.$userId", null, "return=minimal")
    }

    suspend fun addComment(postId: String, body: String, parentId: String?) {
        val o = if (parentId != null) args("post_id" to postId, "body" to body, "parent_id" to parentId)
        else args("post_id" to postId, "body" to body)
        table("POST", "social_comments", o.toString(), "return=minimal")
    }

    suspend fun deleteComment(id: String) {
        table("DELETE", "social_comments?id=eq.$id", null, "return=minimal")
    }

    suspend fun deletePost(id: String) {
        table("DELETE", "social_posts?id=eq.$id", null, "return=minimal")
    }

    suspend fun sendReport(type: String, id: String, reason: String, details: String) {
        val o = if (details.isNotBlank()) args("target_type" to type, "target_id" to id, "reason" to reason, "details" to details.trim())
        else args("target_type" to type, "target_id" to id, "reason" to reason)
        ignoreDuplicate { table("POST", "social_reports", o.toString(), "return=minimal") }
    }

    /** Sends a message; returns the new message id (or empty if the server did not echo it). */
    suspend fun sendMessage(conv: String, body: String?, attachment: String?): Pair<String, String> {
        val o = buildJsonObject {
            put("conversation_id", JsonPrimitive(conv))
            if (!body.isNullOrBlank()) put("body", JsonPrimitive(body))
            if (attachment != null) {
                put("attachment_path", JsonPrimitive(attachment))
                put("attachment_kind", JsonPrimitive("image"))
            }
        }
        val text = table("POST", "social_messages", o.toString(), "return=representation")
        val first = runCatching { json.parseToJsonElement(text).jsonArray.firstOrNull()?.jsonObject }.getOrNull()
        return ((first?.get("id") as? JsonPrimitive)?.contentOrNull.orEmpty()) to
            ((first?.get("created_at") as? JsonPrimitive)?.contentOrNull.orEmpty())
    }

    suspend fun updateProfile(me: String, patch: JsonObject) {
        try {
            table("PATCH", "social_profiles?user_id=eq.$me", patch.toString(), "return=minimal")
        } catch (e: SocialException) {
            if (e.code == "duplicate") throw SocialException("That username is taken.", "duplicate")
            throw e
        }
    }

    suspend fun unreadCounts(): Pair<Int, Int> {
        val o = rpcRaw("social_unread_counts") as? JsonObject ?: return 0 to 0
        fun n(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toInt() ?: 0
        return n("notifications") to n("messages")
    }

    // ---------------------------------------------------------------- storage: public + signed URLs

    /** Avatars and badge images live in the public bucket: no signing needed. */
    fun publicUrl(path: String?): String? = SupabaseModule.publicStorageUrl(path)

    private val signedCache = ConcurrentHashMap<String, Pair<String, Long>>()
    private val waiting = HashMap<String, MutableList<CompletableDeferred<String?>>>()
    private val batchLock = Mutex()
    private var flushJob: Job? = null

    /**
     * Private media (social-media, social-dm) must be signed. Requests are batched (one HTTP call per
     * bucket per ~25 ms) and cached for 50 minutes, like the website. THIS is what the Android app was missing:
     * it built public URLs for private buckets, so every post/story/chat image failed.
     */
    suspend fun signedUrl(bucket: String, path: String): String? {
        if (path.isBlank()) return null
        val key = "$bucket|$path"
        signedCache[key]?.let { if (it.second > System.currentTimeMillis()) return it.first }
        val d = CompletableDeferred<String?>()
        batchLock.withLock {
            waiting.getOrPut(key) { mutableListOf() }.add(d)
            if (flushJob?.isActive != true) {
                flushJob = bg.launch {
                    delay(25)
                    flushSigned()
                }
            }
        }
        return d.await()
    }

    fun forgetSigned(bucket: String, path: String) {
        signedCache.remove("$bucket|$path")
    }

    private suspend fun flushSigned() {
        val batch: Map<String, List<CompletableDeferred<String?>>> = batchLock.withLock {
            val copy = HashMap<String, List<CompletableDeferred<String?>>>(waiting)
            waiting.clear()
            flushJob = null
            copy
        }
        val byBucket = batch.keys.groupBy({ it.substringBefore('|') }, { it.substringAfter('|') })
        for ((bucket, paths) in byBucket) {
            val resolved = HashMap<String, String>()
            runCatching {
                val body = buildJsonObject {
                    put("expiresIn", JsonPrimitive(3600))
                    put("paths", buildJsonArray { paths.forEach { add(JsonPrimitive(it)) } })
                }.toString()
                val (code, text) = request("POST", "/storage/v1/object/sign/$bucket", body)
                if (code in 200..299) {
                    json.parseToJsonElement(text).jsonArray.forEach { el ->
                        val o = el.jsonObject
                        val p = (o["path"] as? JsonPrimitive)?.contentOrNull
                        val s = (o["signedURL"] as? JsonPrimitive)?.contentOrNull
                            ?: (o["signedUrl"] as? JsonPrimitive)?.contentOrNull
                        if (p != null && !s.isNullOrBlank()) {
                            val rel = if (s.startsWith("/")) s else "/$s"
                            resolved[p] = if (s.startsWith("http")) s else SupabaseModule.supabaseUrl + "/storage/v1" + rel
                        }
                    }
                }
            }
            for (p in paths) {
                val key = "$bucket|$p"
                val url = resolved[p]
                if (url != null) signedCache[key] = url to (System.currentTimeMillis() + 50 * 60 * 1000L)
                batch[key].orEmpty().forEach { it.complete(url) }
            }
        }
    }

    // ---------------------------------------------------------------- storage: upload / remove

    class UploadBody(val contentType: String, val length: Long, val open: () -> InputStream) {
        companion object {
            fun ofBytes(bytes: ByteArray, type: String) = UploadBody(type, bytes.size.toLong()) { ByteArrayInputStream(bytes) }
        }
    }

    private const val TOO_LARGE =
        "The storage server refused this file because it is larger than the upload limit. The free Supabase plan allows at most 50 MB per file."

    /** Streams the file to Storage (no whole-file copy in memory) and reports progress 0..1. */
    suspend fun uploadFile(bucket: String, path: String, body: UploadBody, onProgress: (Float) -> Unit = {}) {
        val tok = token() ?: throw SocialException("Please sign in again.", "auth")
        val rb = object : RequestBody() {
            override fun contentType() = body.contentType.toMediaType()
            override fun contentLength() = body.length
            override fun writeTo(sink: BufferedSink) {
                body.open().use { input ->
                    val buf = ByteArray(64 * 1024)
                    var sent = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        sink.write(buf, 0, n)
                        sent += n
                        onProgress((sent.toFloat() / max(1L, body.length)).coerceAtMost(1f))
                    }
                }
            }
        }
        val req = Request.Builder()
            .url("${SupabaseModule.supabaseUrl}/storage/v1/object/$bucket/${enc(path)}")
            .header("apikey", SupabaseModule.supabaseAnonKey)
            .header("Authorization", "Bearer $tok")
            .header("Cache-Control", "max-age=31536000")
            .post(rb)
            .build()
        val (code, text) = withContext(Dispatchers.IO) {
            try {
                uploadHttp.newCall(req).execute().use { it.code to it.body?.string().orEmpty() }
            } catch (e: IOException) {
                throw SocialException("Upload failed. Check your connection and try again.", "network")
            }
        }
        if (code in 200..299) return
        var m = "Upload failed."
        runCatching {
            val o = json.parseToJsonElement(text).jsonObject
            m = (o["message"] as? JsonPrimitive)?.contentOrNull ?: (o["error"] as? JsonPrimitive)?.contentOrNull ?: m
        }
        when {
            code == 413 -> m = TOO_LARGE
            code == 403 || m.contains("row-level security", true) -> m = "You are not allowed to upload that."
            code == 415 || m.contains("mime", true) -> m = "That file type is not allowed."
        }
        throw SocialException(m, "upload")
    }

    /** Best effort: an orphaned file is harmless. */
    suspend fun removeFiles(bucket: String, paths: List<String>) {
        if (paths.isEmpty()) return
        runCatching {
            val body = buildJsonObject { put("prefixes", buildJsonArray { paths.forEach { add(JsonPrimitive(it)) } }) }.toString()
            request("DELETE", "/storage/v1/object/$bucket", body)
        }
    }

    // ---------------------------------------------------------------- realtime (Phoenix channel over OkHttp WebSocket)

    sealed interface RtEvent {
        data object MessageChanged : RtEvent
        data object NotificationAdded : RtEvent
        data object Resync : RtEvent
    }

    /**
     * One realtime channel for the whole feature, same subscriptions as the website:
     * INSERT/UPDATE on social_messages and INSERT on this user's social_notifications.
     * RLS applies because the user's JWT is sent with the join message.
     */
    class Realtime(private val userId: String, private val emit: (RtEvent) -> Unit) {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val _live = MutableStateFlow(false)
        val live: StateFlow<Boolean> = _live
        private var socket: WebSocket? = null
        private var beat: Job? = null
        private var loop: Job? = null
        private var everConnected = false
        private val refSeq = AtomicInteger(1)

        fun start() {
            if (loop?.isActive == true) return
            loop = scope.launch {
                var backoff = 2000L
                while (isActive) {
                    val closed = CompletableDeferred<Unit>()
                    connect(closed)
                    closed.await()
                    _live.value = false
                    delay(backoff)
                    backoff = (backoff * 2).coerceAtMost(15_000L)
                }
            }
        }

        fun stop() {
            loop?.cancel()
            beat?.cancel()
            socket?.close(1000, null)
            socket = null
            _live.value = false
            scope.coroutineContext[Job]?.cancel()
        }

        private fun nextRef(): String = refSeq.getAndIncrement().toString()

        private suspend fun connect(closed: CompletableDeferred<Unit>) {
            val tok = token() ?: run { closed.complete(Unit); return }
            val base = SupabaseModule.supabaseUrl
            if (base.isBlank()) { closed.complete(Unit); return }
            val wsUrl = base.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://") +
                "/realtime/v1/websocket?apikey=" + URLEncoder.encode(SupabaseModule.supabaseAnonKey, "UTF-8") + "&vsn=1.0.0"
            val topic = "realtime:xs-$userId"
            val listener = object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    val join = buildJsonObject {
                        put("topic", JsonPrimitive(topic))
                        put("event", JsonPrimitive("phx_join"))
                        put("ref", JsonPrimitive("join"))
                        put("join_ref", JsonPrimitive("join"))
                        put("payload", buildJsonObject {
                            put("config", buildJsonObject {
                                put("broadcast", buildJsonObject { put("ack", JsonPrimitive(false)); put("self", JsonPrimitive(false)) })
                                put("presence", buildJsonObject { put("key", JsonPrimitive("")) })
                                put("private", JsonPrimitive(false))
                                put("postgres_changes", buildJsonArray {
                                    add(buildJsonObject { put("event", JsonPrimitive("INSERT")); put("schema", JsonPrimitive("public")); put("table", JsonPrimitive("social_messages")) })
                                    add(buildJsonObject { put("event", JsonPrimitive("UPDATE")); put("schema", JsonPrimitive("public")); put("table", JsonPrimitive("social_messages")) })
                                    add(buildJsonObject {
                                        put("event", JsonPrimitive("INSERT")); put("schema", JsonPrimitive("public"))
                                        put("table", JsonPrimitive("social_notifications")); put("filter", JsonPrimitive("user_id=eq.$userId"))
                                    })
                                })
                            })
                            put("access_token", JsonPrimitive(tok))
                        })
                    }
                    webSocket.send(join.toString())
                    beat?.cancel()
                    beat = scope.launch {
                        while (isActive) {
                            delay(25_000)
                            webSocket.send(buildJsonObject {
                                put("topic", JsonPrimitive("phoenix")); put("event", JsonPrimitive("heartbeat"))
                                put("payload", JsonObject(emptyMap())); put("ref", JsonPrimitive(nextRef()))
                            }.toString())
                        }
                    }
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val o = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return
                    val event = (o["event"] as? JsonPrimitive)?.contentOrNull
                    when (event) {
                        "phx_reply" -> {
                            val status = ((o["payload"] as? JsonObject)?.get("status") as? JsonPrimitive)?.contentOrNull
                            if (status == "ok" && (o["topic"] as? JsonPrimitive)?.contentOrNull == topic) {
                                _live.value = true
                                if (everConnected) emit(RtEvent.Resync)
                                everConnected = true
                            } else if (status == "error" && (o["topic"] as? JsonPrimitive)?.contentOrNull == topic) {
                                webSocket.close(1000, null)
                            }
                        }
                        "postgres_changes" -> {
                            val data = (o["payload"] as? JsonObject)?.get("data") as? JsonObject
                            when ((data?.get("table") as? JsonPrimitive)?.contentOrNull) {
                                "social_messages" -> emit(RtEvent.MessageChanged)
                                "social_notifications" -> emit(RtEvent.NotificationAdded)
                            }
                        }
                        "phx_close", "phx_error" -> webSocket.close(1000, null)
                    }
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    beat?.cancel(); closed.complete(Unit)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    beat?.cancel(); closed.complete(Unit)
                }
            }
            socket = http.newBuilder().pingInterval(0, TimeUnit.SECONDS).readTimeout(0, TimeUnit.SECONDS).build()
                .newWebSocket(Request.Builder().url(wsUrl).build(), listener)
        }
    }
}
