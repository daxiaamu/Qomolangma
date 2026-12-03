package com.daxiaamu.xposed.qomolangma;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.XposedInterface.Hooker;
import io.github.libxposed.api.XposedInterface.Invoker;
import io.github.libxposed.api.XposedModule;

public final class PopupControl extends XposedModule {
    private static final String PACKAGE = "com.ximalaya.ting.android";
    private static final String APP = PACKAGE + ".";
    private static final String MAIN = "host.activity.MainActivity";
    private static final String HOME = "main.fragment.find.HomePageFragment";
    private static final String PRIVACY = "host.activity.PrivacyHintActivity";
    private static final String TAG = "XmPopupControl";
    private static final long BUILD = 10819L;
    private static final String LISTEN_TASK_MESSAGES = "host.manager.freeListen.f";
    private static final Set<String> AD_APK_DOWNLOAD_SERVICES = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList(
                    "com.qq.e.comm.DownloadService",
                    "com.tencent.ams.comm.DownloadService",
                    "com.kwad.sdk.api.proxy.app.DownloadService",
                    "com.bytedance.sdk.openadsdk.downloadnew.ApiDownloadHandlerService",
                    "com.ss.android.socialbase.downloader.downloader.CSJDownloadService",
                    "com.ss.android.socialbase.downloader.downloader.CSJIndependentProcessDownloadService")));

    private final Set<String> loggedStartupSkips = ConcurrentHashMap.newKeySet();

    private final Set<View> adjustedTabs = Collections.newSetFromMap(new WeakHashMap<>());
    private String processName;
    private boolean installed;

    @Override
    public void onModuleLoaded(ModuleLoadedParam loaded) {
        processName = loaded.getProcessName();
    }

    @Override
    public void onPackageReady(PackageReadyParam ready) {
        if (!PACKAGE.equals(ready.getPackageName()) || !PACKAGE.equals(processName)) {
            return;
        }
        try {
            Method attach = Application.class.getDeclaredMethod("attach", Context.class);
            hook(attach).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object result = chain.proceed();
                Context context = (Context) chain.getArg(0);
                if (!installed && PACKAGE.equals(context.getPackageName())) {
                    PackageInfo target = context.getPackageManager().getPackageInfo(PACKAGE, 0);
                    installed = true;
                    if (target.getLongVersionCode() == BUILD) {
                        installHooks(context.getClassLoader());
                    } else {
                        installCompatibilityHooks(context, target);
                    }
                }
                return result;
            });
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            Log.e(TAG, "Could not initialize module", ex);
        }
    }

    private void installCompatibilityHooks(Context context, PackageInfo target) {
        try {
            Map<CompatibilityHooks.Rule, Method> methods = CompatibilityHooks.resolve(context,
                    target, getModuleApplicationInfo());
            for (Map.Entry<CompatibilityHooks.Rule, Method> entry : methods.entrySet()) {
                CompatibilityHooks.Rule rule = entry.getKey();
                Method matched = entry.getValue();
                boolean splash = rule == CompatibilityHooks.Rule.COLD_SPLASH
                        || rule == CompatibilityHooks.Rule.FOREGROUND_SPLASH;
                Object value = splash ? true : null;
                Hooker handler = rule == CompatibilityHooks.Rule.LISTEN_REWARD_PAYLOAD
                        ? RewardReminderMessage.FILTER_PAYLOAD : chain -> value;
                hook(matched).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(handler);
                if (splash) {
                    String lifecycle = rule == CompatibilityHooks.Rule.COLD_SPLASH
                            ? "onCreate" : "onActivityResumed";
                    Class<?> argument = rule == CompatibilityHooks.Rule.COLD_SPLASH
                            ? Bundle.class : Activity.class;
                    prepareCaller(context.getClassLoader(),
                            matched.getDeclaringClass().getName().substring(APP.length()),
                            lifecycle, argument);
                }
                Log.i(TAG, "DexKit matched " + rule + " in " + matched.getDeclaringClass().getName());
            }
            Log.i(TAG, "DexKit compatibility for build " + target.getLongVersionCode()
                    + ": " + methods.size() + " hooks");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            Log.w(TAG, "Could not resolve compatibility hooks", ex);
        }
    }

    private void installHooks(ClassLoader loader) {
        removeStartupWaits(loader);
        disableRecommendationPush(loader);
        skipAdvertisingPreloads(loader);
        blockAdApkDownloadServices();
        replace(loader, "host.manager.downloadapk.DownloadServiceManage", "b", null,
                "Ad APK downloader startup", Context.class);
        installConsentHook(loader);
        disableHomeRewardEntry(loader);
        removeHomeCampaignTabs(loader);
        disableHomeFeedPromotions(loader);
        disablePlaybackPromotions(loader);
        disableListenPointsReminders(loader);
        disableListenRewardBanners(loader);
        disableMinePromotions(loader);
        configureBottomTabs(loader);

        replace(loader, PRIVACY, "g", false, "Initial sign-in suggestion");
        replace(loader, MAIN, "canSkipSplashAd", true, "Cold-start splash");
        replace(loader, "host.manager.ad.bv", "b", true, "Foreground splash", Activity.class);
        replace(loader, "host.manager.ad.bv", "d", null, "foreground splash rules refresh");
        replace(loader, "host.manager.ad.videoad.l", "b", null, "reward video settings prefetch");
        replace(loader, "host.manager.ad.br", "a", null, "startup ad reporting configuration");
        replace(loader, "main.fragment.find.a", "a", null, "Free-listen welfare envelope",
                APP + "host.fragment.BaseFragment2");

        replace(loader, "host.manager.cf", "a", null, "New-user offer", Context.class);
        replace(loader, "host.manager.cf", "a", null, "New-user offer configuration",
                APP + "host.model.setting.InterestCardSwitchInfo$PopInfo");
        replace(loader, "main.fragment.find.dialog.a", "a", null, "Home SVIP offer",
                APP + "main.fragment.find.child.staggered.RecommendFragmentStaggered");

        replace(loader, "host.push.NotificationPermissionOpenManager", "a", null,
                "In-app notification permission suggestion", APP + MAIN);
        replace(loader, "host.push.NotificationPermissionOpenManager", "b", null,
                "Home notification permission suggestion", APP + MAIN);

        int[] vipPromotionTemplates = {10501201, 10502003, 10502004, 10503001, 10508001};
        for (int template : vipPromotionTemplates) {
            replace(loader, "main.dialog.commercial.CommercialFrequencyControlDialog_" + template,
                    "canShow", false, "Automatic VIP offer " + template);
        }
        hookTarget(loader, MAIN, "gotoInterestCardByNative", chain -> {
            Log.i(TAG, "Skipped initial personalization questionnaire");
            Object activity = chain.getThisObject();
            method(loader, MAIN, "onCustomPageDismissed").invoke(activity);
            method(loader, MAIN, "tryToShowChildProtectDialog").invoke(activity);
            return null;
        }, APP + "host.model.setting.InterestCardSwitchInfo");

        replace(loader, "main.mine.fragment.MineFragmentV9", "R", null,
                "My Page satisfaction survey", APP + "main.mine.fragment.MineFragmentV9");
        replace(loader, "host.manager.appcomment.a", "d", null, "App-rating prompt");
        replace(loader, "main.mine.c.f", "a", null, "Favorites-tab rename tip",
                View.class, Activity.class);

        hookTarget(loader, MAIN, "showSubscribeGuideDialog", chain -> {
            Log.i(TAG, "Skipped automatic subscription suggestion");
            method(loader, MAIN, "showOtherDialogs").invoke(chain.getThisObject());
            return null;
        });
        String recall = "host.model.newuser.RecallUserManager";
        String callbackType = APP + recall + "$OnCheckCallBack";
        hookTarget(loader, recall, "checkNeedShowRecallDlg", chain -> {
            Log.i(TAG, "Skipped returning-user offer");
            Object callback = chain.getArg(0);
            if (callback != null) {
                method(loader, recall + "$OnCheckCallBack", "onCheckCallBack",
                        boolean.class).invoke(callback, false);
            }
            return null;
        }, callbackType);

        prepareCaller(loader, MAIN, "onCreate", Bundle.class);
        prepareCaller(loader, PRIVACY, "startMainActivity");
        prepareCaller(loader, "host.manager.a.e", "a",
                APP + "host.activity.base.BaseFragmentActivity2", APP + "framework.a.a");
        Log.i(TAG, "Installed for app build " + BUILD);
    }

    private void disableRecommendationPush(ClassLoader loader) {
        String settings = "main.fragment.myspace.other.setting.PushSettingFragment";
        String model = "host.model.setting.PushSettingModel";
        String callback = APP + "opensdk.datatrasfer.d";
        String preferences = "opensdk.util.v";
        String pending = "need_sync_push_setting";
        String recommend = "exclusivePush";
        String hotNews = "pushHotNews";
        try {
            Method getPreferences = method(loader, preferences, "b", Context.class);
            Method read = method(loader, preferences, "c", String.class, boolean.class);
            Method write = method(loader, "opensdk.util.b", "a", String.class, boolean.class);
            Method fetchSettings = method(loader, settings, "a", boolean.class, callback);
            Method cacheSettings = method(loader, settings, "b", APP + model);
            Method syncSettings = method(loader, settings, "a", Context.class);
            Method getStatus = method(loader, model, "getRet");
            Method recommendsEnabled = method(loader, model, "isExclusiveRecommend");
            Method hotNewsEnabled = method(loader, model, "isHotNews");
            Method setRecommendations = method(loader, model, "setExclusiveRecommend", boolean.class);
            Method setHotNews = method(loader, model, "setHotNews", boolean.class);
            Class<?> callbackType = Class.forName(callback, false, loader);
            AtomicBoolean requested = new AtomicBoolean();

            hookTarget(loader, settings, "a", chain -> {
                Context context = (Context) chain.getArg(0);
                if (context == null) {
                    return chain.proceed();
                }
                Context app = context.getApplicationContext();
                if (app == null) {
                    return chain.proceed();
                }
                Object prefs = getPreferences.invoke(null, app);
                if (!(Boolean) read.invoke(prefs, recommend, true)
                        && !(Boolean) read.invoke(prefs, hotNews, true)) {
                    return chain.proceed();
                }
                if ((Boolean) read.invoke(prefs, pending, false)) {
                    write.invoke(prefs, recommend, false);
                    write.invoke(prefs, hotNews, false);
                } else if (requested.compareAndSet(false, true)) {
                    // Load the current server settings before using the app's full-settings update.
                    Object listener = Proxy.newProxyInstance(loader, new Class<?>[] {callbackType},
                            (proxy, called, args) -> {
                                if (called.getDeclaringClass() == Object.class) {
                                    switch (called.getName()) {
                                        case "equals": return proxy == args[0];
                                        case "hashCode": return System.identityHashCode(proxy);
                                        default: return "RecommendationPushCallback";
                                    }
                                }
                                if ("onError".equals(called.getName())) {
                                    Log.w(TAG, "Could not read current push notification settings");
                                    return null;
                                }
                                if (!"onSuccess".equals(called.getName()) || args == null || args[0] == null) {
                                    return null;
                                }
                                try {
                                    Object response = args[0];
                                    if ((Integer) getStatus.invoke(response) != 0) {
                                        Log.w(TAG, "Push notification settings could not be loaded");
                                        return null;
                                    }
                                    boolean serverEnabled = (Boolean) recommendsEnabled.invoke(response)
                                            || (Boolean) hotNewsEnabled.invoke(response);
                                    boolean localPending = (Boolean) read.invoke(prefs, pending, false);
                                    if (!localPending) {
                                        setRecommendations.invoke(response, false);
                                        setHotNews.invoke(response, false);
                                        cacheSettings.invoke(null, response);
                                    } else {
                                        write.invoke(prefs, recommend, false);
                                        write.invoke(prefs, hotNews, false);
                                    }
                                    if (serverEnabled || localPending) {
                                        write.invoke(prefs, pending, true);
                                        syncSettings.invoke(null, app);
                                        Log.i(TAG, "Requested native sync for recommendation notifications");
                                    }
                                } catch (ReflectiveOperationException | RuntimeException ex) {
                                    Log.w(TAG, "Could not apply recommendation push settings", ex);
                                }
                                return null;
                            });
                    fetchSettings.invoke(null, false, listener);
                }
                return chain.proceed();
            }, Context.class);

            hookTarget(loader, settings, "initUi", chain -> {
                Object result = chain.proceed();
                Object fragment = chain.getThisObject();
                View recommendationRow = viewField(fragment, "m");
                View hotNewsRow = viewField(fragment, "n");
                if (recommendationRow != null) {
                    recommendationRow.setVisibility(View.GONE);
                }
                if (hotNewsRow != null) {
                    hotNewsRow.setVisibility(View.GONE);
                }
                return result;
            }, Bundle.class);

            hookTarget(loader, settings + "$3", "a", chain -> {
                Object result = chain.proceed();
                Log.i(TAG, "App acknowledged push settings sync");
                return result;
            }, org.json.JSONObject.class);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            Log.e(TAG, "Could not configure recommendation push settings", ex);
        }
    }

    private void removeStartupWaits(ClassLoader loader) {
        String playBarInit = APP + "host.activity.-$$Lambda$MainActivity$EZ6DUM5FC5WGjDfL84HXMXJaa-M";
        hookTarget(loader, "host.manager.p.a", "a", chain -> {
            Runnable task = (Runnable) chain.getArg(0);
            long delayMillis = (Long) chain.getArg(1);
            if (delayMillis == 1500 && task != null && playBarInit.equals(task.getClass().getName())) {
                Log.i(TAG, "Removed 1500 ms first-launch play bar delay");
                return chain.proceed(new Object[] {task, 0L});
            }
            return chain.proceed();
        }, Runnable.class, long.class);

        String memberSplash = "host.manager.membersplash.e";
        replace(loader, memberSplash, "a", null, "membership splash preparation", Activity.class);
        hookTarget(loader, memberSplash, "e", chain -> {
            Activity activity = (Activity) chain.getArg(0);
            if (activity != null && (APP + MAIN).equals(activity.getClass().getName())) {
                return false;
            }
            return chain.proceed();
        }, Activity.class);
    }

    private void skipAdvertisingPreloads(ClassLoader loader) {
        String sdkInit = "adsdk.bridge.util.sdkinit.";
        hookTarget(loader, sdkInit + "BaseSDKInitHelper", "preloadSDKAsync", chain -> {
            String helper = chain.getThisObject().getClass().getSimpleName();
            if (loggedStartupSkips.add("preload:" + helper)) {
                Log.i(TAG, "Skipped ad SDK prewarm: " + helper);
            }
            return null;
        }, Context.class, APP + "adsdk.external.mediation.IInitParams");
        replace(loader, sdkInit + "TMESDKInitHelper", "preInitSDK", null,
                "legacy TME ad SDK prewarm", Context.class, APP + "adsdk.external.mediation.ITMEInitParams");
        replace(loader, "adsdk.AdSDK", "preLoadAsyncConfig", null,
                "splash ad configuration prefetch", Activity.class);
        replace(loader, "adsdk.AdSDK", "preloadSplashAd", null,
                "splash ad prefetch", Activity.class, APP + "adsdk.external.XmSplashAdParams");
        replace(loader, "adsdk.download.manager.XmAdApkPageInfoManager", "checkIsInstall", null,
                "ad APK installation scan");
        replace(loader, "adsdk.download.install.XmAdOtherInstallManager", "initOpenAPPInstallList",
                null, "ad APK installation tracking preload");
        replace(loader, "host.manager.rn.WelfareHomePreloadManager", "a", null,
                "automatic welfare page preload");
        skipFeedAdPreload(loader);
    }

    private void skipFeedAdPreload(ClassLoader loader) {
        String feedPackage = "adsdk.aggregationsdk.feedad.";
        String helper = feedPackage + "RtbFeedAdSDKHelper";
        String callbackType = APP + helper + "$DeferredLoadCallback";
        try {
            Field wrapper = Class.forName(APP + helper, false, loader).getDeclaredField("mFeedWrapper");
            wrapper.setAccessible(true);
            Method isEmpty = method(loader, feedPackage + "FeedAd", "isNull");
            Method emptyAd = method(loader, feedPackage + "FeedAd", "emptyAd");
            Method dispatch = method(loader, helper, "dispatchDeferredResult",
                    callbackType, java.util.List.class);
            hookTarget(loader, helper, "preloadSDKAd", chain -> {
                Object owner = chain.getThisObject();
                Object ad = wrapper.get(owner);
                if (ad != null && !(Boolean) isEmpty.invoke(ad)) {
                    emptyAd.invoke(ad);
                    Object callback = chain.getArg(0);
                    if (callback != null) {
                        dispatch.invoke(owner, callback, (Object) null);
                    }
                    if (loggedStartupSkips.add("feed-ad-preload")) {
                        Log.i(TAG, "Skipped third-party feed ad preload");
                    }
                }
                return null;
            }, callbackType);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            Log.e(TAG, "Could not initialize the feed ad preloader filter", ex);
        }
    }

    private void blockAdApkDownloadServices() {
        try {
            Class<?> contextImpl = Class.forName("android.app.ContextImpl");
            for (Method method : contextImpl.getDeclaredMethods()) {
                boolean startsService = "startServiceCommon".equals(method.getName())
                        && method.getReturnType() == ComponentName.class;
                boolean bindsService = "bindServiceCommon".equals(method.getName())
                        && method.getReturnType() == boolean.class;
                if ((!startsService && !bindsService) || method.getParameterCount() == 0
                        || method.getParameterTypes()[0] != Intent.class) {
                    continue;
                }
                hook(method).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Intent intent = (Intent) chain.getArg(0);
                    ComponentName component = intent == null ? null : intent.getComponent();
                    if (component == null || !PACKAGE.equals(component.getPackageName())
                            || !AD_APK_DOWNLOAD_SERVICES.contains(component.getClassName())) {
                        return chain.proceed();
                    }
                    if (loggedStartupSkips.add(component.getClassName())) {
                        Log.i(TAG, "Blocked ad APK download service: " + component.getClassName());
                    }
                    return startsService ? null : false;
                });
            }
        } catch (ClassNotFoundException | RuntimeException | LinkageError ex) {
            Log.e(TAG, "Could not initialize the ad APK service filter", ex);
        }
    }

    private void configureBottomTabs(ClassLoader loader) {
        try {
            SharedPreferences preferences = getRemotePreferences(ModuleSettings.FILE);
            boolean hideDrama = preferences.getBoolean(ModuleSettings.HIDE_DRAMA, false);
            boolean hideVip = preferences.getBoolean(ModuleSettings.HIDE_VIP, false);
            Log.i(TAG, "Bottom tabs: hide drama=" + hideDrama + ", hide VIP=" + hideVip);
            if (!hideDrama && !hideVip) {
                return;
            }
            Hooker applyVisibility = chain -> {
                Object result = chain.proceed();
                Object activity = chain.getThisObject();
                if (hideDrama) {
                    hideBottomTab(activity, "mRbCategory", "mRbHomePage");
                }
                if (hideVip) {
                    hideBottomTab(activity, "mRbVip", "mRbMineAndListen");
                }
                return result;
            };
            hookTarget(loader, MAIN, "initUi", applyVisibility);
            hookTarget(loader, MAIN, "updateQuickListenTab", applyVisibility);
            hookTarget(loader, MAIN, "onResume", applyVisibility);
        } catch (RuntimeException | LinkageError ex) {
            Log.e(TAG, "Could not read the bottom-tab settings", ex);
        }
    }

    private void hideBottomTab(Object activity, String hiddenField, String neighborField)
            throws ReflectiveOperationException {
        View hidden = viewField(activity, hiddenField);
        View neighbor = viewField(activity, neighborField);
        if (hidden == null || hidden.getVisibility() == View.GONE) {
            return;
        }
        if (neighbor != null && hidden.getParent() == neighbor.getParent()
                && hidden.getLayoutParams() instanceof LinearLayout.LayoutParams
                && neighbor.getLayoutParams() instanceof LinearLayout.LayoutParams
                && !adjustedTabs.contains(neighbor)) {
            LinearLayout.LayoutParams hiddenSize =
                    (LinearLayout.LayoutParams) hidden.getLayoutParams();
            LinearLayout.LayoutParams neighborSize =
                    (LinearLayout.LayoutParams) neighbor.getLayoutParams();
            if (hiddenSize.width == 0 && neighborSize.width == 0 && hiddenSize.weight > 0f) {
                neighborSize.weight += hiddenSize.weight;
                neighbor.setLayoutParams(neighborSize);
                adjustedTabs.add(neighbor);
            }
        }
        hidden.setVisibility(View.GONE);
    }

    private void disableHomeRewardEntry(ClassLoader loader) {
        String owner = "main.manager.s";
        skipRegistration(loader, "host.manager.play.j", "host.manager.play.j$b", owner,
                "home reward configuration listener registration");
        skipRegistration(loader, "opensdk.player.a", "opensdk.player.a$b", owner,
                "home reward player connection listener registration");
        replace(loader, owner, "a", null, "home reward configuration refresh");
        replace(loader, owner, "j", null, "home reward resume and exposure tracking");
        replace(loader, owner, "onConnected", null, "home reward delayed player callback");
        hookTarget(loader, owner, "b", chain -> {
            hideEntryView(viewField(chain.getThisObject(), "c"));
            return null;
        }, int.class);
        hookTarget(loader, owner, "q", chain -> {
            hideEntryView(viewField(chain.getThisObject(), "e"));
            return null;
        });
        replace(loader, owner, "p", null, "Home rewarded-video button setup");
        replace(loader, owner, "onClick", null, "Home rewarded-video click", View.class);
        replace(loader, HOME, "aP", null, "home sign-in reward configuration");
        replace(loader, HOME, "aX", null, "home sign-in reward animation");
        prepareCaller(loader, HOME, "onMyResume");
        try {
            Constructor<?> constructor = Class.forName(APP + owner, false, loader)
                    .getDeclaredConstructor(ViewGroup.class, Context.class);
            deoptimize(constructor);
            hook(constructor)
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                        Object result = chain.proceed();
                        hideEntryView(viewField(chain.getThisObject(), "c"));
                        hideEntryView(viewField(chain.getThisObject(), "e"));
                        return result;
                    });
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            Log.e(TAG, "Could not initialize the home reward entry filter", ex);
        }
        try {
            Method animation = Class.forName("com.airbnb.lottie.LottieAnimationView", false, loader)
                    .getDeclaredMethod("setAnimation", String.class);
            hook(animation).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
                if ("lottie/host_home_red_packet_lottie.json".equals(chain.getArg(0))) {
                    Log.i(TAG, "Skipped home red packet animation asset load");
                    return null;
                }
                return chain.proceed();
            });
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            Log.e(TAG, "Could not resolve the home red packet animation loader", ex);
        }
    }

    private void removeHomeCampaignTabs(ClassLoader loader) {
        String model = "host.model.homepage.HomePageTabModel";
        try {
            Method itemType = method(loader, model, "getItemType");
            Method url = method(loader, model, "getUrl");
            Method id = method(loader, model, "getId");
            Method activeCover = method(loader, model, "getActiveCoverPath");
            Method inactiveCover = method(loader, model, "getUnactiveCoverPath");
            Class<?> tabClass = itemType.getDeclaringClass();
            hookTarget(loader, HOME, "b", chain -> {
                List<?> tabs = (List<?>) chain.getArg(0);
                if (tabs == null || tabs.isEmpty()) {
                    return chain.proceed();
                }
                List<Object> filtered = new ArrayList<>(tabs.size());
                for (Object tab : tabs) {
                    if (tabClass.isInstance(tab) && "h5".equals(itemType.invoke(tab))
                            && isHomeCampaignTab((String) url.invoke(tab), id.invoke(tab),
                                    hasTabCover(activeCover.invoke(tab))
                                            || hasTabCover(inactiveCover.invoke(tab)))) {
                        continue;
                    }
                    filtered.add(tab);
                }
                if (filtered.isEmpty() || filtered.size() == tabs.size()) {
                    Log.d(TAG, "Checked home tab configuration: " + tabs.size() + " tabs");
                    return chain.proceed();
                }
                Log.i(TAG, "Removed " + (tabs.size() - filtered.size()) + " home campaign tab(s)");
                return chain.proceed(new Object[] {filtered});
            }, List.class);
            prepareCaller(loader, HOME, "a", APP + HOME, List.class);
            prepareCaller(loader, HOME + "$a", "a", Void.class);
            prepareCaller(loader, HOME, "g");
            prepareCaller(loader, HOME, "z");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            Log.e(TAG, "Could not initialize the home campaign tab filter", ex);
        }
    }

    private static boolean isHomeCampaignTab(String url, Object id, boolean hasCover) {
        if (url == null) {
            return false;
        }
        Uri route = Uri.parse(url);
        String path = route.getPath();
        if ("html5-97".equals(id) && "bff.xibostudy.com".equalsIgnoreCase(route.getHost())
                && "/link".equals(path)) {
            return true;
        }
        return "pages.ximalaya.com".equalsIgnoreCase(route.getHost())
                && path != null && path.startsWith("/mkt/act/")
                && ("html5-406".equals(id) || hasCover);
    }

    private static boolean hasTabCover(Object url) {
        return url instanceof String && !((String) url).isEmpty();
    }

    private void disablePlaybackPromotions(ClassLoader loader) {
        String v5 = "main.playpage.playv5.";
        String legacy = "main.playpage.playy.YPlayFragment";
        replace(loader, v5 + "y", "a", Collections.emptyList(),
                "V5 playback cash reward registration", APP + v5 + "c");
        replace(loader, legacy, "W", null, "legacy playback cash reward registration");

        // These methods install only the commercial yellow bar. Playback and purchase
        // controls are registered separately by both fragments.
        replace(loader, v5 + "PlayV5Fragment", "aW", null, "V5 playback VIP banner registration");
        replace(loader, legacy, "aO", null, "legacy playback VIP banner registration");

        // Exclude the VIP banner business before UVE builds its shared request.
        skipRegistration(loader, "ad.uve.a", "ad.uve.a.b", "main.a.a.b.d",
                "playback VIP banner business registration");
    }

    private void disableListenPointsReminders(ClassLoader loader) {
        skipRegistration(loader, "host.manager.account.m", "host.xchat.a.b", LISTEN_TASK_MESSAGES,
                "listen points message listener registration");
        prepareCaller(loader, LISTEN_TASK_MESSAGES, "a", Context.class);
        try {
            deoptimize(Class.forName(APP + LISTEN_TASK_MESSAGES, false, loader)
                    .getDeclaredConstructor(Context.class));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            Log.w(TAG, "Could not prepare listen points listener constructor", ex);
        }

        replace(loader, LISTEN_TASK_MESSAGES, "a", null, "listen points message processing",
                APP + "host.xchat.model.message.ImBroadcastMessage", boolean.class);

        // The persisted flag also gates the audio prompt, including in the playback process.
        // Prevent scheduling it in the main process and ignore any flag from an older launch.
        replace(loader, "host.manager.ak.b", "a", null, "listen points audio prompt scheduling",
                long.class, String.class);
        replace(loader, LISTEN_TASK_MESSAGES, "d", false, "stored listen points reminder flag");
    }

    private void disableListenRewardBanners(ClassLoader loader) {
        String accountManager = "host.manager.account.m";
        hookTarget(loader, accountManager, "b", RewardReminderMessage.FILTER_PAYLOAD, String.class);
        prepareCaller(loader, accountManager, "b",
                APP + "host.xchat.model.message.ImBroadcastMessage", boolean.class);

        // Some producers enqueue an already-built task without passing the broadcast parser.
        String taskType = APP + "host.manager.notification.PushTask";
        try {
            Class<?> task = Class.forName(taskType, false, loader);
            Field title = task.getField("c");
            Field subtitle = task.getField("d");
            Method businessCode = task.getMethod("b");
            hookTarget(loader, "host.manager.notification.c", "a", chain -> {
                Object notification = chain.getArg(0);
                if (notification != null && RewardReminderMessage.matches(
                        (String) title.get(notification), (String) subtitle.get(notification),
                        (String) businessCode.invoke(notification))) {
                    Log.i(TAG, "Skipped listen reward reminder before enqueue");
                    return null;
                }
                return chain.proceed();
            }, taskType);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            Log.e(TAG, "Could not resolve listen reward banner data", ex);
        }

        String interactiveBox = "main.playpage.audioplaypage.components.others.c";
        String boxProvider = APP + "main.playpage.audioplaypage.components.others.interactivebox.";
        try {
            Field providers = Class.forName(APP + interactiveBox, false, loader).getDeclaredField("x");
            providers.setAccessible(true);
            hookTarget(loader, interactiveBox, "V", chain -> {
                Object result = chain.proceed();
                Map<?, ?> registered = (Map<?, ?>) providers.get(chain.getThisObject());
                if (registered != null) {
                    removeRewardBox(registered, 4, boxProvider + "i");
                    removeRewardBox(registered, 6, boxProvider + "h");
                }
                return result;
            });
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            Log.e(TAG, "Could not resolve listen reward interactive box providers", ex);
        }
    }

    private static void removeRewardBox(Map<?, ?> providers, int key, String type) {
        Object provider = providers.get(key);
        if (provider != null && type.equals(provider.getClass().getName())) {
            providers.remove(key);
            Log.i(TAG, "Removed listen reward interactive box provider " + key);
        }
    }

    private void skipRegistration(ClassLoader loader, String owner, String argumentType,
            String implementation, String action) {
        hookTarget(loader, owner, "a", chain -> {
            Object listener = chain.getArg(0);
            if (listener != null && (APP + implementation).equals(listener.getClass().getName())) {
                Log.i(TAG, "Skipped " + action);
                return null;
            }
            return chain.proceed();
        }, APP + argumentType);
    }

    private void disableMinePromotions(ClassLoader loader) {
        String manager = "main.mine.a.b";
        String fragment = APP + "host.fragment.BaseFragment2";
        replace(loader, "host.model.account.HomePageModelNew", "getWidgetBanner", null,
                "My Page VIP checkout campaign data");
        replace(loader, manager, "a", null, "My Page native ad request",
                ViewGroup.class, ViewGroup.class, fragment);
        replace(loader, manager, "a", null, "My Page free-listening campaign request",
                ViewGroup.class, fragment);
        replace(loader, manager, "a", null, "My Page free-listening campaign delivery",
                ViewGroup.class, fragment, APP + "host.model.freelisten.MyPageDisplayInfo",
                APP + "host.manager.freeListen.b");
        replace(loader, manager, "a", null, "My Page welfare campaign delivery",
                ViewGroup.class, fragment, APP + "host.model.freelisten.MyPageWelfareInfo");

        try {
            MinePagePromotions promotions = new MinePagePromotions(loader);
            hookTarget(loader, "host.model.account.HomePageModelNew", "getServiceModule", chain -> {
                Object module = chain.proceed();
                promotions.filterShortcuts(module);
                return module;
            });
            hookTarget(loader, "host.model.account.VipCardEntrance", "getCardInfo",
                    chain -> promotions.filterMemberOffers((List<?>) chain.proceed()));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            Log.e(TAG, "Could not resolve My Page campaign models", ex);
        }
    }

    private void disableHomeFeedPromotions(ClassLoader loader) {
        String manager = "main.fragment.find.child.staggered.i";
        String callback = APP + "opensdk.datatrasfer.d";
        replace(loader, manager, "A", null, "home new-user gift pendant request");
        replace(loader, manager, "B", null, "home VIP renewal card request");
        replace(loader, "host.manager.ad.s", "d", null, "home promotion preview");
        prepareCaller(loader, manager, "a", boolean.class, boolean.class, boolean.class,
                boolean.class, callback);
        try {
            HomeFeedPromotions promotions = new HomeFeedPromotions(loader);
            hookTarget(loader, manager, "a", chain -> {
                List<?> items = (List<?>) chain.getArg(1);
                List<?> filtered = promotions.filter(items);
                return filtered == items ? chain.proceed()
                        : chain.proceed(new Object[] {chain.getArg(0), filtered, chain.getArg(2)});
            }, ArrayList.class, List.class, boolean.class);
            prepareCaller(loader, "main.fragment.find.child.staggered.RecommendFragmentStaggered",
                    "G");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            Log.e(TAG, "Could not initialize the home feed promotion filter", ex);
        }
    }

    private void installConsentHook(ClassLoader loader) {
        String manager = "host.manager.a.e";
        String activityClass = APP + "host.activity.base.BaseFragmentActivity2";
        String callbackClass = APP + "framework.a.a";
        try {
            Method agree = method(loader, "host.fragment.other.PrivacyPolicyDialogFragment", "a");
            Method proceed = method(loader, manager, "e", activityClass, callbackClass);
            Method originalDialog = method(loader, manager, "c", activityClass, callbackClass);
            hookTarget(loader, manager, "c", chain -> {
                Activity activity = (Activity) chain.getArg(0);
                Object controller = chain.getThisObject();
                Object callback = chain.getArg(1);
                boolean scheduled = new Handler(Looper.getMainLooper()).post(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()) {
                        return;
                    }
                    try {
                        agree.invoke(null);
                        proceed.invoke(null, activity, callback);
                        Log.i(TAG, "Completed the selected first-run consent flow");
                    } catch (ReflectiveOperationException ex) {
                        Log.e(TAG, "First-run consent flow failed", ex);
                        try {
                            getInvoker(originalDialog).setType(Invoker.Type.ORIGIN)
                                    .invoke(controller, activity, callback);
                        } catch (ReflectiveOperationException | RuntimeException fallbackError) {
                            Log.e(TAG, "Could not restore the original dialog", fallbackError);
                        }
                    }
                });
                return scheduled ? null : chain.proceed();
            }, activityClass, callbackClass);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            Log.e(TAG, "Could not locate the first-run consent flow", ex);
        }
    }

    private void prepareCaller(ClassLoader loader, String owner, String name,
            Object... parameterTypes) {
        try {
            deoptimize(method(loader, owner, name, parameterTypes));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            Log.w(TAG, "Could not prepare " + owner + "." + name, ex);
        }
    }

    private void replace(ClassLoader loader, String owner, String name,
            Object value, String action, Object... parameterTypes) {
        hookTarget(loader, owner, name, chain -> {
            Log.i(TAG, "Skipped " + action);
            return value;
        }, parameterTypes);
    }

    private void hookTarget(ClassLoader loader, String owner, String name, Hooker callback,
            Object... parameterTypes) {
        try {
            hook(method(loader, owner, name, parameterTypes))
                    .setExceptionMode(ExceptionMode.PROTECTIVE).intercept(callback);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            Log.e(TAG, "Could not hook " + owner + "." + name, ex);
        }
    }

    private static Method method(ClassLoader loader, String owner, String name,
            Object... parameterTypes) throws ReflectiveOperationException {
        Class<?>[] types = new Class<?>[parameterTypes.length];
        for (int index = 0; index < types.length; index++) {
            Object type = parameterTypes[index];
            types[index] = type instanceof Class<?> ? (Class<?>) type
                    : Class.forName((String) type, false, loader);
        }
        Method method = Class.forName(APP + owner, false, loader).getDeclaredMethod(name, types);
        method.setAccessible(true);
        return method;
    }

    private static View viewField(Object owner, String name) throws ReflectiveOperationException {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return (View) field.get(owner);
    }

    private static void hideEntryView(View entry) {
        entry.setVisibility(View.GONE);
        entry.setOnClickListener(null);
        entry.setClickable(false);
    }
}
