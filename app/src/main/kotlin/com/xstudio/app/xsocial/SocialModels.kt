package com.xstudio.app.xsocial

import com.xstudio.app.data.model.SocialAuthor
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Extra shapes returned by the existing 001_x_social.sql functions (see website src/social/db.ts). */
@Serializable
data class TrayItem(
    val author: SocialAuthor = SocialAuthor(),
    val count: Int = 0,
    val unseen: Boolean = false,
    @SerialName("latest_at") val latestAt: String = "",
    @SerialName("is_me") val isMe: Boolean = false
)

@Serializable
data class StoryItem(
    val id: String = "",
    val kind: String = "image",
    val path: String? = null,
    val thumb: String? = null,
    val caption: String = "",
    val bg: Int = 0,
    val w: Int? = null,
    val h: Int? = null,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("expires_at") val expiresAt: String = "",
    val seen: Boolean = false,
    val views: Int? = null
)

@Serializable
data class StoryViewerRow(
    val user: SocialAuthor = SocialAuthor(),
    @SerialName("viewed_at") val viewedAt: String = ""
)

@Serializable
data class NotifData(val message: String? = null, val reason: String? = null)

@Serializable
data class Notif(
    val id: String = "",
    val type: String = "",
    val actor: SocialAuthor? = null,
    @SerialName("post_id") val postId: String? = null,
    @SerialName("comment_id") val commentId: String? = null,
    @SerialName("conversation_id") val conversationId: String? = null,
    val data: NotifData = NotifData(),
    val read: Boolean = false,
    @SerialName("created_at") val createdAt: String = ""
)

/** Used for follow requests, followers/following lists and blocked accounts. */
@Serializable
data class UserWithTime(
    val user: SocialAuthor = SocialAuthor(),
    @SerialName("created_at") val createdAt: String = ""
)

@Serializable
data class ProfileView(
    val author: SocialAuthor = SocialAuthor(),
    val bio: String = "",
    @SerialName("created_at") val createdAt: String = "",
    val posts: Int = 0,
    val followers: Int = 0,
    val following: Int = 0,
    @SerialName("can_view") val canView: Boolean = false,
    @SerialName("is_me") val isMe: Boolean = false,
    @SerialName("follow_status") val followStatus: String? = null,
    @SerialName("follows_me") val followsMe: Boolean = false,
    @SerialName("blocked_by_me") val blockedByMe: Boolean = false,
    @SerialName("dm_policy") val dmPolicy: String = "everyone",
    val unavailable: Boolean = false
)

@Serializable
data class ConvInfo(
    val id: String = "",
    val status: String = "accepted",
    val other: SocialAuthor = SocialAuthor(),
    @SerialName("other_status") val otherStatus: String = "accepted",
    @SerialName("other_last_read_at") val otherLastReadAt: String = "",
    val blocked: Boolean = false,
    @SerialName("can_send") val canSend: Boolean = false
)

/** Local-only flags for the chat list (optimistic sends). */
data class ChatMsg(
    val msg: com.xstudio.app.data.model.DirectMessage,
    val pending: Boolean = false,
    val failed: Boolean = false
)

sealed interface XRoute {
    data object Feed : XRoute
    data object Explore : XRoute
    data object New : XRoute
    data object Activity : XRoute
    data object Messages : XRoute
    data object Me : XRoute
    data object Saved : XRoute
    data object Settings : XRoute
    data object StoryNew : XRoute
    data class Chat(val id: String) : XRoute
    data class Profile(val username: String) : XRoute
    data class Post(val id: String, val recordView: Boolean = false) : XRoute
}
