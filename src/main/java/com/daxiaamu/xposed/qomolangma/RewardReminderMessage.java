package com.daxiaamu.xposed.qomolangma;

import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import io.github.libxposed.api.XposedInterface.Hooker;

final class RewardReminderMessage {
    private static final String TAG = "XmPopupControl";

    private RewardReminderMessage() {}

    static final Hooker FILTER_PAYLOAD = chain -> {
        if (matchesPayload((String) chain.getArg(0))) {
            Log.i(TAG, "Skipped listen reward reminder before task creation");
            return null;
        }
        return chain.proceed();
    };

    static boolean matchesPayload(String payload) {
        if (payload == null || payload.isEmpty()) {
            return false;
        }
        try {
            JSONObject message = new JSONObject(payload);
            return matches(message.optString("mainTitle"), message.optString("subTitle"),
                    message.optString("bizCode"));
        } catch (JSONException ignored) {
            return false;
        }
    }

    static boolean matches(String title, String subtitle, String businessCode) {
        String text = (title == null ? "" : title) + " " + (subtitle == null ? "" : subtitle);
        boolean points = text.contains("积分");
        boolean monthlyTicket = text.contains("月票");
        if (!points && !monthlyTicket) {
            return false;
        }
        return "after_listen".equals(businessCode) || text.contains("可领")
                || text.contains("待领") || text.contains("免费领") || text.contains("点击领取")
                || text.contains("领取积分") || text.contains("领取月票")
                || text.contains("领积分") || text.contains("领月票")
                || (monthlyTicket && text.contains("解锁"))
                || (points && text.contains("收听任务"));
    }
}
