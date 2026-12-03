package com.daxiaamu.xposed.qomolangma;

import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

final class MinePagePromotions {
    private static final String MODEL = "com.ximalaya.ting.android.host.model.";
    private static final String TAG = "XmPopupControl";

    private final Field entrances;
    private final Field entranceName;
    private final Class<?> memberCardInfo;
    private final Method memberCardText;

    MinePagePromotions(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> module = Class.forName(MODEL + "myspace.MineModuleItemInfo", false, loader);
        Class<?> item = Class.forName(MODEL + "myspace.MineEntranceItemInfo", false, loader);
        entrances = module.getField("entrances");
        entranceName = item.getField("name");
        memberCardInfo = Class.forName(MODEL + "account.UserMemberCardInfo", false, loader);
        memberCardText = memberCardInfo.getMethod("getText");
    }

    void filterShortcuts(Object module) throws IllegalAccessException {
        if (module == null) {
            return;
        }
        List<?> entries = (List<?>) entrances.get(module);
        if (entries == null || entries.isEmpty()) {
            return;
        }
        List<Object> kept = new ArrayList<>(entries.size());
        for (Object entry : entries) {
            if (entry == null || !isCampaignShortcut((String) entranceName.get(entry))) {
                kept.add(entry);
            }
        }
        if (kept.size() != entries.size()) {
            entrances.set(module, kept);
            Log.i(TAG, "Removed " + (entries.size() - kept.size()) + " My Page campaign shortcut(s)");
        }
    }

    List<?> filterMemberOffers(List<?> cards) throws ReflectiveOperationException {
        if (cards == null || cards.isEmpty()) {
            return cards;
        }
        List<Object> kept = new ArrayList<>(cards.size());
        for (Object card : cards) {
            if (!memberCardInfo.isInstance(card) || !isMemberOffer((String) memberCardText.invoke(card))) {
                kept.add(card);
            }
        }
        if (kept.size() == cards.size()) {
            return cards;
        }
        Log.i(TAG, "Removed " + (cards.size() - kept.size()) + " My Page membership offer(s)");
        return kept;
    }

    private static boolean isCampaignShortcut(String name) {
        if (name == null) {
            return false;
        }
        switch (name.trim()) {
            case "领红包":
            case "领现金":
            case "VIP底价":
            case "全年底价":
            case "VIP+补贴":
                return true;
            default:
                return false;
        }
    }

    private static boolean isMemberOffer(String text) {
        return text != null && (text.contains("1分钱") || text.contains("一分钱")
                || text.contains("全年底价") || text.contains("限时特惠") || text.contains("限时优惠"));
    }
}
