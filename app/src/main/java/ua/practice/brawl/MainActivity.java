package ua.practice.brawl;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public final class MainActivity extends Activity {
    private UpdateManager updater;

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable cardBackground() {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(0xff1a1724);
        shape.setCornerRadius(dp(14));
        shape.setStroke(dp(1), 0xff383045);
        return shape;
    }

    private TextView label(LinearLayout parent, String value, int size, int color) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        parent.addView(text);
        return text;
    }

    private Button action(LinearLayout parent, String title, boolean primary) {
        Button button = new Button(this);
        button.setText(title);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setTextColor(0xfff0eaff);
        GradientDrawable background = new GradientDrawable();
        background.setColor(primary ? 0xff6743a5 : 0xff252131);
        background.setCornerRadius(dp(12));
        background.setStroke(dp(1), primary ? 0xff9b77e5 : 0xff433951);
        button.setBackground(background);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, dp(48));
        params.topMargin = dp(10);
        parent.addView(button, params);
        return button;
    }

    @Override
    public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(18), dp(18), dp(18));
        content.setBackgroundColor(0xff11101b);

        TextView title = label(content, "BRAWL / PRACTICE", 24, 0xffc5adff);
        title.setTypeface(null, Typeface.BOLD);
        label(content, "Аналіз тренувальних записів", 15, 0xfff0eaff);
        label(content,
                "Відео передається на ПК через USB. Модель запускається на відеокарті ПК; телефон не виконує розпізнавання кадрів.",
                13, 0xffaaa2ba);

        LinearLayout analyze = new LinearLayout(this);
        analyze.setOrientation(LinearLayout.VERTICAL);
        analyze.setPadding(dp(12), dp(12), dp(12), dp(12));
        analyze.setBackground(cardBackground());
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.topMargin = dp(18);
        content.addView(analyze, cardParams);
        label(analyze, "ОБРОБКА НА ПК", 13, 0xffc5adff);
        label(analyze,
                "Обери збережений запис. Передавання і перегляд результату працюють через ADB USB.",
                12, 0xffaaa2ba);
        action(analyze, "Обрати тренувальний запис", true).setOnClickListener(
                view -> startActivity(new Intent(this, RecordingAnalyzerActivity.class)));

        LinearLayout updates = new LinearLayout(this);
        updates.setOrientation(LinearLayout.VERTICAL);
        updates.setPadding(dp(12), dp(12), dp(12), dp(12));
        updates.setBackground(cardBackground());
        LinearLayout.LayoutParams updateParams = new LinearLayout.LayoutParams(-1, -2);
        updateParams.topMargin = dp(14);
        content.addView(updates, updateParams);
        label(updates, "ОНОВЛЕННЯ", 13, 0xffc5adff);
        TextView updateStatus = label(updates, "Перевіряй нову версію однією кнопкою.", 12, 0xffaaa2ba);
        try {
            updateStatus.setText("Версія " + getPackageManager()
                    .getPackageInfo(getPackageName(), 0).versionName);
        } catch (Exception ignored) {
        }
        Button update = action(updates, "Оновити застосунок", true);
        updater = new UpdateManager(this, updateStatus, update);
        update.setOnClickListener(view -> updater.check());
        label(updates, "Після перевірки Android попросить підтвердити встановлення.", 11, 0xffaaa2ba);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(content);
        setContentView(scroll);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (updater != null) updater.onForeground();
    }

    @Override
    protected void onStop() {
        if (updater != null) updater.onBackground();
        super.onStop();
    }
}
