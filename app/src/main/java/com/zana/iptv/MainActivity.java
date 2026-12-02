package com.zana.iptv;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import androidx.media3.common.MediaItem;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;

public class MainActivity extends Activity {
    private ExoPlayer player;
    private PlayerView playerView;
    private EditText playlistInput;
    private LinearLayout channelList;
    private TextView status;
    private final ArrayList<Channel> channels = new ArrayList<>();

    private static class Channel {
        final String name, url;
        Channel(String name, String url) { this.name = name; this.url = url; }
    }

    private int dp(int value) {
        return (int)(value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        buildScreen();
        player = new ExoPlayer.Builder(this).build();
        playerView.setPlayer(player);
    }

    private TextView text(String value, int size) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(Color.WHITE);
        return view;
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(12), dp(18), dp(12));
        root.setBackgroundColor(Color.rgb(16,16,16));

        TextView title = text("ZANA IPTV", 27);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(Color.rgb(214,173,69));
        root.addView(title);
        TextView subtitle = text("M3U / M3U8 Player", 13);
        subtitle.setTextColor(Color.LTGRAY);
        root.addView(subtitle);

        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        playlistInput = new EditText(this);
        playlistInput.setSingleLine(true);
        playlistInput.setHint("Paste your M3U playlist URL");
        playlistInput.setTextColor(Color.WHITE);
        playlistInput.setHintTextColor(Color.GRAY);
        playlistInput.setTextSize(14);
        playlistInput.setInputType(android.text.InputType.TYPE_TEXT_VARIATION_URI);
        playlistInput.setImeOptions(EditorInfo.IME_ACTION_GO);
        inputRow.addView(playlistInput, new LinearLayout.LayoutParams(0, dp(52), 1));

        Button load = new Button(this);
        load.setText("LOAD");
        load.setTextColor(Color.BLACK);
        load.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(214,173,69)));
        inputRow.addView(load, new LinearLayout.LayoutParams(dp(110), dp(52)));
        root.addView(inputRow);
        load.setOnClickListener(v -> loadPlaylist());

        status = text("Enter a playlist URL to load your channels.", 13);
        status.setTextColor(Color.LTGRAY);
        root.addView(status);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        bodyParams.topMargin = dp(8);
        root.addView(body, bodyParams);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.rgb(28,28,28));
        channelList = new LinearLayout(this);
        channelList.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(channelList);
        body.addView(scroll, new LinearLayout.LayoutParams(dp(230), ViewGroup.LayoutParams.MATCH_PARENT));

        playerView = new PlayerView(this);
        playerView.setUseController(true);
        playerView.setBackgroundColor(Color.BLACK);
        LinearLayout.LayoutParams playerParams = new LinearLayout.LayoutParams(0,
            ViewGroup.LayoutParams.MATCH_PARENT, 1);
        playerParams.leftMargin = dp(10);
        body.addView(playerView, playerParams);
        setContentView(root);
    }

    private void loadPlaylist() {
        String address = playlistInput.getText().toString().trim();
        if (address.isEmpty()) {
            status.setText("Please enter an M3U URL.");
            return;
        }
        status.setText("Loading playlist...");
        new Thread(() -> {
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection)new URL(address).openConnection();
                connection.setConnectTimeout(15000);
                connection.setReadTimeout(20000);
                connection.setRequestProperty("User-Agent", "ZANA IPTV Android");
                ArrayList<Channel> loaded = new ArrayList<>();
                try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(connection.getInputStream()))) {
                    String line;
                    String name = "Channel";
                    while ((line = reader.readLine()) != null) {
                        line = line.trim();
                        if (line.startsWith("#EXTINF")) {
                            int comma = line.lastIndexOf(',');
                            name = comma >= 0 ? line.substring(comma + 1).trim() : "Channel";
                        } else if (!line.isEmpty() && !line.startsWith("#")) {
                            loaded.add(new Channel(name, line));
                            name = "Channel";
                        }
                    }
                }
                runOnUiThread(() -> {
                    channels.clear();
                    channels.addAll(loaded);
                    channelList.removeAllViews();
                    for (int i = 0; i < channels.size(); i++) addChannel(channels.get(i), i);
                    status.setText("Loaded " + channels.size() + " channels.");
                    if (channels.isEmpty()) status.setText("No channels found. Check the playlist URL.");
                });
            } catch (Exception error) {
                runOnUiThread(() -> status.setText("Unable to load playlist. Check URL and connection."));
            } finally {
                if (connection != null) connection.disconnect();
            }
        }).start();
    }

    private void addChannel(Channel channel, int index) {
        Button item = new Button(this);
        item.setText(channel.name);
        item.setTextColor(Color.WHITE);
        item.setTextSize(12);
        item.setGravity(android.view.Gravity.CENTER_VERTICAL | android.view.Gravity.START);
        item.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Color.rgb(38,38,38)));
        channelList.addView(item, new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        item.setOnClickListener(v -> play(channel));
        if (index == 0) item.setNextFocusUpId(item.getId());
    }

    private void play(Channel channel) {
        try {
            player.setMediaItem(MediaItem.fromUri(channel.url));
            player.prepare();
            player.play();
            status.setText("Playing: " + channel.name);
        } catch (Exception e) {
            status.setText("Could not play this channel.");
        }
    }

    @Override protected void onStop() {
        super.onStop();
        if (player != null) player.pause();
    }

    @Override protected void onDestroy() {
        if (player != null) player.release();
        super.onDestroy();
    }
}
