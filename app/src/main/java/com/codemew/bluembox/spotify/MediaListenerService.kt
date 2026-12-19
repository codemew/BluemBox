package com.codemew.bluembox.spotify

import android.service.notification.NotificationListenerService

/**
 * Exists only so the user can grant "notification access", which is what Android requires
 * before an app may see and control other apps' media sessions (Spotify's now-playing + transport).
 * We never read notification content.
 */
class MediaListenerService : NotificationListenerService()
