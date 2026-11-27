package com.xstudio.app.push

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

class XPushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        PushRegistrar.init(applicationContext)
        PushRegistrar.onNewToken(token)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        // Data-only messages always arrive here: app open, in the background, or closed.
        PushNotifier.show(applicationContext, message.data)
    }
}
