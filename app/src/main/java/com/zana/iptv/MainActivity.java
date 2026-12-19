package com.zana.iptv;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.*;

import androidx.media3.common.MediaItem;
import androidx.media3.common.ForwardingPlayer;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.LoadControl;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int GOLD = Color.rgb(214, 173, 69);
    private static int BG = Color.rgb(10, 12, 18);
    private static int PANEL = Color.rgb(25, 29, 39);
    private static int ROW = Color.rgb(35, 40, 52);
    private static int TEXT = Color.WHITE;
    private static int MUTED = Color.LTGRAY;
    private static final int FILE_REQUEST = 4102;
    private static final String PREFS = "zana_iptv_settings";

    private ExoPlayer player;
    private Channel currentChannel;
    private PlayerView playerView;
    private LinearLayout root, topPanel, pageContainer, body, leftPanel, channelList;
    private LinearLayout playerPanel, inputHolder, nav;
    private TextView status, nowPlaying, playerFooter, clockText;
    private final Handler clockHandler = new Handler(Looper.getMainLooper());
    private final Runnable clockTick = new Runnable() {
        @Override public void run() {
            if (clockText != null) {
                clockText.setText(new SimpleDateFormat("HH:mm  •  dd/MM/yyyy", Locale.getDefault()).format(new Date()));
                clockText.setVisibility(getPreferences().getBoolean("show_clock", true) ? View.VISIBLE : View.GONE);
            }
            clockHandler.postDelayed(this, 30000L);
        }
    };
    private EditText playlistUrl, xtreamServer, xtreamUser, xtreamPass, searchBox;
    private Spinner groupSpinner;
    private Button m3uUrlTab, m3uFileTab, xtreamTab;
    private String inputMode = "url";
    private boolean fullScreen = false;
    private boolean favoriteMode = false;
    private int retryCount = 0;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final ArrayList<Channel> channels = new ArrayList<>();
    private final ArrayList<Channel> favorites = new ArrayList<>();
    private final ArrayList<String> groups = new ArrayList<>();
    private final Map<String, String> categoryNames = new HashMap<>();
    private String selectedGroup = "All channels";

    private static class Channel {
        final String name, url, group;
        @Override public boolean equals(Object o) { return o instanceof Channel && ((Channel) o).url.equals(url); }
        @Override public int hashCode() { return url.hashCode(); }
        Channel(String name, String url, String group) {
            this.name = name;
            this.url = url;
            this.group = group == null || group.trim().isEmpty() ? "Other" : group.trim();
        }
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LoadControl loadControl = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(15000, 50000, 1500, 3000)
                .build();
        player = new ExoPlayer.Builder(this).setLoadControl(loadControl).build();
        player.addListener(new Player.Listener() {
            @Override public void onPlayerError(PlaybackException error) {
                if (retryCount < 3) {
                    retryCount++;
                    setStatus("Stream interrupted. Reconnecting (" + retryCount + "/3)...");
                    handler.postDelayed(() -> {
                        if (player != null && player.getCurrentMediaItem() != null) {
                            player.prepare();
                            player.play();
                        }
                    }, retryCount * 2000L);
                } else {
                    setStatus("This stream is unavailable. Check the playlist or provider.");
                }
            }
            @Override public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_READY) {
                    retryCount = 0;
                }
            }
        });
        applySavedThemeColors();
        buildScreen();
        loadSavedSettings();
        restoreSavedData();
    }

    private void applySavedThemeColors() {
        boolean light = getPreferences().getBoolean("light_theme", false);
        if (light) {
            BG = Color.rgb(242, 243, 246);
            PANEL = Color.rgb(255, 255, 255);
            ROW = Color.rgb(226, 229, 235);
            TEXT = Color.rgb(28, 30, 35);
            MUTED = Color.rgb(90, 95, 105);
        } else {
            BG = Color.rgb(10, 12, 18);
            PANEL = Color.rgb(25, 29, 39);
            ROW = Color.rgb(35, 40, 52);
            TEXT = Color.WHITE;
            MUTED = Color.LTGRAY;
        }
    }

    private TextView text(String value, int size, int color) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }

    private Button button(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(12);
        b.setTextColor(TEXT);
        b.setAllCaps(false);
        b.setFocusable(true);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(ROW));
        return b;
    }

    private EditText edit(String hint, int type) {
        EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setTextSize(13);
        e.setTextColor(TEXT);
        e.setHintTextColor(MUTED);
        e.setHint(hint);
        e.setInputType(type);
        e.setPadding(dp(10), 0, dp(10), 0);
        e.setBackgroundTintList(android.content.res.ColorStateList.valueOf(GOLD));
        return e;
    }

    private void buildScreen() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(8), dp(4), dp(8), dp(4));
        root.setBackgroundColor(BG);
        setContentView(root);

        topPanel = new LinearLayout(this);
        topPanel.setOrientation(LinearLayout.HORIZONTAL);
        topPanel.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(topPanel, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        TextView title = text("▶  ZANA IPTV", 18, GOLD);
        title.setTypeface(null, Typeface.BOLD);
        topPanel.addView(title, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)));
        clockText = text("", 13, GOLD);
        clockText.setGravity(Gravity.CENTER);
        topPanel.addView(clockText);
        clockHandler.post(clockTick);

        pageContainer = new LinearLayout(this);
        pageContainer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams pageParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        pageParams.topMargin = dp(2);
        root.addView(pageContainer, pageParams);

        nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setGravity(Gravity.CENTER);
        nav.setPadding(dp(8), 0, dp(8), 0);
        topPanel.addView(nav, 1, new LinearLayout.LayoutParams(0, dp(40), 1));
        String[] labels = {"⌂\nHOME", "▣\nLIVE TV", "🎞\nMOVIES", "▤\nSERIES", "+\nADD PLAYLIST", "⚙\nSETTINGS"};
        String[] pages = {"home", "live", "movies", "series", "add", "settings"};
        for (int i = 0; i < labels.length; i++) {
            final String page = pages[i];
            Button b = button(labels[i].replace("\n", " "));
            b.setTextSize(11);
            b.setPadding(0, 0, 0, 0);
            b.setMaxLines(1);
            b.setGravity(Gravity.CENTER);
            nav.addView(b, new LinearLayout.LayoutParams(0, dp(36), 1));
            b.setOnClickListener(v -> showPage(page));
        }

        // Build playlist controls once; they are shown only on the Add Playlist page.
        m3uUrlTab = button("M3U LINK");
        m3uFileTab = button("M3U FILE");
        xtreamTab = button("XTREAM CODES");
        inputHolder = new LinearLayout(this);
        inputHolder.setOrientation(LinearLayout.VERTICAL);
        status = text("Choose a playlist method to load your channels.", 12, MUTED);
        playlistUrl = edit("Paste M3U / M3U8 playlist URL", InputType.TYPE_TEXT_VARIATION_URI);
        buildUrlInputs();
        showPage("home");
    }

    private void showPage(String page) {
        pageContainer.removeAllViews();
        if (topPanel != null && !fullScreen) topPanel.setVisibility(page.equals("home") ? View.GONE : View.VISIBLE);
        if (root != null) root.setBackgroundColor(page.equals("home") ? Color.BLACK : BG);
        if (page.equals("home")) {
            buildHomePage();
            return;
        }
        if (page.equals("home_old")) {
            LinearLayout hero = new LinearLayout(this);
            hero.setOrientation(LinearLayout.VERTICAL);
            hero.setGravity(Gravity.CENTER);
            hero.setBackgroundColor(PANEL);
            TextView logo = text("♛  ZANA", 40, GOLD);
            logo.setGravity(Gravity.CENTER);
            logo.setTypeface(null, Typeface.BOLD);
            hero.addView(logo, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(90)));
            TextView sub = text("IPTV   •   PREMIUM ENTERTAINMENT", 16, TEXT);
            sub.setGravity(Gravity.CENTER);
            hero.addView(sub);
            TextView hint = text("Choose a section from the menu below", 13, MUTED);
            hint.setGravity(Gravity.CENTER);
            hero.addView(hint);
            pageContainer.addView(hero, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else if (page.equals("add")) {
            TextView heading = text("ADD PLAYLIST", 22, GOLD);
            heading.setTypeface(null, Typeface.BOLD);
            pageContainer.addView(heading, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
            LinearLayout tabs = new LinearLayout(this);
            tabs.setOrientation(LinearLayout.HORIZONTAL);
            tabs.addView(m3uUrlTab, new LinearLayout.LayoutParams(0, dp(44), 1));
            tabs.addView(m3uFileTab, new LinearLayout.LayoutParams(0, dp(44), 1));
            tabs.addView(xtreamTab, new LinearLayout.LayoutParams(0, dp(44), 1));
            pageContainer.addView(tabs);
            m3uUrlTab.setOnClickListener(v -> showInputMode("url"));
            m3uFileTab.setOnClickListener(v -> showInputMode("file"));
            xtreamTab.setOnClickListener(v -> showInputMode("xtream"));
            pageContainer.addView(inputHolder, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            pageContainer.addView(status, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
            showInputMode(inputMode);
        } else if (page.equals("live")) {
            buildLivePage();
        } else if (page.equals("settings")) {
            buildSettingsPage();
        } else {
            TextView heading = text(page.equals("movies") ? "MOVIES" : "SERIES", 24, GOLD);
            heading.setTypeface(null, Typeface.BOLD);
            heading.setGravity(Gravity.CENTER);
            pageContainer.addView(heading, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(65)));
            TextView message = text("This section is separate from Live TV. Connect an Xtream playlist that provides VOD data to populate it.", 15, MUTED);
            message.setGravity(Gravity.CENTER);
            message.setPadding(dp(30), dp(10), dp(30), dp(10));
            pageContainer.addView(message, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        }
    }



    private android.graphics.drawable.GradientDrawable rounded(int fill, int stroke, int radiusDp) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radiusDp));
        if (stroke != 0) d.setStroke(dp(1), stroke);
        return d;
    }

    private android.graphics.drawable.StateListDrawable focusBg(android.graphics.drawable.Drawable normal, int radiusDp) {
        android.graphics.drawable.StateListDrawable sl = new android.graphics.drawable.StateListDrawable();
        sl.addState(new int[]{android.R.attr.state_focused}, rounded(Color.argb(70, 214, 173, 69), GOLD, radiusDp));
        sl.addState(new int[]{android.R.attr.state_pressed}, rounded(Color.argb(100, 214, 173, 69), GOLD, radiusDp));
        sl.addState(new int[]{}, normal);
        return sl;
    }

    private LinearLayout.LayoutParams menuLp() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(34));
        p.bottomMargin = dp(3);
        return p;
    }

    private View menuItem(String label, boolean active, Runnable action) {
        TextView t = text(label, 12, active ? Color.BLACK : TEXT);
        t.setPadding(dp(10), 0, dp(8), 0);
        t.setFocusable(true);
        t.setClickable(true);
        t.setBackground(active ? rounded(GOLD, 0, 8) : focusBg(rounded(Color.TRANSPARENT, 0, 8), 8));
        t.setOnClickListener(v -> action.run());
        return t;
    }

    private void addHomeTile(LinearLayout row, String icon, String label, Runnable action) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setFocusable(true);
        tile.setClickable(true);
        tile.setBackground(focusBg(rounded(PANEL, Color.argb(110, 214, 173, 69), 14), 14));
        TextView i = text(icon, 36, GOLD);
        i.setGravity(Gravity.CENTER);
        tile.addView(i, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView l = text(label, 14, TEXT);
        l.setGravity(Gravity.CENTER);
        l.setTypeface(null, Typeface.BOLD);
        tile.addView(l, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        tile.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.leftMargin = dp(4);
        lp.rightMargin = dp(4);
        row.addView(tile, lp);
    }

    private void goSearch(String query) {
        favoriteMode = false;
        showPage("live");
        if (searchBox != null) searchBox.setText(query);
    }

    private LinearLayout.LayoutParams menuLp2() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(28));
        p.bottomMargin = dp(2);
        return p;
    }

    private TextView headerIcon(String icon, Runnable action) {
        TextView t = text(icon, 17, GOLD);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(10), 0, dp(10), 0);
        t.setFocusable(true);
        t.setClickable(true);
        t.setBackground(focusBg(rounded(Color.TRANSPARENT, 0, 8), 8));
        t.setOnClickListener(v -> action.run());
        return t;
    }

    private void addActionButton(LinearLayout row, String label, Runnable action) {
        TextView b = text(label, 12, TEXT);
        b.setGravity(Gravity.CENTER);
        b.setTypeface(null, Typeface.BOLD);
        b.setFocusable(true);
        b.setClickable(true);
        b.setBackground(focusBg(rounded(PANEL, Color.argb(160, 214, 173, 69), 10), 10));
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.leftMargin = dp(4);
        lp.rightMargin = dp(4);
        row.addView(b, lp);
    }

    private void openSearch() {
        favoriteMode = false;
        showPage("live");
        if (searchBox != null) searchBox.requestFocus();
    }

    private void openPlaylist(String mode) {
        showPage("add");
        showInputMode(mode);
    }

    private void showAbout() {
        new android.app.AlertDialog.Builder(this)
                .setTitle("ZANA IPTV")
                .setMessage("Version 1.0  -  Live TV, Movies and Series")
                .setPositiveButton("OK", null).show();
    }

    private void buildHomePageClassic() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        pageContainer.addView(wrap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // ---------- Header ----------
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(4), 0, dp(4), 0);
        TextView logo = text("♛  ZANA IPTV", 20, GOLD);
        logo.setTypeface(null, Typeface.BOLD);
        header.addView(logo, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        header.addView(headerIcon("🔍", () -> openSearch()), ip);
        header.addView(headerIcon("⚙", () -> showPage("settings")), ip);
        header.addView(headerIcon("🔔", () -> Toast.makeText(this, "No notifications", Toast.LENGTH_SHORT).show()), ip);
        View divider = new View(this);
        divider.setBackgroundColor(Color.argb(120, 214, 173, 69));
        LinearLayout.LayoutParams dv = new LinearLayout.LayoutParams(dp(1), dp(24));
        dv.leftMargin = dp(6);
        dv.rightMargin = dp(8);
        header.addView(divider, dv);
        LinearLayout clockBox = new LinearLayout(this);
        clockBox.setOrientation(LinearLayout.VERTICAL);
        clockBox.setGravity(Gravity.CENTER);
        final TextView homeTime = text("", 14, TEXT);
        homeTime.setTypeface(null, Typeface.BOLD);
        homeTime.setGravity(Gravity.CENTER);
        final TextView homeDate = text("", 9, MUTED);
        homeDate.setGravity(Gravity.CENTER);
        clockBox.addView(homeTime);
        clockBox.addView(homeDate);
        clockBox.setVisibility(getPreferences().getBoolean("show_clock", true) ? View.VISIBLE : View.GONE);
        header.addView(clockBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        final Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            if (!homeTime.isAttachedToWindow()) return;
            Date now = new Date();
            homeTime.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(now));
            homeDate.setText(new SimpleDateFormat("EEE, dd MMM", Locale.getDefault()).format(now));
            clockHandler.postDelayed(tick[0], 30000L);
        };
        clockBox.post(tick[0]);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44));
        hp.bottomMargin = dp(4);
        wrap.addView(header, hp);

        // ---------- Main ----------
        LinearLayout main = new LinearLayout(this);
        main.setOrientation(LinearLayout.HORIZONTAL);
        wrap.addView(main, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        // Left menu
        LinearLayout menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding(dp(6), dp(6), dp(6), dp(6));
        ScrollView menuScroll = new ScrollView(this);
        menuScroll.setVerticalScrollBarEnabled(false);
        menuScroll.setBackground(rounded(PANEL, Color.argb(110, 214, 173, 69), 12));
        menuScroll.addView(menu);
        main.addView(menuScroll, new LinearLayout.LayoutParams(dp(130), ViewGroup.LayoutParams.MATCH_PARENT));
        menu.addView(menuItem("🏠  Home", true, () -> showPage("home")), menuLp2());
        menu.addView(menuItem("📺  Live TV", false, () -> { favoriteMode = false; showPage("live"); }), menuLp2());
        menu.addView(menuItem("🎬  Movies", false, () -> showPage("movies")), menuLp2());
        menu.addView(menuItem("🎞  Series", false, () -> showPage("series")), menuLp2());
        menu.addView(menuItem("⭐  Favorites", false, () -> { favoriteMode = true; showPage("live"); }), menuLp2());
        menu.addView(menuItem("🕘  Recent", false, () -> Toast.makeText(this, "Recent: coming soon", Toast.LENGTH_SHORT).show()), menuLp2());
        menu.addView(menuItem("🔍  Search", false, () -> openSearch()), menuLp2());
        menu.addView(menuItem("📋  Playlist", false, () -> showPage("add")), menuLp2());
        menu.addView(menuItem("⚙  Settings", false, () -> showPage("settings")), menuLp2());

        // Right side
        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        rp.leftMargin = dp(8);
        main.addView(right, rp);

        // Banner (put your own image at app/src/main/res/drawable/banner.jpg)
        FrameLayout banner = new FrameLayout(this);
        android.graphics.drawable.GradientDrawable bannerBg = new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Color.rgb(20, 15, 6), Color.rgb(85, 63, 16), Color.rgb(20, 15, 6)});
        bannerBg.setCornerRadius(dp(14));
        bannerBg.setStroke(dp(1), GOLD);
        banner.setBackground(bannerBg);
        banner.setClipToOutline(true);
        int bannerRes = getResources().getIdentifier("banner", "drawable", getPackageName());
        if (bannerRes != 0) {
            ImageView img = new ImageView(this);
            img.setScaleType(ImageView.ScaleType.CENTER_CROP);
            img.setImageResource(bannerRes);
            banner.addView(img, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            LinearLayout bt = new LinearLayout(this);
            bt.setOrientation(LinearLayout.VERTICAL);
            bt.setGravity(Gravity.CENTER);
            TextView crown = text("♛", 20, GOLD);
            crown.setGravity(Gravity.CENTER);
            bt.addView(crown);
            TextView bTitle = text("ZANA IPTV", 28, GOLD);
            bTitle.setTypeface(null, Typeface.BOLD);
            bTitle.setGravity(Gravity.CENTER);
            bt.addView(bTitle);
            TextView bSub = text("Enjoy Your Favorite Channels Anytime ...", 12, Color.WHITE);
            bSub.setGravity(Gravity.CENTER);
            bt.addView(bSub);
            banner.addView(bt, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        right.addView(banner, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.15f));

        // Big tiles
        LinearLayout tiles = new LinearLayout(this);
        tiles.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        tp.topMargin = dp(8);
        right.addView(tiles, tp);
        addHomeTile(tiles, "📺", "Live TV", () -> { favoriteMode = false; showPage("live"); });
        addHomeTile(tiles, "🎬", "Movies", () -> showPage("movies"));
        addHomeTile(tiles, "🎞", "Series", () -> showPage("series"));
        addHomeTile(tiles, "⭐", "Favorites", () -> { favoriteMode = true; showPage("live"); });

        // Bottom action buttons
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40));
        ap.topMargin = dp(8);
        right.addView(actions, ap);
        addActionButton(actions, "📄  M3U File", () -> openPlaylist("file"));
        addActionButton(actions, "🔗  M3U URL", () -> openPlaylist("url"));
        addActionButton(actions, "🗄  Xtream Codes", () -> openPlaylist("xtream"));
        addActionButton(actions, "ℹ  About", () -> showAbout());
    }

    private static final int IMG_W = 1672, IMG_H = 941;

    private void addSpot(FrameLayout box, ArrayList<View> spots, ArrayList<int[]> rects,
                         int x1, int y1, int x2, int y2, Runnable action) {
        View v = new View(this);
        v.setFocusable(true);
        v.setClickable(true);
        v.setBackground(focusBg(rounded(Color.TRANSPARENT, 0, 10), 10));
        v.setOnClickListener(vv -> action.run());
        box.addView(v, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        spots.add(v);
        rects.add(new int[]{x1, y1, x2, y2});
    }

    private void buildHomePage() {
        final int res = getResources().getIdentifier("home_bg", "drawable", getPackageName());
        if (res == 0) { buildHomePageClassic(); return; }
        final ArrayList<View> spots = new ArrayList<>();
        final ArrayList<int[]> rects = new ArrayList<>();
        final ImageView bg = new ImageView(this);
        bg.setScaleType(ImageView.ScaleType.FIT_XY);
        bg.setImageResource(res);

        final TextView timeView = text("", 14, Color.WHITE);
        timeView.setTypeface(null, Typeface.BOLD);
        timeView.setGravity(Gravity.CENTER);
        final TextView dateView = text("", 9, Color.WHITE);
        dateView.setGravity(Gravity.CENTER);
        final LinearLayout clockCover = new LinearLayout(this);
        clockCover.setOrientation(LinearLayout.VERTICAL);
        clockCover.setGravity(Gravity.CENTER);
        clockCover.setBackgroundColor(Color.BLACK);
        clockCover.addView(timeView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        clockCover.addView(dateView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final float[] lastScale = new float[]{0f};

        final FrameLayout box = new FrameLayout(this) {
            @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
                int w = r - l, h = b - t;
                float sc = Math.min(w / (float) IMG_W, h / (float) IMG_H);
                int iw = (int) (IMG_W * sc), ih = (int) (IMG_H * sc);
                int ox = (w - iw) / 2, oy = (h - ih) / 2;
                bg.layout(ox, oy, ox + iw, oy + ih);
                for (int i = 0; i < spots.size(); i++) {
                    int[] q = rects.get(i);
                    spots.get(i).layout(ox + (int) (q[0] * sc), oy + (int) (q[1] * sc),
                            ox + (int) (q[2] * sc), oy + (int) (q[3] * sc));
                }
                clockCover.layout(ox + (int) (1518 * sc), oy + (int) (26 * sc),
                        ox + (int) (1656 * sc), oy + (int) (98 * sc));
                if (Math.abs(lastScale[0] - sc) > 0.001f) {
                    lastScale[0] = sc;
                    final float fsc = sc;
                    post(() -> {
                        timeView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 30 * fsc);
                        dateView.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 17 * fsc);
                    });
                }
            }
        };
        box.setBackgroundColor(Color.BLACK);
        box.addView(bg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        box.addView(clockCover, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Header icons
        addSpot(box, spots, rects, 1165, 22, 1240, 98, () -> openSearch());
        addSpot(box, spots, rects, 1300, 22, 1375, 98, () -> showPage("settings"));
        addSpot(box, spots, rects, 1425, 22, 1495, 98, () -> Toast.makeText(this, "No notifications", Toast.LENGTH_SHORT).show());
        // Left menu
        addSpot(box, spots, rects, 5, 163, 291, 238, () -> showPage("home"));
        addSpot(box, spots, rects, 5, 250, 291, 322, () -> { favoriteMode = false; showPage("live"); });
        addSpot(box, spots, rects, 5, 325, 291, 397, () -> showPage("movies"));
        addSpot(box, spots, rects, 5, 400, 291, 472, () -> showPage("series"));
        addSpot(box, spots, rects, 5, 475, 291, 547, () -> { favoriteMode = true; showPage("live"); });
        addSpot(box, spots, rects, 5, 549, 291, 620, () -> Toast.makeText(this, "Recent: coming soon", Toast.LENGTH_SHORT).show());
        addSpot(box, spots, rects, 5, 623, 291, 695, () -> openSearch());
        addSpot(box, spots, rects, 5, 697, 291, 768, () -> showPage("add"));
        addSpot(box, spots, rects, 5, 770, 291, 840, () -> showPage("settings"));
        // Big tiles
        addSpot(box, spots, rects, 320, 543, 634, 758, () -> { favoriteMode = false; showPage("live"); });
        addSpot(box, spots, rects, 658, 543, 971, 758, () -> showPage("movies"));
        addSpot(box, spots, rects, 995, 543, 1308, 758, () -> showPage("series"));
        addSpot(box, spots, rects, 1332, 543, 1644, 758, () -> { favoriteMode = true; showPage("live"); });
        // Bottom buttons
        addSpot(box, spots, rects, 320, 788, 632, 888, () -> openPlaylist("file"));
        addSpot(box, spots, rects, 657, 788, 970, 888, () -> openPlaylist("url"));
        addSpot(box, spots, rects, 995, 788, 1308, 888, () -> openPlaylist("xtream"));
        addSpot(box, spots, rects, 1332, 788, 1644, 888, () -> showAbout());

        final Runnable[] tick = new Runnable[1];
        tick[0] = () -> {
            if (!box.isAttachedToWindow()) return;
            Date now = new Date();
            boolean show = getPreferences().getBoolean("show_clock", true);
            timeView.setText(show ? new SimpleDateFormat("HH:mm", Locale.ENGLISH).format(now) : "");
            dateView.setText(show ? new SimpleDateFormat("EEE, MMM d", Locale.ENGLISH).format(now) : "");
            clockHandler.postDelayed(tick[0], 15000L);
        };
        box.post(tick[0]);
        pageContainer.addView(box, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void buildSettingsPage() {
        TextView heading = text("SETTINGS  /  ڕێکخستنەکان", 23, GOLD);
        heading.setTypeface(null, Typeface.BOLD);
        pageContainer.addView(heading, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(58)));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(8), dp(16), dp(8));
        row.setBackgroundColor(PANEL);
        pageContainer.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(66)));

        TextView label = text("پیشاندانی کاتژمێر و بەروار لە سەرەوەی ئەپ", 15, TEXT);
        row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        Switch clockSwitch = new Switch(this);
        clockSwitch.setText("ON / OFF");
        clockSwitch.setTextColor(GOLD);
        boolean showClock = getPreferences().getBoolean("show_clock", true);
        clockSwitch.setChecked(showClock);
        row.addView(clockSwitch);
        clockSwitch.setOnCheckedChangeListener((button, checked) -> {
            getPreferences().edit().putBoolean("show_clock", checked).apply();
            if (clockText != null) clockText.setVisibility(checked ? View.VISIBLE : View.GONE);
        });

        LinearLayout themeRow = new LinearLayout(this);
        themeRow.setOrientation(LinearLayout.HORIZONTAL);
        themeRow.setGravity(Gravity.CENTER_VERTICAL);
        themeRow.setPadding(dp(16), dp(8), dp(16), dp(8));
        themeRow.setBackgroundColor(PANEL);
        LinearLayout.LayoutParams themeParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(66));
        themeParams.topMargin = dp(10);
        pageContainer.addView(themeRow, themeParams);

        TextView themeLabel = text("شێوازی ڕەنگی ئەپ  /  Light - Dark", 15, TEXT);
        themeRow.addView(themeLabel, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1));
        Switch themeSwitch = new Switch(this);
        themeSwitch.setText("LIGHT");
        themeSwitch.setTextColor(GOLD);
        themeSwitch.setChecked(getPreferences().getBoolean("light_theme", false));
        themeRow.addView(themeSwitch);
        themeSwitch.setOnCheckedChangeListener((button, checked) -> {
            getPreferences().edit().putBoolean("light_theme", checked).apply();
            recreate();
        });

        TextView note = text("کاتژمێر بە شێوەی 24 کاتژمێر نیشان دەدرێت. دەتوانیت لێرە پیشاندانی بکوژێنیتەوە یان بیکەیتەوە.", 13, MUTED);
        note.setGravity(Gravity.TOP | Gravity.START);
        note.setPadding(dp(4), dp(18), dp(4), dp(4));
        pageContainer.addView(note, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(80)));
    }

    private void buildLivePage() {
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        pageContainer.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        leftPanel = new LinearLayout(this);
        leftPanel.setOrientation(LinearLayout.VERTICAL);
        leftPanel.setPadding(dp(6), dp(4), dp(6), dp(4));
        leftPanel.setBackgroundColor(PANEL);
        body.addView(leftPanel, new LinearLayout.LayoutParams(dp(235),
                ViewGroup.LayoutParams.MATCH_PARENT));
        TextView channelTitle = text("LIVE CHANNELS", 9, GOLD);
        leftPanel.addView(channelTitle, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(14)));
        searchBox = edit("Search channels...", InputType.TYPE_CLASS_TEXT);
        searchBox.setTextSize(9);
        leftPanel.addView(searchBox, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(20)));
        groupSpinner = new Spinner(this);
        leftPanel.addView(groupSpinner, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(20)));
        groupSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (position >= 0 && position < groups.size()) {
                    selectedGroup = groups.get(position);
                    refreshChannels();
                }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
        ArrayAdapter<String> groupAdapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, groups);
        groupAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        groupSpinner.setAdapter(groupAdapter);
        Button favoritesButton = button(favoriteMode ? "★  ALL CHANNELS" : "☆  FAVORITES");
        leftPanel.addView(favoritesButton, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(36)));
        favoritesButton.setOnClickListener(v -> {
            favoriteMode = !favoriteMode;
            favoritesButton.setText(favoriteMode ? "★  ALL CHANNELS" : "☆  FAVORITES");
            refreshChannels();
        });
        ScrollView scroll = new ScrollView(this);
        channelList = new LinearLayout(this);
        channelList.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(channelList);
        leftPanel.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        searchBox.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { refreshChannels(); }
            @Override public void afterTextChanged(android.text.Editable s) { }
        });
        playerPanel = new LinearLayout(this);
        playerPanel.setOrientation(LinearLayout.VERTICAL);
        playerPanel.setBackgroundColor(Color.BLACK);
        LinearLayout.LayoutParams playerParams = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1);
        playerParams.leftMargin = dp(8);
        body.addView(playerPanel, playerParams);
        nowPlaying = text("Select a channel to play", 12, GOLD);
        playerPanel.addView(nowPlaying, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(22)));
        playerView = new PlayerView(this);
        playerView.setPlayer(createControllerPlayer());
        playerView.setUseController(true);
        playerView.setFullscreenButtonClickListener(isFs -> {
            if (fullScreen) exitFullScreen(); else enterFullScreen();
        });
        playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);
        playerView.setBackgroundColor(Color.BLACK);
        playerPanel.addView(playerView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        playerFooter = text("ZANA IPTV  |  Premium Entertainment", 11, GOLD);
        playerFooter.setVisibility(View.GONE);
        playerPanel.addView(playerFooter, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(26)));
        refreshChannels();
    }

    private void buildUrlInputs() {
        inputHolder.removeAllViews();
        playlistUrl = edit("Paste M3U / M3U8 playlist URL", InputType.TYPE_TEXT_VARIATION_URI);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        playlistUrl.setText(getPreferences().getString("m3u_url", ""));
        row.addView(playlistUrl, new LinearLayout.LayoutParams(0, dp(48), 1));
        Button load = button("LOAD");
        load.setBackgroundTintList(android.content.res.ColorStateList.valueOf(GOLD));
        load.setTextColor(Color.BLACK);
        row.addView(load, new LinearLayout.LayoutParams(dp(92), dp(48)));
        inputHolder.addView(row);
        load.setOnClickListener(v -> {
            String url = playlistUrl.getText().toString().trim();
            if (url.isEmpty()) { setStatus("Enter your M3U URL."); return; }
            getPreferences().edit().putString("m3u_url", url).apply();
            loadM3uFromUrl(url);
        });
    }

    private void buildFileInputs() {
        inputHolder.removeAllViews();
        TextView info = text("Select an M3U or M3U8 file from your device.", 13, TEXT);
        inputHolder.addView(info);
        Button choose = button("CHOOSE PLAYLIST FILE");
        choose.setBackgroundTintList(android.content.res.ColorStateList.valueOf(GOLD));
        choose.setTextColor(Color.BLACK);
        inputHolder.addView(choose, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        choose.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.setType("*/*");
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(intent, FILE_REQUEST);
        });
    }

    private void buildXtreamInputs() {
        inputHolder.removeAllViews();
        xtreamServer = edit("Server URL (http://example.com:8080)", InputType.TYPE_TEXT_VARIATION_URI);
        xtreamUser = edit("Username", InputType.TYPE_CLASS_TEXT);
        xtreamPass = edit("Password", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        inputHolder.addView(xtreamServer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        inputHolder.addView(xtreamUser, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        inputHolder.addView(xtreamPass, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        Button connect = button("CONNECT XTREAM");
        connect.setBackgroundTintList(android.content.res.ColorStateList.valueOf(GOLD));
        connect.setTextColor(Color.BLACK);
        inputHolder.addView(connect, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46)));
        connect.setOnClickListener(v -> {
            String server = xtreamServer.getText().toString().trim();
            String user = xtreamUser.getText().toString().trim();
            String pass = xtreamPass.getText().toString().trim();
            if (server.isEmpty() || user.isEmpty() || pass.isEmpty()) {
                setStatus("Enter server URL, username and password.");
                return;
            }
            getPreferences().edit().putString("xt_server", server)
                    .putString("xt_user", user).putString("xt_pass", pass).apply();
            loadXtream(server, user, pass);
        });
    }

    private void showInputMode(String mode) {
        inputMode = mode;
        m3uUrlTab.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                mode.equals("url") ? GOLD : ROW));
        m3uFileTab.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                mode.equals("file") ? GOLD : ROW));
        xtreamTab.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                mode.equals("xtream") ? GOLD : ROW));
        m3uUrlTab.setTextColor(mode.equals("url") ? Color.BLACK : Color.WHITE);
        m3uFileTab.setTextColor(mode.equals("file") ? Color.BLACK : Color.WHITE);
        xtreamTab.setTextColor(mode.equals("xtream") ? Color.BLACK : Color.WHITE);
        if (mode.equals("url")) buildUrlInputs();
        else if (mode.equals("file")) buildFileInputs();
        else buildXtreamInputs();
    }

    private SharedPreferences getPreferences() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    private void loadSavedSettings() {
        SharedPreferences p = getPreferences();
        if (p.contains("m3u_url") && playlistUrl != null) playlistUrl.setText(p.getString("m3u_url", ""));
    }

    private void saveFavorites() {
        try {
            JSONArray a = new JSONArray();
            for (Channel c : favorites) {
                JSONObject o = new JSONObject();
                o.put("n", c.name); o.put("u", c.url); o.put("g", c.group);
                a.put(o);
            }
            getPreferences().edit().putString("fav_json", a.toString()).apply();
        } catch (Exception ignored) { }
    }

    private void saveChannelsCache() {
        final ArrayList<Channel> snapshot = new ArrayList<>(channels);
        executor.execute(() -> {
            try {
                JSONArray a = new JSONArray();
                for (Channel c : snapshot) {
                    JSONObject o = new JSONObject();
                    o.put("n", c.name); o.put("u", c.url); o.put("g", c.group);
                    a.put(o);
                }
                try (java.io.FileOutputStream out = openFileOutput("channels_cache.json", MODE_PRIVATE)) {
                    out.write(a.toString().getBytes(StandardCharsets.UTF_8));
                }
            } catch (Exception ignored) { }
        });
    }

    private ArrayList<Channel> readChannelsCache() {
        ArrayList<Channel> loaded = new ArrayList<>();
        try (InputStream in = openFileInput("channels_cache.json")) {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            JSONArray a = new JSONArray(new String(bos.toByteArray(), StandardCharsets.UTF_8));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                loaded.add(new Channel(o.getString("n"), o.getString("u"), o.optString("g", "Other")));
            }
        } catch (Exception ignored) { }
        return loaded;
    }

    private void restoreSavedData() {
        try {
            String fav = getPreferences().getString("fav_json", null);
            if (fav != null) {
                JSONArray a = new JSONArray(fav);
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    favorites.add(new Channel(o.getString("n"), o.getString("u"), o.optString("g", "Other")));
                }
            }
        } catch (Exception ignored) { }
        ArrayList<Channel> cached = readChannelsCache();
        if (!cached.isEmpty()) {
            applyChannels(cached, "saved playlist");
        }
    }

    private void setStatus(String message) {
        if (status != null) status.setText(message);
    }

    private void loadM3uFromUrl(String address) {
        setStatus("Loading M3U playlist...");
        executor.execute(() -> {
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(address).openConnection();
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(30000);
                connection.setRequestProperty("User-Agent", "ZANA IPTV Android");
                ArrayList<Channel> loaded = parseM3u(connection.getInputStream());
                runOnUiThread(() -> applyChannels(loaded, "M3U URL"));
            } catch (Exception e) {
                runOnUiThread(() -> setStatus("Unable to load playlist. Check URL and internet."));
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    private ArrayList<Channel> parseM3u(InputStream stream) throws Exception {
        ArrayList<Channel> loaded = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line, name = "Channel", group = "Other";
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.startsWith("#EXTINF")) {
                    int comma = line.lastIndexOf(',');
                    name = comma >= 0 ? line.substring(comma + 1).trim() : "Channel";
                    group = "Other";
                    int g = line.indexOf("group-title=\"");
                    if (g >= 0) {
                        int start = g + 13;
                        int end = line.indexOf('"', start);
                        if (end > start) group = line.substring(start, end);
                    }
                    int tvg = line.indexOf("tvg-name=\"");
                    if (tvg >= 0) {
                        int start = tvg + 10;
                        int end = line.indexOf('"', start);
                        if (end > start) name = line.substring(start, end);
                    }
                } else if (!line.isEmpty() && !line.startsWith("#")) {
                    loaded.add(new Channel(name, line, group));
                    name = "Channel";
                    group = "Other";
                }
            }
        }
        return loaded;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == FILE_REQUEST && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            setStatus("Reading playlist file...");
            executor.execute(() -> {
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in == null) throw new Exception("File cannot be opened");
                    ArrayList<Channel> loaded = parseM3u(in);
                    runOnUiThread(() -> applyChannels(loaded, "M3U file"));
                } catch (Exception e) {
                    runOnUiThread(() -> setStatus("Could not read this playlist file."));
                }
            });
        }
    }

    private void loadXtream(String server, String user, String pass) {
        setStatus("Connecting to Xtream Codes...");
        executor.execute(() -> {
            HttpURLConnection connection = null;
            try {
                String base = server.replaceAll("/+$", "");
                String credentials = "?username=" + URLEncoder.encode(user, "UTF-8")
                        + "&password=" + URLEncoder.encode(pass, "UTF-8");
                String categoriesApi = base + "/player_api.php" + credentials + "&action=get_live_categories";
                HttpURLConnection categoriesConnection = (HttpURLConnection) new URL(categoriesApi).openConnection();
                categoriesConnection.setConnectTimeout(15000);
                categoriesConnection.setReadTimeout(20000);
                try (BufferedReader categoryReader = new BufferedReader(new InputStreamReader(
                        categoriesConnection.getInputStream(), StandardCharsets.UTF_8))) {
                    StringBuilder categoryJson = new StringBuilder();
                    String categoryLine;
                    while ((categoryLine = categoryReader.readLine()) != null) categoryJson.append(categoryLine);
                    JSONArray categoryArray = new JSONArray(categoryJson.toString());
                    synchronized (categoryNames) {
                        categoryNames.clear();
                        for (int c = 0; c < categoryArray.length(); c++) {
                            JSONObject category = categoryArray.getJSONObject(c);
                            categoryNames.put(category.optString("category_id", ""),
                                    category.optString("category_name", "Live TV"));
                        }
                    }
                } finally {
                    categoriesConnection.disconnect();
                }
                String api = base + "/player_api.php" + credentials + "&action=get_live_streams";
                connection = (HttpURLConnection) new URL(api).openConnection();
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(30000);
                connection.setRequestProperty("User-Agent", "ZANA IPTV Android");
                StringBuilder json = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(
                        connection.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = r.readLine()) != null) json.append(line);
                }
                JSONArray array = new JSONArray(json.toString());
                ArrayList<Channel> loaded = new ArrayList<>();
                for (int i = 0; i < array.length(); i++) {
                    JSONObject item = array.getJSONObject(i);
                    String id = item.optString("stream_id", "");
                    String name = item.optString("name", "Channel " + (i + 1));
                    String catId = item.optString("category_id", "");
                    String group;
                    synchronized (categoryNames) { group = categoryNames.containsKey(catId) ? categoryNames.get(catId) : "Live TV"; }
                    String ext = item.optString("container_extension", "ts");
                    if (ext.isEmpty()) ext = "ts";
                    if (!id.isEmpty()) {
                        String streamUrl = base + "/live/" + URLEncoder.encode(user, "UTF-8")
                                + "/" + URLEncoder.encode(pass, "UTF-8") + "/" + id + "." + ext;
                        loaded.add(new Channel(name, streamUrl, group));
                    }
                }
                runOnUiThread(() -> applyChannels(loaded, "Xtream Codes"));
            } catch (Exception e) {
                runOnUiThread(() -> setStatus("Xtream connection failed. Check your details/provider."));
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }

    private void applyChannels(ArrayList<Channel> loaded, String source) {
        channels.clear();
        channels.addAll(loaded);
        favoriteMode = false;
        groups.clear();
        groups.add("All channels");
        LinkedHashSet<String> distinct = new LinkedHashSet<>();
        for (Channel c : channels) distinct.add(c.group);
        groups.addAll(distinct);
        selectedGroup = "All channels";
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, groups);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        if (groupSpinner != null) groupSpinner.setAdapter(adapter);
        refreshChannels();
        setStatus(loaded.size() + " channels loaded from " + source + ".");
        if (!"saved playlist".equals(source)) saveChannelsCache();
        if (loaded.isEmpty()) setStatus("No channels found. Check your playlist/provider.");
    }

    private void refreshChannels() {
        if (channelList == null) return;
        channelList.removeAllViews();
        String query = searchBox == null ? "" : searchBox.getText().toString().toLowerCase();
        ArrayList<Channel> source = favoriteMode ? favorites : channels;
        int shown = 0;
        for (Channel c : source) {
            if (!c.name.toLowerCase().contains(query)) continue;
            if (!favoriteMode && !"All channels".equals(selectedGroup) && !c.group.equals(selectedGroup)) continue;
            final Channel selected = c;
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(5), 0, dp(3), 0);
            row.setBackgroundColor(ROW);
            TextView name = text(c.name, 11, TEXT);
            name.setClickable(true);
            name.setFocusable(true);
            name.setOnClickListener(v -> play(selected));
            row.addView(name, new LinearLayout.LayoutParams(0, dp(34), 1));
            Button star = button(favorites.contains(c) ? "★" : "☆");
            star.setTextColor(GOLD);
            star.setPadding(0, 0, 0, 0);
            star.setBackgroundTintList(android.content.res.ColorStateList.valueOf(ROW));
            row.addView(star, new LinearLayout.LayoutParams(dp(34), dp(30)));
            star.setOnClickListener(v -> {
                if (favorites.contains(selected)) favorites.remove(selected);
                else favorites.add(selected);
                saveFavorites();
                refreshChannels();
            });
            row.setFocusable(true);
            row.setClickable(true);
            row.setOnClickListener(v -> play(selected));
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(34));
            rowParams.bottomMargin = dp(2);
            channelList.addView(row, rowParams);
            shown++;
        }
        if (shown == 0) {
            TextView empty = text("No channels to show", 12, MUTED);
            channelList.addView(empty);
        }
    }


    private void play(Channel channel) {
        retryCount = 0;
        currentChannel = channel;
        nowPlaying.setText("LOADING: " + channel.name);

        Toast.makeText(this, "Channel selected: " + channel.name,
                Toast.LENGTH_SHORT).show();

        try {
            if (player == null) {
                throw new IllegalStateException("Player is not initialized");
            }

            player.stop();
            player.setMediaItem(MediaItem.fromUri(channel.url));
            player.prepare();
            player.play();

            nowPlaying.setText("NOW PLAYING: " + channel.name);

        } catch (Exception e) {
            String error = e.getClass().getSimpleName()
                    + ": " + e.getMessage();

            nowPlaying.setText("PLAYBACK ERROR: " + error);

            Toast.makeText(this, "Playback error: " + error,
                    Toast.LENGTH_LONG).show();
        }
    }

    private Player createControllerPlayer() {
        return new ForwardingPlayer(player) {
            @Override public Player.Commands getAvailableCommands() {
                return super.getAvailableCommands().buildUpon()
                        .add(Player.COMMAND_SEEK_TO_NEXT)
                        .add(Player.COMMAND_SEEK_TO_PREVIOUS).build();
            }
            @Override public boolean isCommandAvailable(int command) {
                if (command == Player.COMMAND_SEEK_TO_NEXT || command == Player.COMMAND_SEEK_TO_PREVIOUS) return true;
                return super.isCommandAvailable(command);
            }
            @Override public void seekToNext() { playRelative(1); }
            @Override public void seekToPrevious() { playRelative(-1); }
            @Override public void seekToNextMediaItem() { playRelative(1); }
            @Override public void seekToPreviousMediaItem() { playRelative(-1); }
        };
    }

    private ArrayList<Channel> visibleChannels() {
        String query = searchBox == null ? "" : searchBox.getText().toString().toLowerCase();
        ArrayList<Channel> src = favoriteMode ? favorites : channels;
        ArrayList<Channel> out = new ArrayList<>();
        for (Channel c : src) {
            if (!c.name.toLowerCase().contains(query)) continue;
            if (!favoriteMode && !"All channels".equals(selectedGroup) && !c.group.equals(selectedGroup)) continue;
            out.add(c);
        }
        return out;
    }

    private void playRelative(int delta) {
        runOnUiThread(() -> {
            ArrayList<Channel> list = visibleChannels();
            if (list.isEmpty()) return;
            int idx = currentChannel == null ? -1 : list.indexOf(currentChannel);
            int next = idx < 0 ? 0 : (idx + delta + list.size()) % list.size();
            play(list.get(next));
        });
    }

    private void enterFullScreen() {
        if (fullScreen) return;
        fullScreen = true;
        topPanel.setVisibility(View.GONE);
        nav.setVisibility(View.GONE);
        ((LinearLayout.LayoutParams) pageContainer.getLayoutParams()).topMargin = 0;
        leftPanel.setVisibility(View.GONE);
        nowPlaying.setVisibility(View.GONE);
        playerFooter.setVisibility(View.GONE);
        LinearLayout.LayoutParams bodyParams = (LinearLayout.LayoutParams) body.getLayoutParams();
        bodyParams.height = ViewGroup.LayoutParams.MATCH_PARENT;
        bodyParams.width = ViewGroup.LayoutParams.MATCH_PARENT;
        bodyParams.weight = 0;
        body.setLayoutParams(bodyParams);
        LinearLayout.LayoutParams playerParams = (LinearLayout.LayoutParams) playerPanel.getLayoutParams();
        playerParams.width = ViewGroup.LayoutParams.MATCH_PARENT;
        playerParams.height = ViewGroup.LayoutParams.MATCH_PARENT;
        playerParams.weight = 1;
        playerParams.leftMargin = 0;
        playerPanel.setLayoutParams(playerParams);
        root.setPadding(0, 0, 0, 0);
        playerView.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    private void exitFullScreen() {
        if (!fullScreen) return;
        fullScreen = false;
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        root.setPadding(dp(8), dp(4), dp(8), dp(4));
        topPanel.setVisibility(View.VISIBLE);
        nav.setVisibility(View.VISIBLE);
        ((LinearLayout.LayoutParams) pageContainer.getLayoutParams()).topMargin = dp(2);
        leftPanel.setVisibility(View.VISIBLE);
        nowPlaying.setVisibility(View.VISIBLE);
        playerFooter.setVisibility(View.GONE);
        LinearLayout.LayoutParams bodyParams = (LinearLayout.LayoutParams) body.getLayoutParams();
        bodyParams.width = ViewGroup.LayoutParams.MATCH_PARENT;
        bodyParams.height = 0;
        bodyParams.weight = 1;
        body.setLayoutParams(bodyParams);
        LinearLayout.LayoutParams playerParams = (LinearLayout.LayoutParams) playerPanel.getLayoutParams();
        playerParams.width = 0;
        playerParams.height = ViewGroup.LayoutParams.MATCH_PARENT;
        playerParams.weight = 1;
        playerParams.leftMargin = dp(8);
        playerPanel.setLayoutParams(playerParams);
    }

    @Override
    public void onBackPressed() {
        if (fullScreen) {
            exitFullScreen();
        } else if (player != null && player.isPlaying()) {
            player.pause();
            super.onBackPressed();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (player != null) player.pause();
    }

    @Override
    protected void onDestroy() {
        clockHandler.removeCallbacks(clockTick);
        handler.removeCallbacksAndMessages(null);
        executor.shutdownNow();
        if (player != null) player.release();
        super.onDestroy();
    }
}
