package com.slte.sview;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

public class SViewNotificationService extends NotificationListenerService {
    private static volatile SViewNotificationService sInstance;
    private static volatile Runnable sListener;

    public static SViewNotificationService getInstance() {
        return sInstance;
    }

    public static void setUpdateListener(Runnable listener) {
        sListener = listener;
    }

    @Override
    public void onListenerConnected() {
        sInstance = this;
        notifyListener();
    }

    @Override
    public void onListenerDisconnected() {
        sInstance = null;
        notifyListener();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        notifyListener();
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        notifyListener();
    }

    public StatusBarNotification[] safeGetActiveNotifications() {
        try {
            StatusBarNotification[] list = getActiveNotifications();
            return list != null ? list : new StatusBarNotification[0];
        } catch (Throwable t) {
            return new StatusBarNotification[0];
        }
    }

    private void notifyListener() {
        Runnable l = sListener;
        if (l != null) {
            l.run();
        }
    }
}
