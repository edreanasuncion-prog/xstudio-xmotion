package com.xstudio.app.authentication

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.spring
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.window.Dialog
import com.xstudio.app.core.designsystem.XLogoMark
import com.xstudio.app.core.designsystem.XOrange
import com.xstudio.app.core.designsystem.xClickable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import com.xstudio.app.core.designsystem.xAppear
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xstudio.app.core.designsystem.XBlack
import com.xstudio.app.core.designsystem.XGlassBorder
import com.xstudio.app.core.designsystem.XWhite
import com.xstudio.app.data.model.UserProfile
import com.xstudio.app.network.SupabaseInitResult
import com.xstudio.app.network.SupabaseModule
import io.github.jan.supabase.auth.OtpType
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.handleDeeplinks
import io.github.jan.supabase.auth.providers.Apple
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** START = "Sign up" (website default), CREATE = username + password, VERIFY_OTP = 6-digit code, LOGIN = log in. */
enum class AuthStep { START, CREATE, VERIFY_OTP, LOGIN }

data class AuthUiState(
    val isLoading: Boolean = true,
    val isAuthenticated: Boolean = false,
    val step: AuthStep = AuthStep.START,
    val otpReturnStep: AuthStep = AuthStep.CREATE,
    val pendingEmail: String = "",
    val userProfile: UserProfile? = null,
    val errorMessage: String? = null,
    val infoMessage: String? = null,
    /** Whether Supabase reports the OAuth provider as enabled (from /auth/v1/settings). */
    val googleEnabled: Boolean = false,
    val appleEnabled: Boolean = false,
    /** Non-null when Supabase could not be initialized. Authentication is never bypassed in this state. */
    val configError: String? = null
)

private enum class SignUpOutcome { NEEDS_CODE, SIGNED_IN, EXISTS }

class AuthViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private var sessionJob: Job? = null
    private val jsonType = "application/json".toMediaType()
    private val parser = Json { ignoreUnknownKeys = true; isLenient = true }

    init {
        initializeAndObserve()
    }

    fun retryInitialization() = initializeAndObserve()

    private fun initializeAndObserve() {
        sessionJob?.cancel()
        _uiState.value = _uiState.value.copy(isLoading = true, isAuthenticated = false, configError = null)
        sessionJob = viewModelScope.launch {
            when (val init = SupabaseModule.initialize()) {
                is SupabaseInitResult.Failed -> {
                    _uiState.value = AuthUiState(isLoading = false, isAuthenticated = false, configError = init.reason)
                    return@launch
                }
                SupabaseInitResult.Ready -> Unit
            }
            launch { loadProviders() }
            SupabaseModule.client.auth.sessionStatus.collect { status ->
                when (status) {
                    is SessionStatus.Authenticated -> {
                        val user = status.session.user
                        val profile = fetchOrBuildProfile(user?.id.orEmpty(), user?.email.orEmpty(), user?.createdAt?.toString().orEmpty())
                        _uiState.value = _uiState.value.copy(
                            isLoading = false, isAuthenticated = true, userProfile = profile,
                            errorMessage = null, infoMessage = null, configError = null
                        )
                        launch { runCatching { com.xstudio.app.push.PushRegistrar.registerCurrent() } }
                    }
                    is SessionStatus.NotAuthenticated -> {
                        _uiState.value = _uiState.value.copy(isLoading = false, isAuthenticated = false, userProfile = null)
                    }
                    is SessionStatus.Initializing -> {
                        _uiState.value = _uiState.value.copy(isLoading = true)
                    }
                    else -> {
                        _uiState.value = _uiState.value.copy(
                            isLoading = false, isAuthenticated = false,
                            infoMessage = "Could not refresh your saved session. Check your connection."
                        )
                    }
                }
            }
        }
    }

    /** Reads which OAuth providers the Supabase project actually has switched on. */
    private suspend fun loadProviders() = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(SupabaseModule.supabaseUrl + "/auth/v1/settings")
                .header("apikey", SupabaseModule.supabaseAnonKey).build()
            SupabaseModule.httpClient.newCall(req).execute().use { r ->
                if (r.isSuccessful) {
                    val ext = parser.parseToJsonElement(r.body?.string().orEmpty()).jsonObject["external"] as? JsonObject
                    _uiState.value = _uiState.value.copy(
                        googleEnabled = (ext?.get("google") as? JsonPrimitive)?.booleanOrNull == true,
                        appleEnabled = (ext?.get("apple") as? JsonPrimitive)?.booleanOrNull == true
                    )
                }
            }
        }
        Unit
    }

    private suspend fun fetchOrBuildProfile(userId: String, email: String, createdAt: String): UserProfile {
        val fallback = UserProfile(id = userId, username = email.substringBefore("@"), email = email, role = "free", createdAt = createdAt.take(10))
        // The role is decided by the database (owner / developer / admin table, then the rank table). There is no
        // `profiles` table in this project, so ask the same RPC the rest of X Social uses.
        return runCatching {
            var acc = com.xstudio.app.network.SocialApi.rpcOrNull<com.xstudio.app.data.model.SocialAccount>("social_my_account")
            if (acc?.profile == null) {
                com.xstudio.app.network.SocialApi.rpcRaw("social_ensure_profile")
                acc = com.xstudio.app.network.SocialApi.rpcOrNull<com.xstudio.app.data.model.SocialAccount>("social_my_account")
            }
            if (acc == null) fallback else fallback.copy(
                username = acc.author?.username ?: acc.profile?.username ?: fallback.username,
                role = acc.staffRole ?: acc.author?.rank ?: "free"
            )
        }.getOrDefault(fallback)
    }

    private fun friendly(e: Throwable, fallback: String): String {
        val m = (e.message ?: e.localizedMessage ?: "").trim()
        val l = m.lowercase()
        return when {
            "invalid login credentials" in l -> "Incorrect email or password."
            "already registered" in l || "already been registered" in l || "already exists" in l -> "An account with this email already exists. Log in instead."
            "rate limit" in l || "too many" in l || "security purposes" in l -> "Too many attempts. Wait a minute and try again."
            "password" in l && ("weak" in l || "least" in l || "short" in l) -> "That password is too weak. Use at least 8 characters."
            "token" in l && ("expired" in l || "invalid" in l) -> "That code is wrong or has expired. Request a new one."
            e is java.io.IOException || "unable to resolve" in l || "timeout" in l || "failed to connect" in l -> "No connection. Check your internet and try again."
            m.isBlank() -> fallback
            else -> m
        }
    }

    private fun fail(msg: String) {
        _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = msg, infoMessage = null)
    }

    fun setProviderMessage(message: String) {
        _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = null, infoMessage = message)
    }

    fun setStep(step: AuthStep) {
        _uiState.value = _uiState.value.copy(step = step, errorMessage = null, infoMessage = null, isLoading = false)
    }

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(errorMessage = null, infoMessage = null)
    }

    /** START -> CREATE after validating the email. */
    fun continueWithEmail(email: String) {
        val e = email.trim()
        if (!Regex("^\\S+@\\S+\\.\\S+$").matches(e)) return fail("Enter a valid email address.")
        _uiState.value = _uiState.value.copy(pendingEmail = e, step = AuthStep.CREATE, errorMessage = null, infoMessage = null)
    }

    fun signIn(email: String, password: String) {
        val e = email.trim()
        if (!Regex("^\\S+@\\S+\\.\\S+$").matches(e)) return fail("Enter a valid email address.")
        if (password.isEmpty()) return fail("Enter your password.")
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null, infoMessage = null)
            runCatching {
                SupabaseModule.client.auth.signInWith(Email) {
                    this.email = e
                    this.password = password
                }
            }.onFailure { ex ->
                val msg = (ex.message ?: "").lowercase()
                if ("not confirmed" in msg || "email_not_confirmed" in msg || "confirm" in msg && "email" in msg) {
                    // Same as the website: an unverified account gets a fresh code and lands on the code screen.
                    runCatching { postAuth("/auth/v1/resend", buildJsonObject { put("type", "signup"); put("email", e) }.toString()) }
                    _uiState.value = _uiState.value.copy(
                        isLoading = false, pendingEmail = e, step = AuthStep.VERIFY_OTP, otpReturnStep = AuthStep.LOGIN,
                        infoMessage = "Your email is not verified yet. We sent a 6-digit code to $e."
                    )
                } else fail(friendly(ex, "Login failed"))
            }
        }
    }

    private suspend fun postAuth(path: String, body: String): Pair<Int, String> = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(SupabaseModule.supabaseUrl + path)
            .header("apikey", SupabaseModule.supabaseAnonKey)
            .post(body.toRequestBody(jsonType)).build()
        SupabaseModule.httpClient.newCall(req).execute().use { it.code to it.body?.string().orEmpty() }
    }

    /**
     * Registers through the Supabase Auth REST endpoint so the response can tell "new account" from
     * "this email is already registered" (the SDK hides that). Behaviour matches the website.
     */
    private suspend fun registerRaw(email: String, password: String, username: String): SignUpOutcome {
        val body = buildJsonObject {
            put("email", email)
            put("password", password)
            put("data", buildJsonObject { put("username", username) })
        }.toString()
        val (code, text) = postAuth("/auth/v1/signup", body)
        val obj = runCatching { parser.parseToJsonElement(text).jsonObject }.getOrNull()
        if (code !in 200..299) {
            val msg = listOf("msg", "error_description", "message", "error").firstNotNullOfOrNull { (obj?.get(it) as? JsonPrimitive)?.contentOrNull }
            throw IllegalStateException(msg ?: "Sign up failed")
        }
        if ((obj?.get("access_token") as? JsonPrimitive)?.contentOrNull != null) return SignUpOutcome.SIGNED_IN
        val identities = obj?.get("identities")
        if (identities is JsonArray && identities.isEmpty()) return SignUpOutcome.EXISTS
        return SignUpOutcome.NEEDS_CODE
    }

    fun signUp(username: String, email: String, password: String, confirm: String) {
        val u = username.trim()
        val e = email.trim()
        if (!Regex("^[A-Za-z0-9_]{3,20}$").matches(u)) return fail("Username must be 3 to 20 letters, numbers or underscores.")
        if (password.length < 8) return fail("Password must be at least 8 characters.")
        if (password != confirm) return fail("The passwords do not match.")
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null, infoMessage = null)
            try {
                when (registerRaw(e, password, u)) {
                    SignUpOutcome.EXISTS -> fail("An account with this email already exists. Log in instead.")
                    SignUpOutcome.NEEDS_CODE -> _uiState.value = _uiState.value.copy(
                        isLoading = false, pendingEmail = e, step = AuthStep.VERIFY_OTP, otpReturnStep = AuthStep.CREATE,
                        infoMessage = "Enter the 6-digit verification code sent to $e"
                    )
                    SignUpOutcome.SIGNED_IN -> {
                        // Email confirmation is switched off in Supabase: sign in so the app gets the session.
                        SupabaseModule.client.auth.signInWith(Email) { this.email = e; this.password = password }
                    }
                }
            } catch (ex: Exception) {
                fail(friendly(ex, "Sign up failed"))
            }
        }
    }

    fun verifySixDigitOtp(email: String, sixDigitCode: String) {
        val code = sixDigitCode.trim()
        if (code.length != 6 || !code.all { it.isDigit() }) return fail("Enter the 6-digit code from your email.")
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
            runCatching {
                SupabaseModule.client.auth.verifyEmailOtp(type = OtpType.Email.SIGNUP, email = email.trim(), token = code)
            }.onFailure { ex -> fail(friendly(ex, "Invalid 6-digit verification code")) }
        }
    }

    fun resendCode(email: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null, infoMessage = null)
            try {
                val (c, t) = postAuth("/auth/v1/resend", buildJsonObject { put("type", "signup"); put("email", email.trim()) }.toString())
                if (c in 200..299) _uiState.value = _uiState.value.copy(isLoading = false, infoMessage = "We sent a new code to ${email.trim()}.")
                else fail(friendly(IllegalStateException(t), "Could not resend the code"))
            } catch (ex: Exception) { fail(friendly(ex, "Could not resend the code")) }
        }
    }

    fun signInWithGoogle() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null, infoMessage = null)
            runCatching { SupabaseModule.client.auth.signInWith(Google) }
                .onFailure { e -> fail(friendly(e, "Google sign-in could not be started")) }
                .onSuccess { _uiState.value = _uiState.value.copy(isLoading = false, infoMessage = "Complete sign-in in your browser.") }
        }
    }

    fun signInWithApple() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null, infoMessage = null)
            runCatching { SupabaseModule.client.auth.signInWith(Apple) }
                .onFailure { e -> fail(friendly(e, "Apple sign-in could not be started")) }
                .onSuccess { _uiState.value = _uiState.value.copy(isLoading = false, infoMessage = "Complete sign-in in your browser.") }
        }
    }

    fun handleAuthDeepLink(intent: Intent?) {
        if (intent == null || intent.data == null) return
        viewModelScope.launch {
            when (SupabaseModule.initialize()) {
                is SupabaseInitResult.Failed -> return@launch
                SupabaseInitResult.Ready -> runCatching { SupabaseModule.client.handleDeeplinks(intent) }
                    .onFailure { e -> fail(friendly(e, "Could not complete sign-in")) }
            }
        }
    }

    fun signOut() {
        viewModelScope.launch {
            runCatching { com.xstudio.app.push.PushRegistrar.unregister() }
            runCatching { SupabaseModule.client.auth.signOut() }
            _uiState.value = AuthUiState(isLoading = false, isAuthenticated = false, step = AuthStep.LOGIN)
        }
    }
}

