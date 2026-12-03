package com.daxiaamu.xposed.qomolangma;

import android.util.Log;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

final class HomeFeedPromotions {
    private static final String MODEL = "com.ximalaya.ting.android.main.model.rec.";
    private static final String TAG = "XmPopupControl";

    private final Class<?> feedItem;
    private final Class<?> moduleItem;
    private final Class<?> commonItem;
    private final Class<?> subElement;
    private final Method itemType;
    private final Method itemData;
    private final Method moduleType;
    private final Method subElements;
    private final Method setSubElements;
    private final Method elementType;

    HomeFeedPromotions(ClassLoader loader) throws ReflectiveOperationException {
        feedItem = Class.forName(MODEL + "RecommendItemNew", false, loader);
        moduleItem = Class.forName(MODEL + "RecommendModuleItem", false, loader);
        commonItem = Class.forName(MODEL + "RecommendCommonItem", false, loader);
        subElement = Class.forName(MODEL + "CommonSubElement", false, loader);
        itemType = feedItem.getMethod("getItemType");
        itemData = feedItem.getMethod("getItem");
        moduleType = moduleItem.getMethod("getModuleType");
        subElements = commonItem.getMethod("getSubElements");
        setSubElements = commonItem.getMethod("setSubElements", List.class);
        elementType = subElement.getMethod("getElementType");
    }

    List<?> filter(List<?> items) throws ReflectiveOperationException {
        if (items == null || items.isEmpty()) {
            return items;
        }
        List<Object> kept = new ArrayList<>(items.size());
        for (Object item : items) {
            if (!isPromotion(item)) {
                kept.add(item);
            }
        }
        if (kept.size() == items.size()) {
            return items;
        }
        Log.i(TAG, "Removed " + (items.size() - kept.size()) + " home feed promotion module(s)");
        return kept;
    }

    private boolean isPromotion(Object item) throws ReflectiveOperationException {
        if (!feedItem.isInstance(item)) {
            return false;
        }
        String type = (String) itemType.invoke(item);
        if (type != null && (type.startsWith("IndexFeedAd/")
                || "SocialListenListAd".equals(type) || "RecommendMixAdBig".equals(type))) {
            return true;
        }
        Object data = itemData.invoke(item);
        if ("IndexFeedModule/Square".equals(type) && commonItem.isInstance(data)) {
            return removeVipEntries(data);
        }
        if (!moduleItem.isInstance(data)) {
            return false;
        }
        String module = (String) moduleType.invoke(data);
        return "promotion_operation".equals(module) || "ad".equals(module) || "mix_ad".equals(module);
    }

    private boolean removeVipEntries(Object card) throws ReflectiveOperationException {
        List<?> entries = (List<?>) subElements.invoke(card);
        if (entries == null || entries.isEmpty()) {
            return false;
        }
        List<Object> kept = new ArrayList<>(entries.size());
        for (Object entry : entries) {
            if (!subElement.isInstance(entry) || !"vipWord".equals(elementType.invoke(entry))) {
                kept.add(entry);
            }
        }
        if (kept.size() != entries.size()) {
            Log.i(TAG, "Removed " + (entries.size() - kept.size()) + " home VIP shortcut(s)");
            if (kept.isEmpty()) {
                return true;
            }
            setSubElements.invoke(card, kept);
        }
        return false;
    }
}
