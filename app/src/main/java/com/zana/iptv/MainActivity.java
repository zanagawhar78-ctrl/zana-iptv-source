package com.zana.iptv;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.*;
import android.text.InputType;

import androidx.media3.common.MediaItem;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import androidx.media3.ui.AspectRatioFrameLayout;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;

public class MainActivity extends Activity {

    private ExoPlayer player;
    private PlayerView playerView;

    private LinearLayout root, body, channelList;
    private LinearLayout leftPanel;
    private LinearLayout playerPanel;
    private LinearLayout topPanel;

    private EditText playlistInput;
    private TextView status;
    private TextView nowPlaying;

    private final ArrayList<Channel> channels = new ArrayList<>();
    private final ArrayList<Channel> favorites = new ArrayList<>();

    private boolean favoriteMode = false;
    private boolean fullScreen = false;

    private static final int GOLD = Color.rgb(214,173,69);
    private static final int BACKGROUND = Color.rgb(12,16,28);
    private static final int PANEL = Color.rgb(22,29,45);
    private static final int BLUE = Color.rgb(35,95,170);
    private static final int PINK = Color.rgb(190,65,135);

    private static class Channel {
        String name;
        String url;

        Channel(String name, String url) {
            this.name = name;
            this.url = url;
        }
    }

    private int dp(int value) {
        return (int)(value *
            getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        getWindow().addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        );

        player = new ExoPlayer.Builder(this).build();

        buildScreen();
    }

    private TextView makeText(String value, int size) {

        TextView t = new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(Color.WHITE);
        t.setGravity(Gravity.CENTER_VERTICAL);

        return t;
    }

    private Button makeButton(String value) {

        Button b = new Button(this);
        b.setText(value);
        b.setTextColor(Color.WHITE);
        b.setTextSize(12);

        b.setBackgroundTintList(
            android.content.res.ColorStateList.valueOf(BLUE)
        );

        return b;
    }

