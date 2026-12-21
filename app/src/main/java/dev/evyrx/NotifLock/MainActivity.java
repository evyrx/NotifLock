package dev.evyrx.NotifLock;

import android.app.Activity;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The whole app on one screen. The home screen shows the module status and the protected channels;
 * the Protect button and the gear icon open pages on top of it (app picker, channels of one app,
 * settings) and a few dialogs. Nothing here touches notifications: every change is a command to
 * the hook in system_server, which answers with the full state.
 */
public class MainActivity extends Activity {
    private static final String STATE_SETTINGS = "settings_open";
    private static final int REQ_EXPORT = 1, REQ_IMPORT = 2;
    private static final String SOURCE_URL = "https://github.com/evyrx/NotifLock";
    private static final int REPLY_OK = 1;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    /** The hook's answer to every command. */
    private static final class State {
        final int version;
        final String hooks;
        final Set<String> protectedEntries;
        final String[] log;

        State(Bundle b) {
            version = b.getInt(Protocol.REPLY_VERSION);
            String h = b.getString(Protocol.REPLY_HOOKS);
            hooks = h == null ? "" : h;
            String[] p = b.getStringArray(Protocol.REPLY_PROTECTED);
            protectedEntries = new TreeSet<>(p == null ? Collections.<String>emptyList() : Arrays.asList(p));
            String[] l = b.getStringArray(Protocol.REPLY_LOG);
            log = l == null ? new String[0] : l;
        }

        boolean hooksOk() {
            return hooks.contains("✓") && !hooks.contains("✗");
        }
    }

    private interface Reply {
        /** code: 1 answered, 2 the hook reported an error, 0 no answer. */
        void onReply(int code, String data, Bundle extras);
    }

