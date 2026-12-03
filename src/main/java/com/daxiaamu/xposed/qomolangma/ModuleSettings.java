package com.daxiaamu.xposed.qomolangma;

import android.app.Application;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

public final class ModuleSettings extends Application implements XposedServiceHelper.OnServiceListener {
    static final String FILE = "bottom_tabs";
    static final String HIDE_DRAMA = "hide_drama";
    static final String HIDE_VIP = "hide_vip";

    interface Observer {
        void onSettingsChanged(SharedPreferences preferences);
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private XposedService activeService;
    private Observer observer;

    @Override
    public void onCreate() {
        super.onCreate();
        XposedServiceHelper.registerListener(this);
    }

    void observe(Observer next) {
        observer = next;
        notifyObserver();
    }

    @Override
    public void onServiceBind(XposedService service) {
        main.post(() -> {
            activeService = service;
            notifyObserver();
        });
    }

    @Override
    public void onServiceDied(XposedService service) {
        main.post(() -> {
            if (activeService == service) {
                activeService = null;
                notifyObserver();
            }
        });
    }

    private void notifyObserver() {
        if (observer == null) {
            return;
        }
        SharedPreferences preferences = null;
        if (activeService != null) {
            try {
                preferences = activeService.getRemotePreferences(FILE);
            } catch (RuntimeException ignored) {
                // Keep controls disabled until the framework service is available.
            }
        }
        observer.onSettingsChanged(preferences);
    }
}
