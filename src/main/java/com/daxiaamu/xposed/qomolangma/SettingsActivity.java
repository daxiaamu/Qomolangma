package com.daxiaamu.xposed.qomolangma;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public final class SettingsActivity extends Activity implements ModuleSettings.Observer {
    private Switch drama;
    private Switch vip;
    private TextView status;
    private SharedPreferences preferences;
    private boolean rendering;

    @Override
    protected void onCreate(Bundle state) {
        int night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        setTheme(night == Configuration.UI_MODE_NIGHT_YES
                ? android.R.style.Theme_Material_NoActionBar
                : android.R.style.Theme_Material_Light_NoActionBar);
        super.onCreate(state);

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), dp(28), dp(24), dp(28));

        TextView title = new TextView(this);
        title.setText(getApplicationInfo().loadLabel(getPackageManager()));
        title.setTextAppearance(android.R.style.TextAppearance_Material_Headline);
        content.addView(title);

        TextView heading = new TextView(this);
        heading.setText("底栏");
        heading.setTextAppearance(android.R.style.TextAppearance_Material_Title);
        heading.setPadding(0, dp(28), 0, 0);
        content.addView(heading);

        drama = addSwitch(content, ModuleSettings.HIDE_DRAMA, "隐藏「刷剧」入口");
        vip = addSwitch(content, ModuleSettings.HIDE_VIP, "隐藏「会员」入口");

        status = new TextView(this);
        status.setTextAppearance(android.R.style.TextAppearance_Material_Body1);
        status.setPadding(0, dp(16), 0, 0);
        content.addView(status);
        addAboutSection(content);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            scroll.setOnApplyWindowInsetsListener((view, insets) -> {
                Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return insets;
            });
        }
        setContentView(scroll);
    }

    @Override
    protected void onStart() {
        super.onStart();
        ((ModuleSettings) getApplication()).observe(this);
    }

    @Override
    protected void onStop() {
        ((ModuleSettings) getApplication()).observe(null);
        super.onStop();
    }

    @Override
    public void onSettingsChanged(SharedPreferences current) {
        preferences = current;
        rendering = true;
        boolean connected = current != null;
        drama.setEnabled(connected);
        vip.setEnabled(connected);
        if (connected) {
            drama.setChecked(current.getBoolean(ModuleSettings.HIDE_DRAMA, false));
            vip.setChecked(current.getBoolean(ModuleSettings.HIDE_VIP, false));
        }
        status.setText(connected ? "彻底退出并重新打开喜马拉雅后生效。"
                : "等待 LSPosed 连接。请确认模块已启用。");
        rendering = false;
    }

    private void addAboutSection(LinearLayout content) {
        TextView heading = new TextView(this);
        heading.setText("关于");
        heading.setTextAppearance(android.R.style.TextAppearance_Material_Title);
        heading.setPadding(0, dp(28), 0, 0);
        content.addView(heading);

        TextView author = new TextView(this);
        author.setText("作者  大侠阿木");
        author.setTextAppearance(android.R.style.TextAppearance_Material_Body1);
        author.setPadding(0, dp(12), 0, 0);
        content.addView(author);

        addLink(content, "源码地址", "https://github.com/daxiaamu/Qomolangma");
        addLink(content, "作者主页", "https://daxiaamu.com");
    }

    private void addLink(LinearLayout content, String label, String address) {
        TextView link = new TextView(this);
        link.setText(label + "\n" + address);
        link.setTextAppearance(android.R.style.TextAppearance_Material_Body1);
        link.setTextColor(link.getLinkTextColors());
        link.setGravity(Gravity.CENTER_VERTICAL);
        link.setMinHeight(dp(56));
        link.setFocusable(true);
        link.setOnClickListener(view -> {
            Intent browser = new Intent(Intent.ACTION_VIEW, Uri.parse(address));
            browser.addCategory(Intent.CATEGORY_BROWSABLE);
            try {
                startActivity(browser);
            } catch (ActivityNotFoundException ignored) {
                Toast.makeText(this, "没有可打开链接的应用。", Toast.LENGTH_SHORT).show();
            }
        });
        content.addView(link);
    }

    private Switch addSwitch(LinearLayout content, String key, String label) {
        Switch toggle = new Switch(this);
        toggle.setText(label);
        toggle.setTextSize(16);
        toggle.setMinHeight(dp(60));
        toggle.setEnabled(false);
        toggle.setOnCheckedChangeListener((button, checked) -> {
            if (rendering || preferences == null) {
                return;
            }
            try {
                if (preferences.edit().putBoolean(key, checked).commit()) {
                    return;
                }
            } catch (RuntimeException ignored) {
                // Restore the control if the framework could not save the setting.
            }
            rendering = true;
            toggle.setChecked(!checked);
            rendering = false;
            Toast.makeText(this, "保存失败，请重试。", Toast.LENGTH_SHORT).show();
        });
        content.addView(toggle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return toggle;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
