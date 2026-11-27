-keepattributes *Annotation*,InnerClasses,EnclosingMethod,Signature
-keep class com.xstudio.app.data.model.** { *; }
-dontwarn io.ktor.**
# X Social response models (kotlinx.serialization) live outside data.model
-keep class com.xstudio.app.xsocial.TrayItem { *; }
-keep class com.xstudio.app.xsocial.StoryItem { *; }
-keep class com.xstudio.app.xsocial.StoryViewerRow { *; }
-keep class com.xstudio.app.xsocial.Notif { *; }
-keep class com.xstudio.app.xsocial.NotifData { *; }
-keep class com.xstudio.app.xsocial.UserWithTime { *; }
-keep class com.xstudio.app.xsocial.ProfileView { *; }
-keep class com.xstudio.app.xsocial.ConvInfo { *; }
-keep class com.xstudio.app.xsocial.**$$serializer { *; }
-dontwarn okhttp3.internal.platform.**
# Announcements / app-update payloads (kotlinx.serialization)
-keep class com.xstudio.app.announcements.** { *; }
-keep class com.xstudio.app.announcements.**$$serializer { *; }
# Classes referenced by ktor / okhttp / supabase-kt that do not exist on Android
-dontwarn java.lang.management.**
-dontwarn org.slf4j.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn javax.annotation.**
-dontwarn com.google.errorprone.annotations.**
# Push: the FCM service is instantiated by the system from the manifest
-keep class com.xstudio.app.push.XPushService { *; }
# Ask X, Downloads, and X Motion serialization models (kotlinx.serialization)
-keep class com.xstudio.app.chatbot.** { *; }
-keep class com.xstudio.app.chatbot.**$$serializer { *; }
-keep class com.xstudio.app.downloads.** { *; }
-keep class com.xstudio.app.downloads.**$$serializer { *; }
-keep class com.xstudio.app.xmotion.model.** { *; }
-keep class com.xstudio.app.xmotion.model.**$$serializer { *; }