// ------------------------------------------------------------------------------------------ UI

private val InkText = Color(0xFF111111)
private val Muted = Color(0xFFA9A9AE)
private val Faint = Color(0xFF6F6F75)
private val FieldBg = Color(0xFF0F0F11)
private val FieldBorder = Color(0xFF38383C)

@Composable
private fun GoogleG(size: androidx.compose.ui.unit.Dp = 22.dp) {
    val parts = remember {
        listOf(
            "M24 9.5c3.54 0 6.71 1.22 9.21 3.6l6.85-6.85C35.9 2.38 30.47 0 24 0 14.62 0 6.51 5.38 2.56 13.22l7.98 6.19C12.43 13.72 17.74 9.5 24 9.5z" to Color(0xFFEA4335),
            "M46.98 24.55c0-1.57-.15-3.09-.38-4.55H24v9.02h12.94c-.58 2.96-2.26 5.48-4.78 7.18l7.73 6c4.51-4.18 7.09-10.36 7.09-17.65z" to Color(0xFF4285F4),
            "M10.53 28.59c-.48-1.45-.76-2.99-.76-4.59s.27-3.14.76-4.59l-7.98-6.19C.92 16.46 0 20.12 0 24c0 3.88.92 7.54 2.56 10.78l7.97-6.19z" to Color(0xFFFBBC05),
            "M24 48c6.48 0 11.93-2.13 15.89-5.81l-7.73-6c-2.15 1.45-4.92 2.3-8.16 2.3-6.26 0-11.57-4.22-13.47-9.91l-7.98 6.19C6.51 42.62 14.62 48 24 48z" to Color(0xFF34A853)
        ).map { PathParser().parsePathString(it.first).toPath() to it.second }
    }
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension / 48f
        withTransform({ scale(s, s, Offset.Zero) }) { parts.forEach { (p, c) -> drawPath(p, c) } }
    }
}

