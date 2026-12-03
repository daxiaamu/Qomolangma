package com.daxiaamu.xposed.qomolangma;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindMethod;
import org.luckypray.dexkit.query.enums.StringMatchType;
import org.luckypray.dexkit.query.matchers.MethodMatcher;
import org.luckypray.dexkit.result.MethodDataList;

import java.io.File;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;

final class CompatibilityHooks {
    private static final String TARGET = "com.ximalaya.ting.android";
    private static final String CACHE_FILE = "qomolangma_dexkit";
    private static final String SCHEMA = "1";

    enum Rule {
        COLD_SPLASH(TARGET + ".host.activity.", boolean.class, new Class<?>[0],
                "guiyin=no_ggzs", "is_display", "MainActivity : HomeReachAbUtil coldAdFree"),
        FOREGROUND_SPLASH(TARGET + ".host.manager.ad.", boolean.class,
                new Class<?>[] {Activity.class}, "skip_hot_splash_for_picture_in_picture",
                "hot_splash_skipped_for_pip"),
        RATING(TARGET + ".host.manager.appcomment.", void.class, new Class<?>[0],
                "app_comment_last_time", "AppCommentManager");

        final String namespace;
        final Class<?> returnType;
        final Class<?>[] parameters;
        final String[] strings;

        Rule(String namespace, Class<?> returnType, Class<?>[] parameters, String... strings) {
            this.namespace = namespace;
            this.returnType = returnType;
            this.parameters = parameters;
            this.strings = strings;
        }

        boolean accepts(Method method) {
            return method.getDeclaringClass().getName().startsWith(namespace)
                    && !Modifier.isStatic(method.getModifiers())
                    && method.getReturnType() == returnType
                    && Arrays.equals(method.getParameterTypes(), parameters);
        }
    }

    private CompatibilityHooks() {}

    static Map<Rule, Method> resolve(Context context, PackageInfo target, ApplicationInfo module)
            throws ReflectiveOperationException {
        ApplicationInfo app = context.getApplicationInfo();
        ClassLoader loader = context.getClassLoader();
        SharedPreferences cache = context.getSharedPreferences(CACHE_FILE, Context.MODE_PRIVATE);
        String fingerprint = SCHEMA + "|" + target.getLongVersionCode() + "|"
                + target.lastUpdateTime + "|" + app.sourceDir;
        Map<Rule, Method> cached = readCache(cache, fingerprint, loader);
        if (cached != null) {
            return cached;
        }

        loadDexKit(module);
        Map<Rule, Method> found = new EnumMap<>(Rule.class);
        try (DexKitBridge bridge = DexKitBridge.create(loader, false)) {
            for (Rule rule : Rule.values()) {
                MethodDataList matches = bridge.findMethod(FindMethod.create()
                        .searchPackages(rule.namespace.substring(0, rule.namespace.length() - 1))
                        .matcher(MethodMatcher.create()
                                .returnType(rule.returnType)
                                .paramTypes(rule.parameters)
                                .usingStrings(Arrays.asList(rule.strings), StringMatchType.Equals)));
                if (matches.size() == 1) {
                    Method match = matches.get(0).getMethodInstance(loader);
                    if (rule.accepts(match)) {
                        found.put(rule, match);
                    }
                }
            }
        }

        SharedPreferences.Editor edit = cache.edit().clear().putString("apk", fingerprint);
        for (Rule rule : Rule.values()) {
            Method match = found.get(rule);
            edit.putString(rule.name(), match == null ? ""
                    : match.getDeclaringClass().getName() + "#" + match.getName());
        }
        edit.apply();
        return found;
    }

    private static Map<Rule, Method> readCache(SharedPreferences cache, String fingerprint,
            ClassLoader loader) {
        if (!fingerprint.equals(cache.getString("apk", null))) {
            return null;
        }
        Map<Rule, Method> found = new EnumMap<>(Rule.class);
        for (Rule rule : Rule.values()) {
            String entry = cache.getString(rule.name(), null);
            if (entry == null) {
                return null;
            }
            if (entry.isEmpty()) {
                continue;
            }
            int separator = entry.indexOf('#');
            if (separator < 1) {
                return null;
            }
            try {
                Class<?> owner = Class.forName(entry.substring(0, separator), false, loader);
                Method cached = owner.getDeclaredMethod(entry.substring(separator + 1), rule.parameters);
                if (!rule.accepts(cached)) {
                    return null;
                }
                found.put(rule, cached);
            } catch (ReflectiveOperationException | LinkageError ex) {
                return null;
            }
        }
        return found;
    }

    private static void loadDexKit(ApplicationInfo module) {
        try {
            System.loadLibrary("dexkit");
        } catch (UnsatisfiedLinkError firstFailure) {
            if (module.nativeLibraryDir == null) {
                throw firstFailure;
            }
            System.load(new File(module.nativeLibraryDir, "libdexkit.so").getAbsolutePath());
        }
    }
}