    private FrameLayout root;
    private LinearLayout home;
    private LinearLayout homeList;
    private View fab;
    private FrameLayout.LayoutParams fabParams;
    private final List<View> pages = new ArrayList<>();
    private View settingsPage;
    private int insetLeft, insetTop, insetRight, insetBottom;
    private State state;
    private boolean answered;

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onCreate(Bundle saved) {
        Theme.apply(this);
        super.onCreate(saved);
        Window w = getWindow();
        w.setDecorFitsSystemWindows(false);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        w.setNavigationBarContrastEnforced(false);
        w.setBackgroundDrawable(new ColorDrawable(Theme.surface));
        root = new FrameLayout(this);
        root.setBackgroundColor(Theme.surface);
        buildHome();
        root.addView(home, new FrameLayout.LayoutParams(MATCH, MATCH));
        fab = Ui.fab(this, Icons.ADD, getString(R.string.protect_button), v -> openAppPicker());
        fabParams = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM | Gravity.END);
        root.addView(fab, fabParams);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets b = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            insetLeft = b.left;
            insetTop = b.top;
            insetRight = b.right;
            insetBottom = b.bottom;
            applyInsets();
            return WindowInsets.CONSUMED;
        });
        setContentView(root);

        WindowInsetsController controller = w.getInsetsController();
        if (controller != null) {
            int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            controller.setSystemBarsAppearance(Theme.isLight(Theme.surface) ? mask : 0, mask);
        }

        root.requestApplyInsets();
        renderHome();
        if (saved != null && saved.getBoolean(STATE_SETTINGS)) openSettings();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean(STATE_SETTINGS, settingsPage != null && pages.contains(settingsPage));
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (!pages.isEmpty()) {
            closePage();
        } else {
            super.onBackPressed();
        }
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    private void applyInsets() {
        home.setPadding(insetLeft, insetTop, insetRight, 0);
        homeList.setPadding(dp(16), dp(8), dp(16), insetBottom + dp(112));
        fabParams.rightMargin = insetRight + dp(20);
        fabParams.bottomMargin = insetBottom + dp(20);
        fab.setLayoutParams(fabParams);
        for (View page : pages) page.setPadding(insetLeft, insetTop, insetRight, insetBottom);
    }

    // ------------------------------------------------------------------ module commands

    private void send(String command, Bundle extras, Reply reply) {
        Intent intent = new Intent(command).setPackage("android");
        if (extras != null) intent.putExtras(extras);
        sendOrderedBroadcast(intent, null, new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent i) {
                int code = getResultCode();
                Bundle result = getResultExtras(false);
                if (code == REPLY_OK && result != null) {
                    reply.onReply(REPLY_OK, getResultData(), result);
                } else {
                    reply.onReply(code == 2 ? 2 : 0, getResultData(), null);
                }
            }
        }, new Handler(Looper.getMainLooper()), 0, null, null);
    }

    private void refresh() {
        send(Protocol.CMD_STATUS, null, this::onState);
    }

    /** Takes the state from an answer and redraws the home screen. */
    private void onState(int code, String data, Bundle extras) {
        answered = true;
        if (code == REPLY_OK && extras != null) {
            state = new State(extras);
        } else if (code == 0) {
            state = null;
        }
        renderHome();
    }

    private Bundle channelExtras(int user, String packageName, String channel) {
        Bundle b = new Bundle();
        b.putInt(Protocol.EXTRA_USER, user);
        b.putString(Protocol.EXTRA_PACKAGE, packageName);
        b.putString(Protocol.EXTRA_CHANNEL, channel);
        return b;
    }

    private int myUser() {
        return android.os.Process.myUid() / 100000;
    }

    private SharedPreferences channelNames() {
        return getSharedPreferences("channel_names", Context.MODE_PRIVATE);
    }

    // ------------------------------------------------------------------ app info

    private CharSequence appLabel(String packageName) {
        try {
            PackageManager pm = getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0));
        } catch (PackageManager.NameNotFoundException e) {
            return packageName;
        }
    }

    private boolean isInstalled(String packageName) {
        try {
            getPackageManager().getApplicationInfo(packageName, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private Drawable appIcon(String packageName) {
        try {
            return getPackageManager().getApplicationIcon(packageName);
        } catch (PackageManager.NameNotFoundException e) {
            return Ui.placeholder(this);
        }
    }

    // ------------------------------------------------------------------ home

    private void buildHome() {
        home = Ui.column(this);
        LinearLayout header = Ui.rowLayout(this);
        Ui.padding(header, 24, 12, 16, 8);
        TextView title = Ui.text(this, getString(R.string.app_name), 30, Theme.onSurface, Ui.BOLD);
        header.addView(title, Ui.weighted(this));
        header.addView(Ui.iconButton(this, Icons.GEAR, Theme.onSecondaryContainer,
                Theme.secondaryContainer, v -> openSettings()));
        home.addView(header, new LinearLayout.LayoutParams(MATCH, WRAP));
        ScrollView scroll = new ScrollView(this);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        homeList = Ui.column(this);
        scroll.addView(homeList, new ViewGroup.LayoutParams(MATCH, WRAP));
        home.addView(scroll, new LinearLayout.LayoutParams(MATCH, 0, 1f));
    }

    private void renderHome() {
        homeList.removeAllViews();
        homeList.addView(statusCard(), Ui.params(this, MATCH, WRAP, 0, 8, 0, 8));
        fab.setAlpha(state != null ? 1f : 0.5f);
        if (state == null) return;

        // Group the protected channels by app (and user), apps sorted by name.
        Map<String, List<String>> groups = new LinkedHashMap<>();
        for (String e : state.protectedEntries) {
            String[] p = Protocol.parse(e);
            if (p == null) continue;
            String key = p[0] + "|" + p[1];
            List<String> list = groups.get(key);
            if (list == null) {
                list = new ArrayList<>();
                groups.put(key, list);
            }
            list.add(e);
        }
        if (groups.isEmpty()) {
            homeList.addView(emptyCard(), Ui.params(this, MATCH, WRAP, 0, 8, 0, 0));
            return;
        }
        TextView section = Ui.sectionTitle(this, getString(R.string.section_protected));
        homeList.addView(section);
        List<String> keys = new ArrayList<>(groups.keySet());
        Map<String, String> labelCache = new LinkedHashMap<>();
        for (String key : keys) {
            labelCache.put(key, appLabel(key.substring(key.indexOf('|') + 1)).toString());
        }
        keys.sort((a, b) -> labelCache.get(a).compareToIgnoreCase(labelCache.get(b)));
        for (String key : keys) {
            homeList.addView(appCard(groups.get(key)), Ui.params(this, MATCH, WRAP, 0, 0, 0, 12));
        }
    }

    private View statusCard() {
        int kind;
        String title;
        String detail;
        if (!answered) {
            kind = 0;
            title = getString(R.string.status_checking);
            detail = null;
        } else if (state == null) {
            kind = 2;
            title = getString(R.string.status_no_response);
            detail = getString(R.string.status_no_response_hint);
        } else if (state.version != Protocol.HOOK_VERSION) {
            kind = 2;
            title = getString(R.string.status_reboot);
            detail = getString(R.string.status_reboot_hint, state.version, Protocol.HOOK_VERSION);
        } else if (!state.hooksOk()) {
            kind = 2;
            title = getString(R.string.status_hook_missing);
            detail = getString(R.string.status_hook_missing_hint);
        } else {
            kind = 1;
            title = getString(R.string.status_active);
            detail = getString(R.string.status_active_detail, state.version);
        }
        int bg = kind == 2 ? Theme.errorContainer : kind == 1 ? Theme.primaryContainer : Theme.secondaryContainer;
        int fg = kind == 2 ? Theme.onErrorContainer : kind == 1 ? Theme.onPrimaryContainer : Theme.onSecondaryContainer;
        LinearLayout card = Ui.rowLayout(this);
        card.setBackground(Ui.ripple(this, bg, 28, Theme.alpha(fg, 0x30)));
        Ui.padding(card, 20, 20, 20, 20);
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(Icons.of(kind == 2 ? Icons.WARNING : Icons.BELL, fg));
        Ui.padding(icon, 12, 12, 12, 12);
        icon.setBackground(Ui.shape(this, Theme.alpha(fg, 0x22), 24));
        card.addView(icon, new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout texts = Ui.column(this);
        texts.addView(Ui.text(this, title, 18, fg, Ui.MEDIUM));
        if (detail != null) {
            TextView d = Ui.text(this, detail, 14, Theme.alpha(fg, 0xDD), Ui.REGULAR);
            d.setPadding(0, dp(4), 0, 0);
            texts.addView(d);
        }
        LinearLayout.LayoutParams tp = Ui.weighted(this);
        tp.setMarginStart(dp(16));
        card.addView(texts, tp);
        card.setClickable(true);
        card.setOnClickListener(v -> showDiagnostics());
        Ui.pressable(card);
        return card;
    }

    private View emptyCard() {
        LinearLayout card = Ui.card(this, Theme.surfaceContainer, 28);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        Ui.padding(card, 28, 36, 28, 36);
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(Icons.of(Icons.BELL, Theme.onPrimaryContainer));
        Ui.padding(icon, 22, 22, 22, 22);
        icon.setBackground(Ui.shape(this, Theme.primaryContainer, 40));
        card.addView(icon, new LinearLayout.LayoutParams(dp(80), dp(80)));
        TextView title = Ui.text(this, getString(R.string.empty_title), 22, Theme.onSurface, Ui.REGULAR);
        title.setGravity(Gravity.CENTER);
        card.addView(title, Ui.params(this, MATCH, WRAP, 0, 20, 0, 8));
        TextView body = Ui.text(this, getString(R.string.empty_body), 15, Theme.onSurfaceVariant, Ui.REGULAR);
        body.setGravity(Gravity.CENTER);
        card.addView(body, new LinearLayout.LayoutParams(MATCH, WRAP));
        return card;
    }

    /** One card per app: the app header opens its channels; each protected channel has a remove button. */
    private View appCard(List<String> entries) {
        String[] first = Protocol.parse(entries.get(0));
        int user = Integer.parseInt(first[0]);
        String packageName = first[1];
        LinearLayout card = Ui.card(this, Theme.surfaceContainer, 28);

        LinearLayout header = Ui.rowLayout(this);
        Ui.padding(header, 20, 16, 16, 8);
        header.setBackground(new RippleDrawable(ColorStateList.valueOf(Theme.alpha(Theme.onSurface, 0x1F)),
                null, new ColorDrawable(Color.WHITE)));
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(appIcon(packageName));
        header.addView(icon, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout texts = Ui.column(this);
        texts.addView(Ui.text(this, appLabel(packageName), 17, Theme.onSurface, Ui.MEDIUM));
        String sub = isInstalled(packageName) ? packageName : getString(R.string.not_installed);
        if (user != 0) sub = getString(R.string.user_label, user) + " · " + sub;
        TextView subtitle = Ui.text(this, sub, 12, Theme.onSurfaceVariant, Ui.REGULAR);
        subtitle.setPadding(0, dp(3), 0, 0);
        texts.addView(subtitle);
        LinearLayout.LayoutParams tp = Ui.weighted(this);
        tp.setMarginStart(dp(16));
        header.addView(texts, tp);
        ImageView chevron = new ImageView(this);
        chevron.setImageDrawable(Icons.of(Icons.CHEVRON, Theme.onSurfaceVariant));
        header.addView(chevron, new LinearLayout.LayoutParams(dp(24), dp(24)));
        header.setOnClickListener(v -> openChannels(user, packageName));
        card.addView(header);

        for (String e : entries) {
            String[] p = Protocol.parse(e);
            String name = channelNames().getString(e, p[2]);
            LinearLayout row = Ui.rowLayout(this);
            Ui.padding(row, 20, 0, 8, 0);
            row.setMinimumHeight(dp(48));
            row.addView(Ui.text(this, name, 15, Theme.onSurface, Ui.REGULAR), Ui.weighted(this));
            row.addView(Ui.iconButton(this, Icons.CLOSE, Theme.onSurfaceVariant, 0, v ->
                    send(Protocol.CMD_UNPROTECT, channelExtras(user, packageName, p[2]), this::onChanged)));
            card.addView(row);
        }
        View space = new View(this);
        card.addView(space, new LinearLayout.LayoutParams(MATCH, dp(8)));
        return card;
    }

    /** Answer to a command that changed the list: redraw, or tell the user it failed. */
    private void onChanged(int code, String data, Bundle extras) {
        if (code != REPLY_OK) toast(getString(R.string.error_command));
        onState(code, data, extras);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    // ------------------------------------------------------------------ pages

    private LinearLayout newPage(CharSequence title) {
        LinearLayout page = Ui.column(this);
        page.setBackgroundColor(Theme.surface);
        page.setClickable(true);
        LinearLayout bar = Ui.rowLayout(this);
        Ui.padding(bar, 8, 12, 20, 8);
        bar.addView(Ui.iconButton(this, Icons.BACK, Theme.onSurface, 0, v -> closePage()));
        TextView t = Ui.text(this, title, 22, Theme.onSurface, Ui.REGULAR);
        t.setPadding(dp(8), 0, 0, 0);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        bar.addView(t, Ui.weighted(this));
        page.addView(bar, new LinearLayout.LayoutParams(MATCH, WRAP));
        return page;
    }

    private void showPage(View page) {
        pages.add(page);
        page.setPadding(insetLeft, insetTop, insetRight, insetBottom);
        root.addView(page, new FrameLayout.LayoutParams(MATCH, MATCH));
        page.setAlpha(0f);
        page.setTranslationX(dp(48));
        page.animate().alpha(1f).translationX(0f).setDuration(280)
                .setInterpolator(new DecelerateInterpolator()).start();
    }

    private void closePage() {
        if (pages.isEmpty()) return;
        View page = pages.remove(pages.size() - 1);
        InputMethodManager imm = getSystemService(InputMethodManager.class);
        if (imm != null) imm.hideSoftInputFromWindow(page.getWindowToken(), 0);
        page.animate().alpha(0f).translationX(dp(48)).setDuration(200)
                .withEndAction(() -> root.removeView(page)).start();
    }

    private ScrollView scrollOf(View content) {
        ScrollView s = new ScrollView(this);
        s.setOverScrollMode(View.OVER_SCROLL_NEVER);
        s.addView(content, new ViewGroup.LayoutParams(MATCH, WRAP));
        s.setLayoutParams(new LinearLayout.LayoutParams(MATCH, 0, 1f));
        return s;
    }

    private TextView note(CharSequence text) {
        TextView t = Ui.text(this, text, 14, Theme.onSurfaceVariant, Ui.REGULAR);
        t.setPadding(dp(8), dp(4), dp(8), dp(4));
        return t;
    }

    // ------------------------------------------------------------------ app picker

    private void openAppPicker() {
        if (state == null) {
            toast(getString(R.string.status_no_response_hint));
            return;
        }
        LinearLayout page = newPage(getString(R.string.pick_app_title));
        TextView loading = note(getString(R.string.loading));
        loading.setPadding(dp(24), dp(16), dp(24), 0);
        page.addView(loading);
        showPage(page);
        send(Protocol.CMD_APPS, null, (code, data, extras) -> {
            page.removeView(loading);
            String[] raw = extras == null ? null : extras.getStringArray(Protocol.REPLY_APPS);
            if (code != REPLY_OK || raw == null) {
                toast(getString(R.string.error_command));
                return;
            }
            List<String[]> apps = new ArrayList<>();
            for (String s : raw) {
                int nl = s.indexOf('\n');
                if (nl > 0) apps.add(new String[] {s.substring(0, nl), s.substring(nl + 1)});
            }
            apps.sort((a, b) -> a[1].compareToIgnoreCase(b[1]));
            showAppList(page, apps);
        });
    }

    private void showAppList(LinearLayout page, List<String[]> apps) {
        List<String[]> shown = new ArrayList<>(apps);
        BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return shown.size(); }
            @Override public Object getItem(int i) { return shown.get(i); }
            @Override public long getItemId(int i) { return i; }

            @Override
            public View getView(int i, View convert, ViewGroup parent) {
                LinearLayout row;
                ImageView icon;
                TextView title;
                TextView sub;
                if (convert instanceof LinearLayout) {
                    row = (LinearLayout) convert;
                    icon = (ImageView) row.getChildAt(0);
                    LinearLayout texts = (LinearLayout) row.getChildAt(1);
                    title = (TextView) texts.getChildAt(0);
                    sub = (TextView) texts.getChildAt(1);
                } else {
                    row = Ui.rowLayout(MainActivity.this);
                    Ui.padding(row, 24, 10, 24, 10);
                    row.setBackground(new RippleDrawable(
                            ColorStateList.valueOf(Theme.alpha(Theme.onSurface, 0x1F)), null,
                            new ColorDrawable(Color.WHITE)));
                    icon = new ImageView(MainActivity.this);
                    row.addView(icon, new LinearLayout.LayoutParams(dp(40), dp(40)));
                    LinearLayout texts = Ui.column(MainActivity.this);
                    title = Ui.text(MainActivity.this, "", 16, Theme.onSurface, Ui.REGULAR);
                    sub = Ui.text(MainActivity.this, "", 12, Theme.onSurfaceVariant, Ui.REGULAR);
                    sub.setPadding(0, dp(2), 0, 0);
                    texts.addView(title);
                    texts.addView(sub);
                    LinearLayout.LayoutParams tp = Ui.weighted(MainActivity.this);
                    tp.setMarginStart(dp(16));
                    row.addView(texts, tp);
                }
                String[] app = shown.get(i);
                icon.setImageDrawable(appIcon(app[0]));
                title.setText(app[1]);
                sub.setText(app[0]);
                return row;
            }
        };
        LinearLayout search = Ui.searchField(this, getString(R.string.search_hint), query -> {
            String q = query.trim().toLowerCase();
            shown.clear();
            for (String[] a : apps) {
                if (q.isEmpty() || a[1].toLowerCase().contains(q) || a[0].toLowerCase().contains(q)) {
                    shown.add(a);
                }
            }
            adapter.notifyDataSetChanged();
        });
        page.addView(search, Ui.params(this, MATCH, WRAP, 16, 4, 16, 8));
        ListView list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setSelector(new ColorDrawable(Color.TRANSPARENT));
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, position, id) -> {
            hideKeyboard(v);
            openChannels(myUser(), shown.get(position)[0]);
        });
        page.addView(list, new LinearLayout.LayoutParams(MATCH, 0, 1f));
    }

    private void hideKeyboard(View v) {
        InputMethodManager imm = getSystemService(InputMethodManager.class);
        if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    // ------------------------------------------------------------------ channels of one app

    private void openChannels(int user, String packageName) {
        LinearLayout page = newPage(appLabel(packageName));
        LinearLayout content = Ui.column(this);
        Ui.padding(content, 16, 0, 16, 24);

        LinearLayout header = Ui.card(this, Theme.surfaceContainer, 28);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        Ui.padding(header, 20, 18, 20, 18);
        ImageView icon = new ImageView(this);
        icon.setImageDrawable(appIcon(packageName));
        header.addView(icon, new LinearLayout.LayoutParams(dp(56), dp(56)));
        LinearLayout texts = Ui.column(this);
        texts.addView(Ui.text(this, appLabel(packageName), 20, Theme.onSurface, Ui.MEDIUM));
        TextView pkg = Ui.text(this, packageName, 13, Theme.onSurfaceVariant, Ui.REGULAR);
        pkg.setPadding(0, dp(4), 0, 0);
        texts.addView(pkg);
        LinearLayout.LayoutParams tp = Ui.weighted(this);
        tp.setMarginStart(dp(16));
        header.addView(texts, tp);
        content.addView(header, new LinearLayout.LayoutParams(MATCH, WRAP));

        TextView hint = note(getString(R.string.channels_hint));
        hint.setPadding(dp(8), dp(16), dp(8), dp(12));
        content.addView(hint);
        TextView loading = note(getString(R.string.loading));
        content.addView(loading);
        page.addView(scrollOf(content));
        showPage(page);

        send(Protocol.CMD_CHANNELS, channelExtras(user, packageName, ""), (code, data, extras) -> {
            content.removeView(loading);
            String[] raw = extras == null ? null : extras.getStringArray(Protocol.REPLY_CHANNELS);
            if (code != REPLY_OK || raw == null) {
                toast(getString(R.string.error_command));
                return;
            }
            onState(code, data, extras);
            List<String[]> channels = new ArrayList<>();
            for (String s : raw) {
                int nl = s.indexOf('\n');
                String id = nl < 0 ? s : s.substring(0, nl);
                String name = nl < 0 ? "" : s.substring(nl + 1);
                channels.add(new String[] {id, name.isEmpty() ? id : name});
            }
            if (channels.isEmpty()) {
                content.addView(note(getString(R.string.channels_empty)));
                return;
            }
            channels.sort((a, b) -> a[1].compareToIgnoreCase(b[1]));
            LinearLayout card = Ui.card(this, Theme.surfaceContainer, 28);
            for (int i = 0; i < channels.size(); i++) {
                String id = channels.get(i)[0];
                String name = channels.get(i)[1];
                String entry = Protocol.entry(user, packageName, id);
                Ui.ToggleSwitch toggle = new Ui.ToggleSwitch(this,
                        state != null && state.protectedEntries.contains(entry));
                toggle.setOnChange(on -> {
                    channelNames().edit().putString(entry, name).apply();
                    send(on ? Protocol.CMD_PROTECT : Protocol.CMD_UNPROTECT,
                            channelExtras(user, packageName, id), (c, d, x) -> {
                                if (c != REPLY_OK) toggle.setChecked(!on, true);
                                onChanged(c, d, x);
                            });
                });
                card.addView(Ui.row(this, name, name.equals(id) ? null : id, toggle,
                        v -> toggle.performClick()));
                if (i < channels.size() - 1) card.addView(Ui.divider(this));
            }
            content.addView(card, new LinearLayout.LayoutParams(MATCH, WRAP));
        });
    }

    // ------------------------------------------------------------------ settings

    private void openSettings() {
        LinearLayout page = newPage(getString(R.string.settings_title));
        settingsPage = page;
        LinearLayout content = Ui.column(this);
        Ui.padding(content, 16, 0, 16, 24);

        // Appearance
        content.addView(Ui.sectionTitle(this, getString(R.string.appearance)));
        LinearLayout look = Ui.card(this, Theme.surfaceContainer, 28);
        LinearLayout themeBlock = Ui.column(this);
        Ui.padding(themeBlock, 20, 16, 20, 16);
        themeBlock.addView(Ui.text(this, getString(R.string.theme_title), 16, Theme.onSurface, Ui.REGULAR));
        LinearLayout modes = Ui.segmented(this, new String[] {getString(R.string.theme_system),
                getString(R.string.theme_light), getString(R.string.theme_dark)}, Theme.mode(this), index -> {
            Theme.prefs(this).edit().putInt("mode", index).apply();
            root.postDelayed(this::recreate, 200);
        });
        themeBlock.addView(modes, Ui.params(this, MATCH, WRAP, 0, 12, 0, 0));
        look.addView(themeBlock);
        look.addView(Ui.divider(this));
        Ui.ToggleSwitch black = new Ui.ToggleSwitch(this, Theme.pureBlack(this));
        black.setOnChange(on -> {
            Theme.prefs(this).edit().putBoolean("black", on).apply();
            root.postDelayed(this::recreate, 250);
        });
        look.addView(Ui.row(this, getString(R.string.pure_black), getString(R.string.pure_black_summary),
                black, v -> black.performClick()));
        look.addView(Ui.divider(this));
        Ui.ToggleSwitch dynamic = new Ui.ToggleSwitch(this, Theme.dynamic(this));
        dynamic.setOnChange(on -> {
            Theme.prefs(this).edit().putBoolean("dynamic", on).apply();
            root.postDelayed(this::recreate, 250);
        });
        look.addView(Ui.row(this, getString(R.string.material_you), getString(R.string.material_you_summary),
                dynamic, v -> dynamic.performClick()));
        if (!Theme.dynamic(this)) {
            look.addView(Ui.divider(this));
            look.addView(paletteBlock());
        }
        content.addView(look, new LinearLayout.LayoutParams(MATCH, WRAP));

        // Language
        content.addView(Ui.sectionTitle(this, getString(R.string.language)));
        LinearLayout lang = Ui.card(this, Theme.surfaceContainer, 28);
        String tag = Language.selected(this);
        lang.addView(Ui.row(this, getString(R.string.language),
                tag == null ? getString(R.string.language_system) : Language.name(tag), null,
                v -> showLanguageDialog()));
        content.addView(lang, new LinearLayout.LayoutParams(MATCH, WRAP));

        // Protected list
        content.addView(Ui.sectionTitle(this, getString(R.string.data_title)));
        LinearLayout data = Ui.card(this, Theme.surfaceContainer, 28);
        data.addView(Ui.row(this, getString(R.string.export_title), getString(R.string.export_summary), null,
                v -> startExport()));
        data.addView(Ui.divider(this));
        data.addView(Ui.row(this, getString(R.string.import_title), getString(R.string.import_summary), null,
                v -> startImport()));
        content.addView(data, new LinearLayout.LayoutParams(MATCH, WRAP));

        // Diagnostics and about
        content.addView(Ui.sectionTitle(this, getString(R.string.diagnostics)));
        LinearLayout diag = Ui.card(this, Theme.surfaceContainer, 28);
        diag.addView(Ui.row(this, getString(R.string.hooks_and_log), getString(R.string.hooks_and_log_summary),
                null, v -> showDiagnostics()));
        diag.addView(Ui.divider(this));
        diag.addView(Ui.row(this, getString(R.string.about), BuildConfig.VERSION_NAME, null, v -> showAbout()));
        content.addView(diag, new LinearLayout.LayoutParams(MATCH, WRAP));

        page.addView(scrollOf(content));
        showPage(page);
    }

    /** Palette choice for Material You off: preset seed colors and a custom one. */
    private View paletteBlock() {
        LinearLayout block = Ui.column(this);
        Ui.padding(block, 20, 16, 20, 16);
        block.addView(Ui.text(this, getString(R.string.palette), 16, Theme.onSurface, Ui.REGULAR));
        LinearLayout swatches = Ui.rowLayout(this);
        int current = Theme.seed(this);
        boolean custom = true;
        for (int seed : Theme.PRESET_SEEDS) {
            boolean selected = seed == current;
            if (selected) custom = false;
            swatches.addView(swatch(seed, selected, false, v -> {
                Theme.prefs(this).edit().putInt("seed", seed).apply();
                root.postDelayed(this::recreate, 150);
            }), Ui.params(this, 44, 44, 0, 0, 10, 0));
        }
        swatches.addView(swatch(current, custom, true, v -> showColorDialog()),
                Ui.params(this, 44, 44, 0, 0, 0, 0));
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.addView(swatches);
        block.addView(hs, Ui.params(this, MATCH, WRAP, 0, 14, 0, 0));
        return block;
    }

    private View swatch(int color, boolean selected, boolean custom, View.OnClickListener onClick) {
        FrameLayout f = new FrameLayout(this);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        if (custom && !selected) {
            g.setColor(Color.TRANSPARENT);
            g.setStroke(dp(2), Theme.outline);
        } else {
            g.setColor(color);
        }
        f.setBackground(g);
        if (selected || custom) {
            ImageView mark = new ImageView(this);
            int tint = selected ? (Theme.isLight(color) ? 0xFF000000 : 0xFFFFFFFF) : Theme.onSurfaceVariant;
            mark.setImageDrawable(Icons.of(selected ? Icons.CHECK : Icons.ADD, tint));
            f.addView(mark, new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        }
        f.setClickable(true);
        f.setOnClickListener(onClick);
        Ui.pressable(f);
        return f;
    }

    // ------------------------------------------------------------------ dialogs

    private void showColorDialog() {
        float[] hsv = new float[3];
        Color.colorToHSV(Theme.seed(this), hsv);
        int[] seed = {Theme.seed(this)};
        boolean[] typing = {false};
        LinearLayout body = Ui.column(this);
        View preview = new View(this);
        preview.setBackground(Ui.shape(this, seed[0], 20));
        body.addView(preview, Ui.params(this, MATCH, 64, 0, 0, 0, 16));

        SeekBar hue = new SeekBar(this);
        hue.setMax(360);
        hue.setProgress(Math.round(hsv[0]));
        GradientDrawable rainbow = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[] {
                0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF, 0xFFFF0000});
        rainbow.setCornerRadius(dp(8));
        rainbow.setSize(-1, dp(16));
        hue.setProgressDrawable(rainbow);
        hue.setThumbTintList(ColorStateList.valueOf(Theme.primary));
        hue.setSplitTrack(false);
        body.addView(hue, Ui.params(this, MATCH, WRAP, 0, 0, 0, 16));

        EditText hex = Ui.input(this, getString(R.string.hex_hint));
        hex.setText(String.format(java.util.Locale.ROOT, "%06X", seed[0] & 0xFFFFFF));
        body.addView(hex, new LinearLayout.LayoutParams(MATCH, WRAP));

        hue.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser) return;
                seed[0] = Theme.hsl(Math.min(progress, 359), 0.60f, 0.45f);
                preview.setBackground(Ui.shape(MainActivity.this, seed[0], 20));
                typing[0] = true;
                hex.setText(String.format(java.util.Locale.ROOT, "%06X", seed[0] & 0xFFFFFF));
                typing[0] = false;
            }

            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        hex.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}

            @Override
            public void afterTextChanged(Editable e) {
                String t = e.toString().trim();
                if (typing[0] || !t.matches("[0-9A-Fa-f]{6}")) return;
                seed[0] = 0xFF000000 | Integer.parseInt(t, 16);
                preview.setBackground(Ui.shape(MainActivity.this, seed[0], 20));
                float[] h = new float[3];
                Color.colorToHSV(seed[0], h);
                hue.setProgress(Math.round(h[0]));
            }
        });
        Ui.dialog(this, getString(R.string.custom_color_title), body, getString(R.string.apply), () -> {
            Theme.prefs(this).edit().putInt("seed", seed[0]).apply();
            root.postDelayed(this::recreate, 100);
        }, getString(R.string.cancel));
    }

    private void showLanguageDialog() {
        LinearLayout body = Ui.column(this);
        String current = Language.selected(this);
        List<String> tags = new ArrayList<>();
        tags.add(null);
        for (String t : BuildConfig.LANGUAGES) tags.add(t);
        Dialog[] dialog = new Dialog[1];
        for (String tag : tags) {
            boolean on = tag == null ? current == null
                    : current != null && sameLanguage(current, tag);
            ImageView check = new ImageView(this);
            if (on) check.setImageDrawable(Icons.of(Icons.CHECK, Theme.primary));
            View row = Ui.row(this, tag == null ? getString(R.string.language_system) : Language.name(tag),
                    null, on ? check : null, v -> {
                        dialog[0].dismiss();
                        Language.select(this, tag);
                    });
            body.addView(row, new LinearLayout.LayoutParams(MATCH, WRAP));
        }
        dialog[0] = Ui.dialog(this, getString(R.string.language), body, null, null, getString(R.string.close));
    }

    /** Compares language tags loosely: "pt-BR" matches "pt-BR" and "pt". */
    private static boolean sameLanguage(String a, String b) {
        return a.equalsIgnoreCase(b) || a.toLowerCase().startsWith(b.toLowerCase() + "-");
    }

    private String diagnosticsText() {
        StringBuilder sb = new StringBuilder();
        sb.append("NotifLock ").append(BuildConfig.VERSION_NAME).append('\n');
        sb.append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append(", Android ")
                .append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        if (state == null) {
            sb.append('\n').append(getString(R.string.no_response_text));
            return sb.toString();
        }
        sb.append("Hook version ").append(state.version).append(" (app ").append(Protocol.HOOK_VERSION)
                .append(")\n\n").append(state.hooks).append("\n\n").append(getString(R.string.log_title)).append('\n');
        for (int i = state.log.length - 1; i >= 0; i--) sb.append(state.log[i]).append('\n');
        return sb.toString();
    }

    private void showDiagnostics() {
        TextView t = Ui.text(this, diagnosticsText(), 12, Theme.onSurface, Ui.REGULAR);
        t.setTypeface(Typeface.MONOSPACE);
        t.setTextIsSelectable(true);
        Ui.dialog(this, getString(R.string.hooks_and_log), t, getString(R.string.copy), () -> {
            ClipboardManager cm = getSystemService(ClipboardManager.class);
            cm.setPrimaryClip(ClipData.newPlainText("NotifLock", diagnosticsText()));
            Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
        }, getString(R.string.close));
    }

    private void showAbout() {
        LinearLayout body = Ui.column(this);
        body.addView(Ui.text(this, getString(R.string.about_version, BuildConfig.VERSION_NAME,
                Protocol.HOOK_VERSION), 15, Theme.onSurface, Ui.REGULAR));
        TextView license = Ui.text(this, getString(R.string.about_license), 14, Theme.onSurfaceVariant, Ui.REGULAR);
        license.setPadding(0, dp(12), 0, 0);
        body.addView(license);
        Ui.dialog(this, getString(R.string.app_name), body, getString(R.string.about_source), () ->
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(SOURCE_URL))), getString(R.string.close));
    }

    // ------------------------------------------------------------------ export and import

    private void startExport() {
        if (state == null) {
            toast(getString(R.string.status_no_response_hint));
            return;
        }
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/plain").putExtra(Intent.EXTRA_TITLE, "notiflock-protected.txt");
        startActivityForResult(i, REQ_EXPORT);
    }

    private void startImport() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        startActivityForResult(i, REQ_IMPORT);
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try {
            if (request == REQ_EXPORT && state != null) {
                OutputStream out = getContentResolver().openOutputStream(uri, "wt");
                if (out == null) { toast(getString(R.string.file_error)); return; }
                try (OutputStream o = out) {
                    StringBuilder sb = new StringBuilder();
                    for (String e : state.protectedEntries) sb.append(e).append('\n');
                    o.write(sb.toString().getBytes(StandardCharsets.UTF_8));
                }
                toast(getString(R.string.export_done, state.protectedEntries.size()));
            } else if (request == REQ_IMPORT) {
                importFrom(uri);
            }
        } catch (Exception e) {
            toast(getString(R.string.file_error));
        }
    }

    /** Merges the entries of a file into the list. Invalid lines are skipped. */
    private void importFrom(Uri uri) throws Exception {
        InputStream in = getContentResolver().openInputStream(uri);
        if (in == null) {
            toast(getString(R.string.file_error));
            return;
        }
        List<String> entries = new ArrayList<>();
        int invalid = 0;
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty()) continue;
                if (Protocol.parse(line) != null) entries.add(line); else invalid++;
            }
        }
        Bundle extras = new Bundle();
        extras.putStringArray(Protocol.EXTRA_ADD, entries.toArray(new String[0]));
        int skipped = invalid;
        send(Protocol.CMD_IMPORT, extras, (code, data, x) -> {
            onChanged(code, data, x);
            if (code == REPLY_OK && data != null) {
                try {
                    String[] counts = data.split(",");
                    if (counts.length >= 3) {
                        toast(getString(R.string.import_done, Integer.parseInt(counts[0]),
                                Integer.parseInt(counts[2]) + skipped));
                    }
                } catch (NumberFormatException ignored) {
                    // The hook returned an unexpected format; the list is already updated.
                }
            }
        });
    }
}