@Composable
private fun AppleMark(size: androidx.compose.ui.unit.Dp = 22.dp) {
    val path = remember {
        PathParser().parsePathString(
            "M12.152 6.896c-.948 0-2.415-1.078-3.96-1.04-2.04.027-3.91 1.183-4.961 3.014-2.117 3.675-.546 9.103 1.519 12.09 1.013 1.454 2.208 3.09 3.792 3.039 1.52-.065 2.09-.987 3.935-.987 1.831 0 2.35.987 3.96.948 1.637-.026 2.676-1.48 3.676-2.948 1.156-1.688 1.636-3.325 1.662-3.415-.039-.013-3.182-1.221-3.22-4.857-.026-3.04 2.48-4.494 2.597-4.559-1.429-2.09-3.623-2.324-4.39-2.376-2-.156-3.675 1.09-4.61 1.09zM15.53 3.83c.843-1.012 1.4-2.427 1.245-3.83-1.207.052-2.662.805-3.532 1.818-.78.896-1.454 2.338-1.273 3.714 1.338.104 2.715-.688 3.559-1.701"
        ).toPath()
    }
    Canvas(Modifier.size(size)) {
        val s = this.size.minDimension / 24f
        withTransform({ scale(s, s, Offset.Zero) }) { drawPath(path, InkText) }
    }
}

private val PageBg = Brush.verticalGradient(listOf(Color(0xFF1A1B1C), Color(0xFF121213)))
private val SheetBg = Color(0xFF1E1F20)
private val LightBtn = Color(0xFFEAEBEB)
private val DarkBtn = Color(0xFF2B2C2D)
private val SheetShape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
private val ButtonShape = RoundedCornerShape(12.dp)

/** Pages inside the bottom sheet. The order is used to decide which way a transition slides. */
private enum class SheetPage { PROVIDERS, EMAIL, LOGIN, CREATE, VERIFY }

