package ua.practice.brawl;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

public final class RecordingAnalyzerActivity extends Activity {
    private static final int PICK_VIDEO = 33;
    private static final String PC = "http://127.0.0.1:8765";
    private static final int BUFFER_SIZE = 64 * 1024;

    private final Handler main = new Handler(Looper.getMainLooper());
    private TextView status;
    private TextView fileInfo;
    private ProgressBar progress;
    private Button choose;
    private Button openResult;
    private volatile boolean cancelled;
    private String resultId;

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER_HORIZONTAL);
        page.setPadding(dp(20), dp(24), dp(20), dp(20));
        page.setBackgroundColor(0xff11101b);

        TextView title = new TextView(this);
        title.setText("Тренувальний запис");
        title.setTextColor(0xffc5adff);
        title.setTextSize(22);
        page.addView(title);

        TextView note = new TextView(this);
        note.setText("Вибери збережене відео. Воно передається через USB на ПК, де GPU малює контури персонажів. Запис не обробляється телефоном.");
        note.setTextColor(0xffc4bdcf);
        note.setTextSize(14);
        LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(-1, -2);
        noteParams.topMargin = dp(10);
        page.addView(note, noteParams);

        fileInfo = new TextView(this);
        fileInfo.setText("Для USB-з’єднання запусти desktop\\start.ps1 на ПК.");
        fileInfo.setTextColor(0xffaaa2ba);
        fileInfo.setTextSize(13);
        LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(-1, -2);
        infoParams.topMargin = dp(18);
        page.addView(fileInfo, infoParams);

        status = new TextView(this);
        status.setText("Готово до передавання.");
        status.setTextColor(0xffc5adff);
        status.setTextSize(13);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(-1, -2);
        statusParams.topMargin = dp(18);
        page.addView(status, statusParams);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(100);
        progress.setProgress(0);
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(-1, dp(10));
        progressParams.topMargin = dp(8);
        page.addView(progress, progressParams);

        choose = new Button(this);
        choose.setText("Обрати відео");
        choose.setAllCaps(false);
        LinearLayout.LayoutParams chooseParams = new LinearLayout.LayoutParams(-1, dp(48));
        chooseParams.topMargin = dp(18);
        page.addView(choose, chooseParams);
        choose.setOnClickListener(view -> pickVideo());

        openResult = new Button(this);
        openResult.setText("Відкрити результат");
        openResult.setAllCaps(false);
        openResult.setEnabled(false);
        LinearLayout.LayoutParams resultParams = new LinearLayout.LayoutParams(-1, dp(48));
        resultParams.topMargin = dp(8);
        page.addView(openResult, resultParams);
        openResult.setOnClickListener(view -> openResult());

        Button close = new Button(this);
        close.setText("Назад");
        close.setAllCaps(false);
        LinearLayout.LayoutParams closeParams = new LinearLayout.LayoutParams(-1, dp(44));
        closeParams.topMargin = dp(8);
        page.addView(close, closeParams);
        close.setOnClickListener(view -> finish());
        setContentView(page);
    }

    private void pickVideo() {
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        picker.addCategory(Intent.CATEGORY_OPENABLE);
        picker.setType("video/*");
        picker.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivityForResult(picker, PICK_VIDEO);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_VIDEO || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        String name = getDisplayName(uri);
        fileInfo.setText(name);
        choose.setEnabled(false);
        openResult.setEnabled(false);
        cancelled = false;
        new Thread(() -> upload(uri, name), "usb-video-upload").start();
    }

    private String getDisplayName(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (column >= 0) return cursor.getString(column);
            }
        } catch (Exception ignored) {
        }
        return "video";
    }

    private long getSize(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int column = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (column >= 0) return cursor.getLong(column);
            }
        } catch (Exception ignored) {
        }
        return -1;
    }

    private String extension(Uri uri, String name) {
        int dot = name.lastIndexOf('.');
        if (dot >= 0 && dot + 1 < name.length()) {
            String value = name.substring(dot + 1).toLowerCase(Locale.ROOT);
            if (value.matches("[a-z0-9]{1,8}")) return value;
        }
        String type = getContentResolver().getType(uri);
        if ("video/quicktime".equals(type)) return "mov";
        if ("video/webm".equals(type)) return "webm";
        if ("video/3gpp".equals(type)) return "3gp";
        return "mp4";
    }

    private void upload(Uri uri, String name) {
        try {
            JSONObject health = getJson(PC + "/api/health");
            if (!health.optBoolean("gpu", false)) {
                throw new IllegalStateException("ПК не бачить GPU: " + health.optString("device"));
            }
            long expected = getSize(uri);
            if (expected > 2L * 1024 * 1024 * 1024) {
                throw new IllegalArgumentException("Відеофайл завеликий: ліміт 2 ГБ.");
            }
            HttpURLConnection connection = (HttpURLConnection) new URL(PC + "/api/jobs").openConnection();
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(120000);
            connection.setRequestProperty("Content-Type", "application/octet-stream");
            connection.setRequestProperty("X-Video-Extension", extension(uri, name));
            if (expected > 0) connection.setFixedLengthStreamingMode(expected);
            else connection.setChunkedStreamingMode(BUFFER_SIZE);

            long sent = 0;
            long lastUiUpdate = 0;
            int lastPercent = -1;
            try (InputStream input = getContentResolver().openInputStream(uri);
                 OutputStream output = connection.getOutputStream()) {
                if (input == null) throw new IllegalStateException("Не вдалося прочитати вибране відео.");
                byte[] buffer = new byte[BUFFER_SIZE];
                int read;
                while ((read = input.read(buffer)) != -1) {
                    if (cancelled) throw new IllegalStateException("Передавання зупинено.");
                    output.write(buffer, 0, read);
                    sent += read;
                    final int percent = expected > 0
                            ? (int) Math.min(100, sent * 100 / expected) : 0;
                    long now = android.os.SystemClock.elapsedRealtime();
                    if (now - lastUiUpdate >= 300 || percent == 100 || percent != lastPercent) {
                        setStatus(expected > 0
                                ? "Передавання через USB: " + percent + "%"
                                : "Передавання через USB на ПК…", percent);
                        lastUiUpdate = now;
                        lastPercent = percent;
                    }
                }
            }
            int response = connection.getResponseCode();
            JSONObject created = readJson(connection, response);
            connection.disconnect();
            if (response != 202) throw new IllegalStateException(created.optString("error", "ПК відхилив відео."));

            resultId = created.getString("id");
            setStatus("Відео надіслано. GPU обробляє кадри…", 100);
            while (!cancelled) {
                Thread.sleep(1000);
                JSONObject job = getJson(PC + "/api/jobs/" + resultId);
                String state = job.optString("status", "error");
                int value = job.optInt("progress", 0);
                setStatus(job.optString("message", "Обробка на ПК…"), value);
                if ("done".equals(state)) {
                    main.post(() -> {
                        if (!isFinishing() && !isDestroyed()) openResult.setEnabled(true);
                    });
                    return;
                }
                if ("error".equals(state)) throw new IllegalStateException(job.optString("message", "Помилка обробки."));
            }
        } catch (Exception error) {
            setStatus(error.getMessage() == null ? "Не вдалося передати відео." : error.getMessage(), 0);
        } finally {
            main.post(() -> {
                if (!isFinishing() && !isDestroyed()) choose.setEnabled(true);
            });
        }
    }

    private JSONObject getJson(String url) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(7000);
        connection.setReadTimeout(15000);
        try {
            int response = connection.getResponseCode();
            JSONObject value = readJson(connection, response);
            if (response < 200 || response >= 300) {
                throw new IllegalStateException(value.optString("error", "ПК недоступний."));
            }
            return value;
        } finally {
            connection.disconnect();
        }
    }

    private JSONObject readJson(HttpURLConnection connection, int response) throws Exception {
        InputStream stream = response >= 400 ? connection.getErrorStream() : connection.getInputStream();
        if (stream == null) return new JSONObject();
        try (InputStream input = stream; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
            return new JSONObject(output.toString("UTF-8"));
        }
    }

    private void setStatus(String message, int value) {
        main.post(() -> {
            if (isFinishing() || isDestroyed()) return;
            status.setText(message);
            progress.setIndeterminate(value == 0 && message.contains("обробляє"));
            progress.setProgress(value);
        });
    }

    private void openResult() {
        if (resultId == null) return;
        Intent view = new Intent(Intent.ACTION_VIEW);
        view.setDataAndType(Uri.parse(PC + "/api/results/" + resultId), "video/mp4");
        startActivity(view);
    }

    @Override
    protected void onDestroy() {
        cancelled = true;
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
