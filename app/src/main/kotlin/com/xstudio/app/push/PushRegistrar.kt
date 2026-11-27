package com.xstudio.app.push

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.xstudio.app.network.SocialApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Connects this device to the signed-in account so the server knows where to send pushes. */
object PushRegistrar {
    private const val PREFS = "xs_push"
    private const val TOPIC_ALL = "xs-all"
    private var app: Context? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun init(ctx: Context) {
        if (app == null) app = ctx.applicationContext
    }

    /** False when google-services.json was not added to the build. Push is then simply off. */
    fun firebaseReady(): Boolean {
        val c = app ?: return false
        return runCatching { FirebaseApp.getApps(c).isNotEmpty() }.getOrDefault(false)
    }

    private fun prefs() = app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun onNewToken(token: String) {
        prefs()?.edit()?.putString("token", token)?.apply()
        scope.launch { registerCurrent() }
    }

    private fun versionCode(): Int {
        val c = app ?: return 0
        return runCatching {
            @Suppress("DEPRECATION")
            c.packageManager.getPackageInfo(c.packageName, 0).versionCode
        }.getOrDefault(0)
    }

    private suspend fun fetchToken(): String? = suspendCancellableCoroutine { cont ->
        runCatching {
            FirebaseMessaging.getInstance().token.addOnCompleteListener { t ->
                if (cont.isActive) cont.resume(if (t.isSuccessful) t.result else null)
            }
        }.onFailure { if (cont.isActive) cont.resume(null) }
    }

    /** Safe to call often (after sign-in, on app start). Returns true when the server has this device's token. */
    suspend fun registerCurrent(): Boolean {
        if (!firebaseReady()) return false
        val token = fetchToken() ?: prefs()?.getString("token", null) ?: return false
        prefs()?.edit()?.putString("token", token)?.apply()
        runCatching { FirebaseMessaging.getInstance().subscribeToTopic(TOPIC_ALL) }
        // A flaky connection right after sign-in must not leave this phone permanently unregistered.
        for (waitMs in longArrayOf(0, 3_000, 10_000)) {
            if (waitMs > 0) delay(waitMs)
            try {
                SocialApi.rpcRaw("register_push_token", SocialApi.args("p_token" to token, "p_app_version" to versionCode()))
                return true
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // try again
            }
        }
        return false
    }

    /** Call BEFORE signing out so the next person on this phone does not receive your notifications. */
    suspend fun unregister() {
        if (!firebaseReady()) return
        val token = prefs()?.getString("token", null)
        if (token != null) runCatching { SocialApi.rpcRaw("unregister_push_token", SocialApi.args("p_token" to token)) }
        suspendCancellableCoroutine<Unit> { cont ->
            runCatching {
                FirebaseMessaging.getInstance().deleteToken().addOnCompleteListener {
                    if (cont.isActive) cont.resume(Unit)
                }
            }.onFailure { if (cont.isActive) cont.resume(Unit) }
        }
        prefs()?.edit()?.remove("token")?.apply()
    }
}