/**
 * Full-width sheet button like the reference: light buttons carry a brand icon on the left, dark ones are text only.
 * The label colour is fixed per style, so it can never fade out while loading or disabled.
 */
@Composable
private fun SheetButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    light: Boolean = true,
    enabled: Boolean = true,
    loading: Boolean = false,
    leading: (@Composable () -> Unit)? = null
) {
    val labelColor = if (light) InkText else XWhite
    Box(
        modifier = modifier.fillMaxWidth().height(54.dp)
            .xClickable(enabled = enabled && !loading, onClick = onClick)
            .clip(ButtonShape).background(if (light) LightBtn else DarkBtn, ButtonShape),
        contentAlignment = Alignment.Center
    ) {
        if (leading != null && !loading) Box(Modifier.align(Alignment.CenterStart).padding(start = 18.dp)) { leading() }
        if (loading) CircularProgressIndicator(color = labelColor, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
        else Text(text, color = labelColor, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun AuthField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    onDone: () -> Unit = {},
    password: Boolean = false,
    visible: Boolean = false,
    onToggle: () -> Unit = {},
    enabled: Boolean = true
) {
    val focus = LocalFocusManager.current
    Row(
        modifier.fillMaxWidth().height(54.dp).clip(ButtonShape).background(DarkBtn, ButtonShape).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Muted, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Text(placeholder, color = Faint, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            BasicTextField(
                value = value, onValueChange = onChange, enabled = enabled, singleLine = true,
                textStyle = TextStyle(color = XWhite, fontSize = 15.sp, fontWeight = FontWeight.Medium),
                cursorBrush = SolidColor(XWhite),
                visualTransformation = if (password && !visible) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboardType, imeAction = imeAction),
                keyboardActions = KeyboardActions(onNext = { focus.moveFocus(androidx.compose.ui.focus.FocusDirection.Down) }, onDone = { focus.clearFocus(); onDone() }),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (password) Icon(
            if (visible) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
            if (visible) "Hide password" else "Show password", tint = Muted,
            modifier = Modifier.size(34.dp).clip(CircleShape).clickable(onClick = onToggle).padding(6.dp)
        )
    }
}

@Composable
private fun Message(state: AuthUiState) {
    val err = state.errorMessage
    val info = state.infoMessage
    if (err != null) Text(err, color = Color(0xFFFF8A94), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    else if (info != null) Text(info, color = Muted, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun BackHeader(title: String, onBack: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(40.dp)) {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back", tint = XWhite,
            modifier = Modifier.align(Alignment.CenterStart).size(40.dp).clip(CircleShape).clickable(onClick = onBack).padding(6.dp))
        Text(title, color = XWhite, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.Center))
    }
}

@Composable
private fun TextLink(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Text(text, color = Muted, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(enabled = enabled, onClick = onClick).padding(vertical = 10.dp))
}

@Composable
private fun TermsText() {
    val text = buildAnnotatedString {
        append("By continuing, you agree to X Studio's ")
        withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) { append("Terms of Service") }
        append(" and ")
        withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) { append("Privacy Policy") }
        append(".")
    }
    Text(text, color = Faint, fontSize = 13.sp, lineHeight = 18.sp, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp, start = 8.dp, end = 8.dp))
}

/** Pop-up for the three sign-in methods that are not switched on yet (Google, Apple, SSO). */
@Composable
private fun UnavailableDialog(what: String, onDismiss: () -> Unit, onUseEmail: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }
        AnimatedVisibility(
            visible = shown,
            enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.86f, animationSpec = spring(dampingRatio = 0.7f, stiffness = 420f))
        ) {
            val shape = RoundedCornerShape(28.dp)
            Column(
                Modifier.fillMaxWidth().clip(shape).background(SheetBg, shape).border(1.dp, Color(0x1FFFFFFF), shape).padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(Modifier.size(60.dp).clip(CircleShape).background(DarkBtn), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Lock, null, tint = XOrange, modifier = Modifier.size(28.dp))
                }
                Text("This log-in feature is unavailable", color = XWhite, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                Text("$what log-in isn't available yet. Please continue with Email for now.", color = Muted, fontSize = 15.sp, lineHeight = 21.sp, textAlign = TextAlign.Center)
                SheetButton("Continue with Email", onUseEmail, light = true, modifier = Modifier.padding(top = 6.dp))
                Text("OK", color = XWhite, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.xClickable(onClick = onDismiss).padding(horizontal = 24.dp, vertical = 8.dp))
            }
        }
    }
}