    private void buildScreen() {

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12),dp(8),dp(12),dp(8));
        root.setBackgroundColor(BACKGROUND);

        setContentView(root);

        // HEADER

        topPanel = new LinearLayout(this);
        topPanel.setOrientation(LinearLayout.VERTICAL);
        root.addView(topPanel);

        TextView title = makeText("ZANA IPTV",27);
        title.setTextColor(GOLD);
        title.setTypeface(null,Typeface.BOLD);

        topPanel.addView(title);

        TextView subtitle = makeText(
            "LIVE TV  |  MOVIES  |  SERIES",12
        );

        topPanel.addView(subtitle);

        // INPUT

        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);

        playlistInput = new EditText(this);
        playlistInput.setSingleLine(true);
        playlistInput.setTextColor(Color.WHITE);
        playlistInput.setHintTextColor(Color.GRAY);
        playlistInput.setHint("Enter M3U playlist URL");
        playlistInput.setTextSize(13);
        playlistInput.setInputType(InputType.TYPE_TEXT_VARIATION_URI);

        inputRow.addView(
            playlistInput,
            new LinearLayout.LayoutParams(0,dp(48),1)
        );

        Button loadButton = makeButton("LOAD");

        inputRow.addView(
            loadButton,
            new LinearLayout.LayoutParams(dp(100),dp(48))
        );

        topPanel.addView(inputRow);

        loadButton.setOnClickListener(v -> loadPlaylist());

        // STATUS

        status = makeText("Welcome to ZANA IPTV",12);
        status.setTextColor(Color.LTGRAY);

        topPanel.addView(status);

        // SCREEN MODE BUTTONS

        LinearLayout modes = new LinearLayout(this);
        modes.setOrientation(LinearLayout.HORIZONTAL);

        Button small = makeButton("SMALL SCREEN");
        Button fit = makeButton("FIT SCREEN");
        Button full = makeButton("FULL SCREEN");

        modes.addView(small,new LinearLayout.LayoutParams(0,dp(45),1));
        modes.addView(fit,new LinearLayout.LayoutParams(0,dp(45),1));
        modes.addView(full,new LinearLayout.LayoutParams(0,dp(45),1));

        topPanel.addView(modes);

        small.setOnClickListener(v -> smallScreen());
        fit.setOnClickListener(v -> fitScreen());
        full.setOnClickListener(v -> fullScreen());

        // MAIN BODY

        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);

        LinearLayout.LayoutParams bodyParams =
            new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1
            );

        bodyParams.topMargin = dp(8);

        root.addView(body,bodyParams);

        // CHANNEL PANEL

        leftPanel = new LinearLayout(this);
        leftPanel.setOrientation(LinearLayout.VERTICAL);
        leftPanel.setBackgroundColor(PANEL);

        body.addView(
            leftPanel,
            new LinearLayout.LayoutParams(dp(260),
                ViewGroup.LayoutParams.MATCH_PARENT)
        );

        TextView channelTitle = makeText("  CHANNEL LIST",17);
        channelTitle.setTextColor(GOLD);

        leftPanel.addView(channelTitle);

        // SEARCH

        EditText search = new EditText(this);
        search.setSingleLine(true);
        search.setTextColor(Color.WHITE);
        search.setHintTextColor(Color.GRAY);
        search.setHint("Search channels...");
        search.setTextSize(13);

        leftPanel.addView(search);

        ScrollView scroll = new ScrollView(this);

        channelList = new LinearLayout(this);
        channelList.setOrientation(LinearLayout.VERTICAL);

        scroll.addView(channelList);

        leftPanel.addView(
            scroll,
            new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,1
            )
        );

        search.addTextChangedListener(
            new android.text.TextWatcher() {

                public void beforeTextChanged(
                    CharSequence s,int start,int count,int after) {}

                public void onTextChanged(
                    CharSequence s,int start,int before,int count) {

                    showChannels(s.toString());
                }

                public void afterTextChanged(
                    android.text.Editable e) {}
            }
        );

        // PLAYER PANEL

        playerPanel = new LinearLayout(this);
        playerPanel.setOrientation(LinearLayout.VERTICAL);
        playerPanel.setBackgroundColor(Color.BLACK);

        LinearLayout.LayoutParams playerParams =
            new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT,1);

        playerParams.leftMargin = dp(10);

        body.addView(playerPanel,playerParams);

        nowPlaying = makeText("  Select a channel to play",15);
        nowPlaying.setTextColor(GOLD);

        playerPanel.addView(nowPlaying);

        playerView = new PlayerView(this);
        playerView.setPlayer(player);
        playerView.setUseController(true);
        playerView.setBackgroundColor(Color.BLACK);
        playerView.setResizeMode(
            AspectRatioFrameLayout.RESIZE_MODE_FIT
        );

        playerPanel.addView(
            playerView,
            new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,1
            )
        );

        TextView footer = makeText(
            "  ZANA IPTV  |  Premium Entertainment",12
        );

        footer.setTextColor(GOLD);
        playerPanel.addView(footer);

        showChannels("");
    }

    // LOAD M3U

    private void loadPlaylist() {

        String address = playlistInput.getText().toString().trim();

        if(address.isEmpty()) {
            status.setText("Enter playlist URL first.");
            return;
        }

        status.setText("Loading playlist...");

        new Thread(() -> {

            HttpURLConnection connection = null;

            try {

                connection = (HttpURLConnection)
                    new URL(address).openConnection();

                connection.setConnectTimeout(15000);
                connection.setReadTimeout(20000);
                connection.setRequestProperty(
                    "User-Agent","ZANA IPTV"
                );

                ArrayList<Channel> loaded = new ArrayList<>();

                try(BufferedReader reader =
                    new BufferedReader(new InputStreamReader(
                        connection.getInputStream()))) {

                    String line;
                    String name = "Channel";

                    while((line = reader.readLine()) != null) {

                        line = line.trim();

                        if(line.startsWith("#EXTINF")) {

                            int comma = line.lastIndexOf(',');

                            name = comma >= 0
                                ? line.substring(comma+1).trim()
                                : "Channel";

                        } else if(!line.isEmpty()
                            && !line.startsWith("#")) {

                            loaded.add(new Channel(name,line));
                            name = "Channel";
                        }
                    }
                }

                runOnUiThread(() -> {

                    channels.clear();
                    channels.addAll(loaded);

                    showChannels("");

                    status.setText(
                        "Loaded " + channels.size() + " channels"
                    );
                });

            } catch(Exception e) {

                runOnUiThread(() ->
                    status.setText("Playlist loading failed.")
                );

            } finally {

                if(connection != null)
                    connection.disconnect();
            }

        }).start();
    }

    // CHANNEL LIST

    private void showChannels(String query) {

        channelList.removeAllViews();

        ArrayList<Channel> source =
            favoriteMode ? favorites : channels;

        for(int i=0;i<source.size();i++) {

            Channel channel = source.get(i);

            if(!channel.name.toLowerCase().contains(
                query.toLowerCase())) continue;

            final Channel selected = channel;

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(8),0,dp(4),0);

            row.setBackgroundTintList(null);
            row.setBackgroundColor(PANEL);

            TextView number = makeText(
                String.format("%02d",i+1),12
            );

            number.setTextColor(GOLD);

            row.addView(number,
                new LinearLayout.LayoutParams(dp(32),dp(48)));

            TextView name = makeText(channel.name,13);

            row.addView(name,
                new LinearLayout.LayoutParams(0,dp(48),1));

            Button star = makeButton(
                favorites.contains(channel) ? "★" : "☆"
            );

            star.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(PANEL)
            );

            row.addView(star,
                new LinearLayout.LayoutParams(dp(48),dp(48)));

            star.setOnClickListener(v -> {

                if(favorites.contains(selected)) {
                    favorites.remove(selected);
                    star.setText("☆");
                } else {
                    favorites.add(selected);
                    star.setText("★");
                }
            });

            row.setFocusable(true);
            row.setClickable(true);

            row.setOnClickListener(v -> play(selected));

            channelList.addView(row,
                new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(48)
                )
            );
        }
    }

    // PLAY CHANNEL

    private void play(Channel channel) {

        try {

            player.setMediaItem(
                MediaItem.fromUri(channel.url)
            );

            player.prepare();
            player.play();

            nowPlaying.setText("  NOW PLAYING: " + channel.name);
            status.setText("Playing: " + channel.name);

        } catch(Exception e) {

            status.setText("Playback error.");
        }
    }

    // SMALL SCREEN

    private void smallScreen() {

        fullScreen = false;

        leftPanel.setVisibility(View.VISIBLE);

        LinearLayout.LayoutParams params =
            (LinearLayout.LayoutParams) playerPanel.getLayoutParams();

        params.width = dp(350);
        params.weight = 0;

        playerPanel.setLayoutParams(params);

        playerView.setResizeMode(
            AspectRatioFrameLayout.RESIZE_MODE_FIT
        );
    }

    // FIT SCREEN

    private void fitScreen() {

        fullScreen = false;

        leftPanel.setVisibility(View.VISIBLE);

        LinearLayout.LayoutParams params =
            (LinearLayout.LayoutParams) playerPanel.getLayoutParams();

        params.width = 0;
        params.weight = 1;

        playerPanel.setLayoutParams(params);

        playerView.setResizeMode(
            AspectRatioFrameLayout.RESIZE_MODE_FIT
        );
    }

    // FULL SCREEN

    private void fullScreen() {

        fullScreen = true;

        leftPanel.setVisibility(View.GONE);

        LinearLayout.LayoutParams params =
            (LinearLayout.LayoutParams) playerPanel.getLayoutParams();

        params.width = 0;
        params.weight = 1;

        playerPanel.setLayoutParams(params);

        playerView.setResizeMode(
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        );
    }

    @Override
    public void onBackPressed() {

        if(fullScreen) {

            fitScreen();

        } else {

            super.onBackPressed();
        }
    }

    @Override
    protected void onStop() {

        super.onStop();

        if(player != null)
            player.pause();
    }

    @Override
    protected void onDestroy() {

        if(player != null)
            player.release();

        super.onDestroy();
    }
}
