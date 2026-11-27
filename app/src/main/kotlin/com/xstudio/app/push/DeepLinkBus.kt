package com.xstudio.app.push

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Carries "open this screen" requests from a tapped notification to the UI, and "something new arrived"
 * pings from the push service to screens that want to refresh.
 *
 * Routes: chat:<conversationId>, post:<postId>, profile:<username>, activity, messages, announcements.
 */
object DeepLinkBus {
    const val EXTRA_ROUTE = "xs_route"
    const val EXTRA_URL = "xs_url"

    val route = MutableStateFlow<String?>(null)
    val refresh = MutableSharedFlow<Unit>(extraBufferCapacity = 8)

    /** Conversation currently on screen, so its own messages do not also pop a system notification. */
    @Volatile
    var activeChat: String? = null
}