@Composable
fun AuthScreen(viewModel: AuthViewModel) {
    val state by viewModel.uiState.collectAsState()
    var username by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    var otp by rememberSaveable { mutableStateOf("") }
    var visible by rememberSaveable { mutableStateOf(false) }
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    var showEmail by rememberSaveable { mutableStateOf(false) }
    var unavailable by remember { mutableStateOf<String?>(null) }

    // The sheet is open when the person tapped Continue, or whenever the flow is past the first step
    // (for example after signing out, which lands on Log In).
    val sheetVisible = sheetOpen || state.step != AuthStep.START
    val sheetTransition = remember { MutableTransitionState(false) }
    sheetTransition.targetState = sheetVisible

    BackHandler(enabled = sheetVisible && state.configError == null) {
        when {
            state.step == AuthStep.VERIFY_OTP -> viewModel.setStep(state.otpReturnStep)
            state.step != AuthStep.START -> { sheetOpen = true; viewModel.setStep(AuthStep.START) }
            showEmail -> showEmail = false
            else -> sheetOpen = false
        }
    }

    if (state.configError != null) {
        val cardShape = RoundedCornerShape(26.dp)
        Column(Modifier.fillMaxSize().background(PageBg).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Column(Modifier.fillMaxWidth().background(SheetBg, cardShape).border(1.dp, XGlassBorder, cardShape).padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Configuration error", color = XWhite, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(state.configError.orEmpty(), color = XWhite, fontSize = 13.sp)
                SheetButton("Retry", viewModel::retryInitialization, loading = state.isLoading)
            }
        }
        return
    }

    val page = when (state.step) {
        AuthStep.START -> if (showEmail) SheetPage.EMAIL else SheetPage.PROVIDERS
        AuthStep.LOGIN -> SheetPage.LOGIN
        AuthStep.CREATE -> SheetPage.CREATE
        AuthStep.VERIFY_OTP -> SheetPage.VERIFY
    }

    Box(Modifier.fillMaxSize().background(PageBg)) {
        // ---- onboarding page: logo, tagline, showcase carousel, Continue
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(20.dp))
            Row(Modifier.xAppear(0), verticalAlignment = Alignment.CenterVertically) {
                XLogoMark(size = 40.dp)
                Spacer(Modifier.width(10.dp))
                Text("Studio", color = XWhite, fontSize = 34.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.5).sp)
            }
            Spacer(Modifier.height(30.dp))
            Text("Create anything", color = XWhite, fontSize = 38.sp, fontWeight = FontWeight.Light, letterSpacing = (-1).sp, modifier = Modifier.xAppear(140))
            ShowcaseCarousel(Modifier.weight(1f).fillMaxWidth().padding(vertical = 26.dp).xAppear(260))
            SheetButton("Continue", { sheetOpen = true }, light = true, modifier = Modifier.padding(horizontal = 16.dp).xAppear(400))
        }

        // ---- dimmed backdrop (tap to close while still on the first step)
        AnimatedVisibility(visibleState = sheetTransition, enter = fadeIn(tween(260)), exit = fadeOut(tween(220))) {
            Box(
                Modifier.fillMaxSize().background(Color(0x99000000)).clickable(
                    interactionSource = remember { MutableInteractionSource() }, indication = null
                ) {
                    if (state.step == AuthStep.START) { sheetOpen = false; showEmail = false; viewModel.clearMessages() }
                }
            )
        }

        // ---- bottom sheet with the four sign-in options and the email flow
        AnimatedVisibility(
            visibleState = sheetTransition,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(440, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(240)),
            exit = slideOutVertically(tween(320, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(240))
        ) {
            Column(
                Modifier.fillMaxWidth().clip(SheetShape).background(SheetBg, SheetShape)
                    .navigationBarsPadding().imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 14.dp, end = 14.dp, top = 20.dp, bottom = 12.dp)
            ) {
                AnimatedContent(
                    targetState = page,
                    transitionSpec = {
                        val forward = targetState.ordinal >= initialState.ordinal
                        (fadeIn(tween(280, delayMillis = 60)) + slideInHorizontally(tween(320)) { if (forward) it / 9 else -it / 9 }) togetherWith
                            (fadeOut(tween(140)) + slideOutHorizontally(tween(260)) { if (forward) -it / 9 else it / 9 })
                    },
                    label = "sheetPage"
                ) { current ->
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        when (current) {
                            SheetPage.PROVIDERS -> {
                                SheetButton("Continue with Google", { unavailable = "Google" }, light = true, leading = { GoogleG() })
                                SheetButton("Continue with Apple", { unavailable = "Apple" }, light = true, leading = { AppleMark() })
                                SheetButton("Continue with SSO", { unavailable = "SSO" }, light = false)
                                SheetButton("Continue with Email", { viewModel.clearMessages(); showEmail = true }, light = false)
                                Message(state)
                                TermsText()
                            }
                            SheetPage.EMAIL -> {
                                BackHeader("Continue with Email") { showEmail = false; viewModel.clearMessages() }
                                AuthField(email, { email = it; viewModel.clearMessages() }, "Enter your email", Icons.Outlined.MailOutline,
                                    keyboardType = KeyboardType.Email, imeAction = ImeAction.Done, onDone = { viewModel.continueWithEmail(email) })
                                SheetButton("Continue", { viewModel.continueWithEmail(email) }, light = true)
                                Message(state)
                                TextLink("Already have an account? Log in") { viewModel.setStep(AuthStep.LOGIN) }
                                TermsText()
                            }
                            SheetPage.LOGIN -> {
                                BackHeader("Log In") { sheetOpen = true; viewModel.setStep(AuthStep.START) }
                                AuthField(email, { email = it; viewModel.clearMessages() }, "Email", Icons.Outlined.MailOutline, keyboardType = KeyboardType.Email, enabled = !state.isLoading)
                                AuthField(password, { password = it; viewModel.clearMessages() }, "Password", Icons.Outlined.VpnKey, password = true, visible = visible, onToggle = { visible = !visible },
                                    imeAction = ImeAction.Done, onDone = { viewModel.signIn(email, password) }, enabled = !state.isLoading)
                                SheetButton("Log In", { viewModel.signIn(email, password) }, light = true, loading = state.isLoading)
                                Message(state)
                                TextLink("New here? Create an account") { sheetOpen = true; showEmail = true; viewModel.setStep(AuthStep.START) }
                            }
                            SheetPage.CREATE -> {
                                BackHeader("Create account") { sheetOpen = true; viewModel.setStep(AuthStep.START) }
                                Text(state.pendingEmail, color = Muted, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                                AuthField(username, { username = it; viewModel.clearMessages() }, "Username", Icons.Outlined.Person, enabled = !state.isLoading)
                                AuthField(password, { password = it; viewModel.clearMessages() }, "Password (8+ characters)", Icons.Outlined.VpnKey, password = true, visible = visible, onToggle = { visible = !visible }, enabled = !state.isLoading)
                                AuthField(confirm, { confirm = it; viewModel.clearMessages() }, "Confirm password", Icons.Outlined.VpnKey, password = true, visible = visible, onToggle = { visible = !visible },
                                    imeAction = ImeAction.Done, onDone = { viewModel.signUp(username, state.pendingEmail, password, confirm) }, enabled = !state.isLoading)
                                SheetButton("Create account", { viewModel.signUp(username, state.pendingEmail, password, confirm) }, light = true, loading = state.isLoading)
                                Message(state)
                                TextLink("Already have an account? Log in") { viewModel.setStep(AuthStep.LOGIN) }
                            }
                            SheetPage.VERIFY -> {
                                BackHeader("Check your email") { viewModel.setStep(state.otpReturnStep) }
                                Message(state)
                                AuthField(otp, { v -> otp = v.filter { it.isDigit() }.take(6); viewModel.clearMessages() }, "6-digit code", Icons.Outlined.VpnKey,
                                    keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done, onDone = { viewModel.verifySixDigitOtp(state.pendingEmail, otp) }, enabled = !state.isLoading)
                                SheetButton("Verify and continue", { viewModel.verifySixDigitOtp(state.pendingEmail, otp) }, light = true, loading = state.isLoading)
                                TextLink("Send a new code", enabled = !state.isLoading) { viewModel.resendCode(state.pendingEmail) }
                            }
                        }
                    }
                }
            }
        }
    }

    // Google, Apple and SSO are not enabled yet: they only open this pop-up. Email is the one working method.
    unavailable?.let { what ->
        UnavailableDialog(
            what = what,
            onDismiss = { unavailable = null },
            onUseEmail = { unavailable = null; sheetOpen = true; showEmail = true; viewModel.clearMessages() }
        )
    }
}
