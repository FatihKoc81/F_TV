package com.iptvplayer.play;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import javax.net.ssl.HttpsURLConnection;

public final class PlayActivity extends Activity {
    private EditText address;
    private TextView status;
    private PlayerView video;
    private ExoPlayer player;
    private int playlistRequest;
    private static final int MAX_CHAR_COUNT = 512 * 1024;
    private static final int MAX_ENTRIES = 150;
    private static final Uri PRIVACY_POLICY = Uri.parse("https://fk-game-gizlilik.bluechipmunk4.chatgpt.site/f-tv/");

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        final int gap = (int) (16 * getResources().getDisplayMetrics().density);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(gap, gap, gap, gap);
        layout.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(gap + bars.left, gap + bars.top, gap + bars.right, gap + bars.bottom);
            }
            return insets;
        });

        TextView title = new TextView(this);
        title.setText("F TV");
        title.setTextSize(26);
        layout.addView(title);
        TextView notice = new TextView(this);
        notice.setText("F TV yayın sağlamaz. Yalnızca izleme hakkın olan HTTPS yayınlarını veya M3U listelerini ekle.");
        layout.addView(notice);

        address = new EditText(this);
        address.setHint("HTTPS yayın ya da M3U bağlantısı");
        address.setSingleLine(true);
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        layout.addView(address);
        Button play = new Button(this);
        play.setText("Yayını oynat");
        play.setOnClickListener(view -> play(https(address.getText().toString())));
        layout.addView(play);
        Button list = new Button(this);
        list.setText("M3U listesi aç");
        list.setOnClickListener(view -> openPlaylist(https(address.getText().toString())));
        layout.addView(list);
        Button privacy = new Button(this);
        privacy.setText("Gizlilik Politikası");
        privacy.setFocusable(true);
        privacy.setOnClickListener(view -> openPrivacyPolicy());
        layout.addView(privacy);
        status = new TextView(this);
        status.setAccessibilityLiveRegion(TextView.ACCESSIBILITY_LIVE_REGION_POLITE);
        layout.addView(status);
        video = new PlayerView(this);
        video.setContentDescription("Yayın oynatıcı");
        layout.addView(video, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(layout);
        if (Build.VERSION.SDK_INT >= 30) layout.requestApplyInsets();
        play.requestFocus();
    }

    private void openPrivacyPolicy() {
        Intent browser = new Intent(Intent.ACTION_VIEW, PRIVACY_POLICY)
                .addCategory(Intent.CATEGORY_BROWSABLE);
        try {
            startActivity(browser);
        } catch (ActivityNotFoundException | SecurityException ignored) {
            new AlertDialog.Builder(this)
                    .setTitle("Gizlilik Politikası")
                    .setMessage("Bu cihazda bağlantıyı açan bir tarayıcı bulunamadı. Politikayı başka bir cihazda açabilirsin:\n\n" + PRIVACY_POLICY)
                    .setPositiveButton("Kapat", null)
                    .show();
        }
    }

    private static Uri https(String input) {
        if (input == null || input.length() > 4096) return null;
        try {
            Uri u = Uri.parse(input.trim());
            if (!"https".equalsIgnoreCase(u.getScheme()) || u.getHost() == null
                    || u.getHost().isEmpty() || u.getUserInfo() != null) return null;
            return u;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void play(Uri uri) {
        if (uri == null) { status.setText("Geçerli bir HTTPS bağlantısı gir."); return; }
        if (player == null) {
            player = new ExoPlayer.Builder(this).build();
            video.setPlayer(player);
            player.addListener(new Player.Listener() {
                @Override public void onPlayerError(PlaybackException ignored) {
                    status.setText("Yayın açılamadı. Bağlantıyı ve yayın iznini kontrol et.");
                }
            });
        }
        player.setMediaItem(MediaItem.fromUri(uri));
        player.prepare();
        player.play();
        status.setText("");
        video.requestFocus();
    }

    private void openPlaylist(Uri uri) {
        if (uri == null) { status.setText("Geçerli bir HTTPS liste bağlantısı gir."); return; }
        final int request = ++playlistRequest;
        status.setText("Liste yükleniyor…");
        new Thread(() -> {
            ArrayList<String> names = new ArrayList<>();
            ArrayList<Uri> links = new ArrayList<>();
            HttpsURLConnection conn = null;
            try {
                conn = (HttpsURLConnection) new URL(uri.toString()).openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);
                conn.setInstanceFollowRedirects(false);
                if (conn.getResponseCode() != 200) throw new IllegalArgumentException();
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                    StringBuilder line = new StringBuilder();
                    String nextName = "";
                    int total = 0;
                    while (links.size() < MAX_ENTRIES) {
                        int ch = reader.read();
                        if (ch < 0 && line.length() == 0) break;
                        if (++total > MAX_CHAR_COUNT) break;
                        if (ch != '\n' && ch >= 0) { line.append((char) ch); continue; }
                        String value = line.toString().trim();
                        line.setLength(0);
                        if (value.startsWith("#EXTINF:")) {
                            int comma = value.indexOf(',');
                            nextName = comma < 0 ? "" : value.substring(comma + 1).trim();
                        } else if (!value.isEmpty() && !value.startsWith("#")) {
                            Uri link = https(value);
                            if (link != null) {
                                links.add(link);
                                names.add(nextName.isEmpty() ? "Yayın " + links.size() : nextName.substring(0, Math.min(nextName.length(), 100)));
                            }
                            nextName = "";
                        }
                    }
                }
            } catch (Exception ignored) {
                names.clear();
                links.clear();
            } finally {
                if (conn != null) conn.disconnect();
            }
            runOnUiThread(() -> {
                if (request != playlistRequest || isFinishing() || isDestroyed()) return;
                if (links.isEmpty()) { status.setText("Listede oynatılabilir HTTPS yayını bulunamadı."); return; }
                status.setText("");
                new AlertDialog.Builder(this).setTitle("Yayın seç")
                        .setItems(names.toArray(new String[0]), (dialog, index) -> play(links.get(index)))
                        .setNegativeButton("Vazgeç", null).show();
            });
        }, "ftv-play-playlist").start();
    }

    @Override protected void onStop() {
        ++playlistRequest;
        if (player != null) {
            video.setPlayer(null);
            player.release();
            player = null;
        }
        super.onStop();
    }
}
