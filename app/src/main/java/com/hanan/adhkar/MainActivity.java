package com.hanan.adhkar;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity implements SensorEventListener {
    static final String PREFS = "hanan_preferences";
    static final String[] CITY_NAMES = new String[PrayerTimes.CITIES.length];
    static final String[] DHIKR = {"سبحان الله", "الحمد لله", "الله أكبر", "لا إله إلا الله",
            "سبحان الله وبحمده", "سبحان الله العظيم", "أستغفر الله", "اللهم صل على محمد"};
    static final String[] TYPES = {"أذكار الصباح", "أذكار المساء", "أذكار النوم", "أذكار بعد الصلاة"};
    static final int GOLD = Color.rgb(255, 215, 64), NAVY = Color.rgb(3, 8, 20);
    final Handler handler = new Handler(Looper.getMainLooper());
    SharedPreferences prefs;
    LinearLayout page;
    TextToSpeech tts;
    Typeface arabicTextFont, arabicHeadingFont;
    SensorManager sensorManager;
    Sensor rotationSensor;
    float[] rotation = new float[9], orientation = new float[3];
    boolean compassActive;
    boolean offlineArabicVoiceAvailable;
    int currentPage = 0, dhikrCategory = 0, dhikrIndex = 0, dhikrRemaining = 0;
    int tasbeehCount = 0, tasbeehGoal = 33, adviceIndex = 0, lastBearing = -1000;
    TextView compassDial, compassDirection;
    String selectedDhikr = DHIKR[0];
    final Handler ticker = new Handler(Looper.getMainLooper());
    final Runnable countdown = new Runnable() {
        @Override public void run() {
            if (currentPage == 1) updateNextPrayer();
            ticker.postDelayed(this, 1000);
        }
        };

        private void requestExactAlarmAccess() {
            if (Build.VERSION.SDK_INT >= 31) {
                android.app.AlarmManager alarms = (android.app.AlarmManager) getSystemService(ALARM_SERVICE);
                if (alarms != null && alarms.canScheduleExactAlarms()) {
                    Toast.makeText(this, "التنبيه الدقيق مسموح بالفعل", Toast.LENGTH_SHORT).show();
                    return;
                }
                try {
                    startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            Uri.parse("package:" + getPackageName())));
                } catch (ActivityNotFoundException e) {
                    Toast.makeText(this, "افتحي إعدادات التنبيهات الدقيقة يدوياً", Toast.LENGTH_LONG).show();
                }
            } else {
                Toast.makeText(this, "التنبيه الدقيق متاح", Toast.LENGTH_SHORT).show();
            }
        }
    

    static {
        for (int i = 0; i < PrayerTimes.CITIES.length; i++) CITY_NAMES[i] = PrayerTimes.CITIES[i].name;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(NAVY);
        getWindow().setNavigationBarColor(NAVY);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(true);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        arabicTextFont = Typeface.createFromAsset(getAssets(), "fonts/FreeSerif.ttf");
        arabicHeadingFont = Typeface.createFromAsset(getAssets(), "fonts/FreeSerifBold.ttf");
        ensureNotificationChannel();
        requestNotificationPermission();
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                int result = tts.setLanguage(new Locale("ar"));tts.setSpeechRate(0.82f);
tts.setPitch(1.05f);
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    Toast.makeText(this, "يلزم تثبيت صوت عربي غير متصل بالإنترنت من إعدادات الجهاز", Toast.LENGTH_LONG).show();
                }
                offlineArabicVoiceAvailable = chooseOfflineArabicVoice(prefs.getInt("voice", 0));
                if (!offlineArabicVoiceAvailable) {
                    Toast.makeText(this, "لا يوجد صوت عربي محلي. ثبّتي صوتاً عربياً يعمل دون إنترنت من إعدادات الجهاز.", Toast.LENGTH_LONG).show();
                }
            }
        });
        ReminderScheduler.schedule(this);
        showPage(prefs.getBoolean("started", false) ? 1 : 0);
        ticker.post(countdown);
    }

    @Override protected void onDestroy() {
        ticker.removeCallbacks(countdown);
        if (tts != null) { tts.stop(); tts.shutdown(); }
        if (sensorManager != null) sensorManager.unregisterListener(this);
        super.onDestroy();
    }

    @Override protected void onResume() {
        super.onResume();
        if (prefs != null) ReminderScheduler.schedule(this);
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 44);
        }
    }

    private void ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel("hanan_reminders", "تنبيهات حنان",
                    NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("تذكيرات الصلاة والذكر");
            channel.enableVibration(false);
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(channel);
        }
    }

    private void showPage(int screen) {
        currentPage = screen;
        if (screen != 4 && sensorManager != null) sensorManager.unregisterListener(this);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(18), dp(12), dp(18), dp(24));
        page.setBackgroundColor(NAVY);
        page.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(page);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.systemBars());
                scroll.setPadding(0, bars.top, 0, bars.bottom);
            }
            return insets;
        });
        setContentView(scroll);
        TextView ornament = text("☾  ✦", 34, GOLD, true);
        ornament.setGravity(Gravity.CENTER);
        ornament.setPadding(0, dp(4), 0, 0);
        page.addView(ornament, matchWrap());
        if (screen != 0) {
            TextView title = text(pageTitle(screen), 25, GOLD, true);
            title.setGravity(Gravity.CENTER);
            title.setPadding(dp(8), dp(4), dp(8), dp(14));
            title.setMaxLines(2);
            page.addView(title, matchWrap());
        }
        if (screen > 1) buttonToPage("العودة للرئيسية", 1);
        switch (screen) {
            case 0: buildDedication(); break;
            case 1: buildHome(); break;
            case 2: buildPrayerPage(); break;
            case 3: buildAdhkarPage(); break;
            case 4: buildTasbeehPage(); break;
            case 5: buildCompassPage(); break;
            case 6: buildAdvicePage(); break;
            case 7: buildNotificationsPage(); break;
            case 8: buildSettingsPage(); break;
            default: buildHome();
        }
    }

    private void buildDedication() {
        addText("السلام عليك يا حنان", 28, GOLD, true, 12);
        addText("منبه حنان للطاعة والذكر", 20, Color.WHITE, true, 2);
        developerCard();
        addText("إهداء إلى", 20, GOLD, true, 16);
        addText("حنان", 30, Color.WHITE, true, 0);
        addText("جعل الله هذا العمل في ميزان حسناتكما، وأعانك على الطاعة والذكر", 19, Color.WHITE, false, 18);
        Button start = button("ابدأي بسم الله", GOLD, NAVY);
        start.setOnClickListener(v -> {
            prefs.edit().putBoolean("started", true).apply();
            showPage(1);
        });
        page.addView(start, matchWrap());
    }

    private void buildHome() {
        Calendar now = Calendar.getInstance();
        addText(arabicDate(now), 17, Color.WHITE, true, 3);
        addText("الموعد القادم للصلاة", 17, GOLD, true, 1);
        addText(nextPrayerDescription(), 18, Color.WHITE, true, 12, "next_prayer");
        String[] labels = {"مواقيت الصلاة", "الأذكار", "التسبيح والتهليل", "اتجاه القبلة",
                "نصائح وأحاديث", "التنبيهات", "الإعدادات"};
        int[] screens = {2, 3, 4, 5, 6, 7, 8};
        for (int i = 0; i < labels.length; i += 2) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            for (int j = i; j < Math.min(i + 2, labels.length); j++) {
                final int screen = screens[j];
                Button tile = button(labels[j], NAVY, GOLD);
                tile.setMinHeight(dp(78));
                tile.setOnClickListener(v -> showPage(screen));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(74), 1);
                lp.setMargins(dp(4), dp(4), dp(4), dp(4));
                row.addView(tile, lp);
            }
            page.addView(row, matchWrap());
        }
        buttonToPage("الإهداء", 0);
        developerCard();
    }

    private void buildPrayerPage() {
        Spinner cities = spinner(CITY_NAMES);
        int chosen = Math.max(0, Math.min(PrayerTimes.CITIES.length - 1, prefs.getInt("city", 0)));
        cities.setSelection(chosen);
        page.addView(cities, matchWrap());
        cities.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                prefs.edit().putInt("city", position).apply();
                ReminderScheduler.schedule(MainActivity.this);
                showPrayerRows();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        showPrayerRows();
    }

    private void showPrayerRows() {
        while (page.getChildCount() > 4) page.removeViewAt(4);
        int[] times = PrayerTimes.calculate(city(), Calendar.getInstance());
        int upcoming = upcomingPrayer(times);
        addText("المواقيت محسوبة محلياً للمدينة المختارة", 14, Color.LTGRAY, false, 10);
        for (int i = 0; i < PrayerTimes.NAMES.length; i++) {
            TextView row = text(PrayerTimes.NAMES[i] + "      " + PrayerTimes.format(times[i]),
                    20, i == upcoming ? GOLD : Color.WHITE, i == upcoming);
            row.setGravity(Gravity.CENTER);
            row.setPadding(dp(10), dp(14), dp(10), dp(14));
            row.setBackground(border());
            LinearLayout.LayoutParams lp = matchWrap();
            lp.setMargins(0, dp(4), 0, dp(4));
            page.addView(row, lp);
        }
    }

    private void buildAdhkarPage() {
        Spinner categories = spinner(TYPES);
        categories.setSelection(dhikrCategory);
        categories.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (dhikrCategory != position) {
                    dhikrCategory = position; dhikrIndex = 0; dhikrRemaining = 0;
                    showPage(3);
                }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        page.addView(categories, matchWrap());
        showCurrentDhikr();
    }

    private void showCurrentDhikr() {
        String[][] items = adhkar();
        String[] list = items[dhikrCategory];
        if (dhikrIndex >= list.length) {
            addText("تقبل الله منك يا حنان، أكملت أذكارك", 22, GOLD, true, 14);
            speak("تقبل الله منك يا حنان، أكملت أذكارك");
            return;
        }
        int[] counts = dhikrCounts(dhikrCategory);
        if (dhikrRemaining <= 0) dhikrRemaining = counts[Math.min(dhikrIndex, counts.length - 1)];
        TextView card = text(list[dhikrIndex], 21, Color.WHITE, false);
        card.setGravity(Gravity.CENTER);
        card.setPadding(dp(16), dp(22), dp(16), dp(22));
        card.setBackground(border());
        page.addView(card, matchWrap());
        TextView counter = text("المتبقي: " + dhikrRemaining, 20, GOLD, true);
        counter.setGravity(Gravity.CENTER);
        counter.setPadding(0, dp(14), 0, dp(12));
        page.addView(counter, matchWrap());
        Button count = button("اضغطي للتسبيح", NAVY, GOLD);
        count.setOnClickListener(v -> {
            if (dhikrRemaining > 0) dhikrRemaining--;
            if (dhikrRemaining == 0) { dhikrIndex++; dhikrRemaining = 0; }
            showPage(3);
        });
        page.addView(count, matchWrap());
    }

    private void buildTasbeehPage() {
        Spinner phrases = spinner(DHIKR);
        phrases.setSelection(indexOf(DHIKR, selectedDhikr));
        phrases.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) { selectedDhikr = DHIKR[pos]; }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
        page.addView(phrases, matchWrap());
        LinearLayout goals = new LinearLayout(this);
        goals.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        for (int goal : new int[]{33, 100, 0}) {
            Button b = button(goal == 0 ? "مفتوح" : String.valueOf(goal), NAVY, GOLD);
            b.setOnClickListener(v -> { tasbeehGoal = goal; showPage(4); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1);
            goals.addView(b, lp);
        }
        page.addView(goals, matchWrap());
        addText("الإجمالي المحفوظ: " + prefs.getLong("total_tasbeeh", 0), 16, Color.WHITE, false, 8);
        Button bead = button("☾\n" + tasbeehCount + "\n" + selectedDhikr, GOLD, NAVY);
        bead.setTextSize(25);
        bead.setMinHeight(dp(205));
        bead.setBackground(roundGold());
        bead.setOnClickListener(v -> {
            tasbeehCount++;
            prefs.edit().putLong("total_tasbeeh", prefs.getLong("total_tasbeeh", 0) + 1).apply();
            vibrate(tasbeehGoal > 0 && tasbeehCount % tasbeehGoal == 0);
            showPage(4);
        });
        page.addView(bead, new LinearLayout.LayoutParams(dp(220), dp(220)));
        TextView hint = text(tasbeehGoal == 0 ? "الهدف: مفتوح" : "الهدف: " + tasbeehGoal, 16, Color.LTGRAY, false);
        hint.setGravity(Gravity.CENTER);
        page.addView(hint, matchWrap());
    }

    private void buildCompassPage() {
        compassDirection = text("جارٍ تحديد الاتجاه…", 19, Color.WHITE, true);
        compassDirection.setGravity(Gravity.CENTER);
        page.addView(compassDirection, matchWrap());
        compassDial = text("▲", 46, GOLD, true);
        compassDial.setGravity(Gravity.CENTER);
        android.widget.FrameLayout compass = new android.widget.FrameLayout(this);
        compass.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        compass.setMinimumHeight(dp(270));
        compass.setBackground(border());
        addCompassLabel(compass, "شمال", Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        addCompassLabel(compass, "جنوب", Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        addCompassLabel(compass, "شرق", Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        addCompassLabel(compass, "غرب", Gravity.LEFT | Gravity.CENTER_VERTICAL);
        android.widget.FrameLayout.LayoutParams arrowParams = new android.widget.FrameLayout.LayoutParams(dp(96), dp(96), Gravity.CENTER);
        compass.addView(compassDial, arrowParams);
        TextView kaaba = text("🕋", 24, GOLD, true);
        android.widget.FrameLayout.LayoutParams kaabaParams = new android.widget.FrameLayout.LayoutParams(
                dp(48), dp(48), Gravity.CENTER);
        compass.addView(kaaba, kaabaParams);
        page.addView(compass, matchWrap());
        addText("اتجاه القبلة من " + city().name + ": " + Math.round(PrayerTimes.qiblaBearing(city())) + "° من الشمال", 16, Color.WHITE, false, 10);
        if (rotationSensor == null) {
            addText("هذا الجهاز لا يحتوي على حساس اتجاه مناسب للبوصلة.", 16, GOLD, false, 8);
        } else {
            compassActive = true;
            sensorManager.registerListener(this, rotationSensor, SensorManager.SENSOR_DELAY_UI);
        }
    }

    private void buildAdvicePage() {
        String[] cards = adviceCards();
        int today = (int) (System.currentTimeMillis() / 86400000L);
        String entry = cards[Math.floorMod(today + adviceIndex, cards.length)];
        TextView card = text(entry, 20, Color.WHITE, false);
        card.setPadding(dp(16), dp(22), dp(16), dp(22));
        card.setGravity(Gravity.CENTER);
        card.setBackground(border());
        page.addView(card, matchWrap());
        Button next = button("التالي", NAVY, GOLD);
        next.setOnClickListener(v -> { adviceIndex++; showPage(6); });
        page.addView(next, matchWrap());
        Button share = button("مشاركة عبر واتساب", NAVY, GOLD);
        share.setOnClickListener(v -> shareAdvice(entry));
        page.addView(share, matchWrap());
    }

    private void buildNotificationsPage() {
        addText("تعمل التنبيهات عند سماح النظام بالتنبيهات الدقيقة. يلزم اختيار صوت عربي يعمل دون إنترنت في الجهاز.", 15, Color.LTGRAY, false, 10);
        for (int i : new int[]{0, 2, 3, 4, 5}) {
            switchPref("تنبيه صلاة " + PrayerTimes.NAMES[i], "alarm_prayer_" + i, true);
            switchPref("قبل " + PrayerTimes.NAMES[i] + " بعشر دقائق", "alarm_before_" + i, true);
        }
        switchPref("تنبيه قبل الشروق بعشرين دقيقة", "alarm_sunrise", true);
        switchPref("تذكير أذكار الصباح", "alarm_morning", true);
        switchPref("تذكير أذكار المساء", "alarm_evening", true);
        switchPref("تذكير التسبيح كل ساعة", "alarm_hourly", true);
        Button test = button("جرّبي الصوت الآن", NAVY, GOLD);
        test.setOnClickListener(v -> speak("السلام عليك يا حنان، هذا صوت التنبيه"));
        page.addView(test, matchWrap());
        Button exact = button("السماح بالتنبيه الدقيق", NAVY, GOLD);
        exact.setOnClickListener(v -> requestExactAlarmAccess());
        page.addView(exact, matchWrap());
        Button save = button("تحديث مواعيد التنبيه", GOLD, NAVY);
        save.setOnClickListener(v -> { ReminderScheduler.schedule(this); Toast.makeText(this, "تم تحديث التنبيهات", Toast.LENGTH_SHORT).show(); });
        page.addView(save, matchWrap());
    }

    private void buildSettingsPage() {
        addText("إعدادات التنبيه", 20, GOLD, true, 8);
        Spinner voice = spinner(new String[]{"صوت الجهاز الافتراضي", "صوت امرأة (إن توفر)", "صوت رجل (إن توفر)"});
        voice.setSelection(prefs.getInt("voice", 0));
        voice.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            boolean first = true;
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                if (first) { first = false; return; }
                prefs.edit().putInt("voice", pos).apply();
                if (!chooseOfflineArabicVoice(pos)) Toast.makeText(MainActivity.this,
                        "الصوت العربي المحلي غير متاح على هذا الجهاز.", Toast.LENGTH_SHORT).show();
            }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
        page.addView(voice, matchWrap());
        addText("سرعة الصوت", 16, Color.WHITE, false, 2);
        SeekBar speed = new SeekBar(this);
        speed.setMax(150);
        speed.setProgress(prefs.getInt("speech_speed", 100));
        speed.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int progress, boolean user) {
                if (progress >= 50 && tts != null) tts.setSpeechRate(progress / 100f);
                if (user) prefs.edit().putInt("speech_speed", Math.max(50, progress)).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        page.addView(speed, matchWrap());
        addText("قوة الاهتزاز", 16, Color.WHITE, false, 2);
        SeekBar vibration = new SeekBar(this);
        vibration.setMax(100);
        vibration.setProgress(prefs.getInt("vibration", 45));
        vibration.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int progress, boolean user) {
                if (user) prefs.edit().putInt("vibration", progress).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        page.addView(vibration, matchWrap());
        Button sound = button("جرّبي الصوت الآن", NAVY, GOLD);
        sound.setOnClickListener(v -> speak("السلام عليك يا حنان، هذا صوت التنبيه"));
        page.addView(sound, matchWrap());
        developerCard();
    }

    private void developerCard() {
        addText("من المطوّر", 16, Color.LTGRAY, false, 3);
        addText("إيهاب العامري", 20, Color.WHITE, true, 0);
        addText("737672643", 18, GOLD, true, 8);
        LinearLayout row = new LinearLayout(this);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        Button call = button("اتصال", NAVY, GOLD);
        call.setOnClickListener(v -> dial());
        Button whats = button("واتساب", NAVY, GOLD);
        whats.setOnClickListener(v -> whatsapp());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1);
        lp.setMargins(dp(4), 0, dp(4), 0);
        row.addView(call, lp);
        row.addView(whats, lp);
        page.addView(row, matchWrap());
    }

    private void switchPref(String label, String key, boolean def) {
        android.widget.Switch toggle = new android.widget.Switch(this);
        toggle.setText(label);
        toggle.setTextColor(Color.WHITE);
        toggle.setTextSize(17);
        toggle.setPadding(dp(8), dp(9), dp(8), dp(9));
        toggle.setChecked(prefs.getBoolean(key, def));
        toggle.setOnCheckedChangeListener((button, checked) -> {
            prefs.edit().putBoolean(key, checked).apply();
            ReminderScheduler.schedule(this);
        });
        page.addView(toggle, matchWrap());
    }

    private void buttonToPage(String label, int target) {
        Button button = button(label, NAVY, GOLD);
        button.setOnClickListener(v -> showPage(target));
        page.addView(button, matchWrap());
    }

    private void updateNextPrayer() {
        View v = page.findViewWithTag("next_prayer");
        if (v instanceof TextView) ((TextView) v).setText(nextPrayerDescription());
    }

    private String nextPrayerDescription() {
        Calendar now = Calendar.getInstance();
        int minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        int[] times = PrayerTimes.calculate(city(), now);
        for (int i = 0; i < times.length; i++) {
            if (i == 1) continue;
            int target = times[i];
            if (target > minute) {
                long seconds = (target - minute) * 60L - now.get(Calendar.SECOND);
                return PrayerTimes.NAMES[i] + " — " + duration(seconds);
            }
        }
        Calendar tomorrow = (Calendar) now.clone();
        tomorrow.add(Calendar.DAY_OF_YEAR, 1);
        int tomorrowFajr = PrayerTimes.calculate(city(), tomorrow)[0];
        long seconds = (1440L - minute + tomorrowFajr) * 60L - now.get(Calendar.SECOND);
        return "الفجر — " + duration(seconds);
    }

    static String duration(long seconds) {
        long h = Math.max(0, seconds) / 3600, m = (Math.max(0, seconds) % 3600) / 60, s = Math.max(0, seconds) % 60;
        return String.format(Locale.getDefault(), "%02d:%02d:%02d", h, m, s);
    }

    private int upcomingPrayer(int[] times) {
        int min = Calendar.getInstance().get(Calendar.HOUR_OF_DAY) * 60 + Calendar.getInstance().get(Calendar.MINUTE);
        for (int i = 0; i < times.length; i++) if (i != 1 && times[i] > min) return i;
        return 0;
    }

    private String arabicDate(Calendar date) {
        SimpleDateFormat greg = new SimpleDateFormat("EEEE، d MMMM yyyy", new Locale("ar"));
        int[] h = hijriDate(date.get(Calendar.YEAR), date.get(Calendar.MONTH) + 1, date.get(Calendar.DAY_OF_MONTH));
        return greg.format(date.getTime()) + "\n" + h[2] + " " + hijriMonth(h[1]) + " " + h[0] + " هـ";
    }

    private int[] hijriDate(int year, int month, int day) {
        int jd = (int) (day + Math.ceil(29.5 * (month - 1)) + (year - 1) * 365
                + Math.floor((year - 1) / 4.0) + 1721423 - 1);
        int l = jd - 1948440 + 10632;
        int n = (int) Math.floor((l - 1) / 10631.0);
        l = l - 10631 * n + 354;
        int j = (int) (Math.floor((10985 - l) / 5316.0) * Math.floor(50 * l / 17719.0)
                + Math.floor(l / 5670.0) * Math.floor(43 * l / 15238.0));
        l = l - (int) Math.floor((30 - j) / 15.0) * (int) Math.floor(17719 * j / 50.0)
                - (int) Math.floor(j / 16.0) * (int) Math.floor(15238 * j / 43.0) + 29;
        int hm = (int) Math.floor(24 * l / 709.0);
        int hd = l - (int) Math.floor(709 * hm / 24.0);
        return new int[]{30 * n + j - 30, hm, hd};
    }

    private String hijriMonth(int month) {
        String[] months = {"المحرّم", "صفر", "ربيع الأول", "ربيع الآخر", "جمادى الأولى", "جمادى الآخرة",
                "رجب", "شعبان", "رمضان", "شوّال", "ذو القعدة", "ذو الحجة"};
        return months[Math.max(0, Math.min(11, month - 1))];
    }

    private void speak(String value) {
        if (tts == null) {
            Toast.makeText(this, "خدمة النطق غير جاهزة", Toast.LENGTH_SHORT).show();
            return;
        }
        offlineArabicVoiceAvailable = chooseOfflineArabicVoice(prefs.getInt("voice", 0));
        if (!offlineArabicVoiceAvailable) {
            Toast.makeText(this, "لا يتوفر صوت عربي محلي على هذا الجهاز", Toast.LENGTH_SHORT).show();
            return;
        }
        tts.setSpeechRate(Math.max(0.5f, prefs.getInt("speech_speed", 100) / 100f));
        tts.speak(value, TextToSpeech.QUEUE_FLUSH, null, "hanan-voice");
    }

    private boolean chooseOfflineArabicVoice(int choice) {
        if (tts == null || Build.VERSION.SDK_INT < 21) return false;
        Set<Voice> voices = tts.getVoices();
        if (voices == null) return false;
        boolean female = choice == 1;
        Voice fallback = null;
        for (Voice voice : voices) {
            if (voice.getLocale().getLanguage().equals("ar") && !voice.isNetworkConnectionRequired()) {
                if (fallback == null) fallback = voice;
                String name = voice.getName().toLowerCase(Locale.ROOT);
                if (choice == 0 || name.contains(female ? "female" : "male")) {
                    tts.setVoice(voice);
                    return true;
                }
            }
        }
        if (fallback != null) {
            tts.setVoice(fallback);
            return true;
        }
        return false;
    }

    private void dial() {
        try {
            startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:737672643")));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "تعذّر فتح تطبيق الاتصال", Toast.LENGTH_SHORT).show();
        }
    }

    private void whatsapp() {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/967737672643"));
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "تعذّر فتح واتساب", Toast.LENGTH_SHORT).show();
        }
    }

    private void shareAdvice(String value) {
        Intent share = new Intent(Intent.ACTION_SEND);
        share.setType("text/plain");
        share.putExtra(Intent.EXTRA_TEXT, value);
        share.setPackage("com.whatsapp");
        try {
            startActivity(share);
        } catch (ActivityNotFoundException unavailable) {
            share.setPackage(null);
            try { startActivity(Intent.createChooser(share, "مشاركة النص")); }
            catch (ActivityNotFoundException noShareTarget) {
                Toast.makeText(this, "لا يوجد تطبيق للمشاركة", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void vibrate(boolean strong) {
        if (prefs.getInt("vibration", 45) == 0) return;
        Vibrator vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        if (vibrator == null || !vibrator.hasVibrator()) return;
        int level = prefs.getInt("vibration", 45);
        long duration = strong ? 140 : 25;
        if (Build.VERSION.SDK_INT >= 26) {
            vibrator.vibrate(VibrationEffect.createOneShot(duration, strong ? Math.min(255, level * 2) : level));
        } else vibrator.vibrate(duration);
    }

    @Override public void onSensorChanged(SensorEvent event) {
        if (!compassActive || compassDial == null) return;
        SensorManager.getRotationMatrixFromVector(rotation, event.values);
        SensorManager.getOrientation(rotation, orientation);
        int azimuth = (int) ((Math.toDegrees(orientation[0]) + 360) % 360);
        int qibla = (int) Math.round(PrayerTimes.qiblaBearing(city()));
        compassDial.setRotation(qibla - azimuth);
        compassDirection.setText("الاتجاه: " + cardinal(azimuth) + "  •  القبلة: " + qibla + "°");
        if (Math.abs(((azimuth - qibla + 540) % 360) - 180) <= 5 && Math.abs(lastBearing - azimuth) > 5) {
            lastBearing = azimuth;
            vibrate(true);
            Toast.makeText(this, "هذا اتجاه القبلة", Toast.LENGTH_SHORT).show();
        }
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    private String cardinal(int degree) {
        String[] points = {"شمال", "شمال شرق", "شرق", "جنوب شرق", "جنوب", "جنوب غرب", "غرب", "شمال غرب"};
        return points[((degree + 22) % 360) / 45];
    }

    private void addCompassLabel(android.widget.FrameLayout frame, String label, int gravity) {
        TextView view = text(label, 17, Color.WHITE, true);
        android.widget.FrameLayout.LayoutParams params = new android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, gravity);
        params.setMargins(dp(10), dp(8), dp(10), dp(8));
        frame.addView(view, params);
    }

    private PrayerTimes.City city() {
        int index = Math.max(0, Math.min(PrayerTimes.CITIES.length - 1, prefs.getInt("city", 0)));
        return PrayerTimes.CITIES[index];
    }

    private Spinner spinner(String[] options) {
        Spinner spinner = new Spinner(this);
        spinner.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, options));
        spinner.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        return spinner;
    }

    private Button button(String label, int background, int foreground) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextColor(foreground);
        button.setTextSize(17);
        button.setTypeface(arabicHeadingFont);
        button.setAllCaps(false);
        button.setBackground(background == GOLD ? roundGold() : border());
        return button;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(bold ? arabicHeadingFont : arabicTextFont);
        view.setGravity(Gravity.CENTER);
        view.setLineSpacing(dp(4), 1f);
        view.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        return view;
    }

    private void addText(String value, int size, int color, boolean bold, int bottom) {
        TextView item = text(value, size, color, bold);
        item.setPadding(dp(6), dp(5), dp(6), dp(5));
        LinearLayout.LayoutParams lp = matchWrap();
        lp.setMargins(0, 0, 0, dp(bottom));
        page.addView(item, lp);
    }

    private void addText(String value, int size, int color, boolean bold, int bottom, String tag) {
        TextView item = text(value, size, color, bold);
        item.setTag(tag);
        item.setPadding(dp(6), dp(5), dp(6), dp(5));
        LinearLayout.LayoutParams lp = matchWrap();
        lp.setMargins(0, 0, 0, dp(bottom));
        page.addView(item, lp);
    }

    private android.graphics.drawable.GradientDrawable border() {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(NAVY);
        d.setCornerRadius(dp(13));
        d.setStroke(dp(1), GOLD);
        return d;
    }

    private android.graphics.drawable.GradientDrawable roundGold() {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(GOLD);
        d.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        d.setStroke(dp(3), Color.rgb(248, 224, 159));
        return d;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }

    private int indexOf(String[] values, String value) {
        for (int i = 0; i < values.length; i++) if (values[i].equals(value)) return i;
        return 0;
    }

    private String[][] adhkar() {
        return new String[][]{
                {"أصبحنا وأصبح الملك لله، والحمد لله، لا إله إلا الله وحده لا شريك له، له الملك وله الحمد وهو على كل شيء قدير.", "اللهم بك أصبحنا وبك أمسينا وبك نحيا وبك نموت وإليك النشور.", "رضيت بالله رباً، وبالإسلام ديناً، وبمحمد ﷺ نبياً.", "اللهم إني أسألك العفو والعافية في الدنيا والآخرة.", "سبحان الله وبحمده."},
                {"أمسينا وأمسى الملك لله، والحمد لله، لا إله إلا الله وحده لا شريك له، له الملك وله الحمد وهو على كل شيء قدير.", "اللهم بك أمسينا وبك أصبحنا وبك نحيا وبك نموت وإليك المصير.", "رضيت بالله رباً، وبالإسلام ديناً، وبمحمد ﷺ نبياً.", "أعوذ بكلمات الله التامات من شر ما خلق.", "سبحان الله وبحمده."},
                {"باسمك اللهم أموت وأحيا.", "اللهم قني عذابك يوم تبعث عبادك.", "اللهم أسلمت نفسي إليك، وفوضت أمري إليك، ووجهت وجهي إليك."},
                {"أستغفر الله (ثلاثاً)، اللهم أنت السلام ومنك السلام تباركت يا ذا الجلال والإكرام.", "سبحان الله (33)، الحمد لله (33)، الله أكبر (33).", "لا إله إلا الله وحده لا شريك له، له الملك وله الحمد وهو على كل شيء قدير."}
        };
    }

    private int[] dhikrCounts(int category) {
        if (category == 0 || category == 1) return new int[]{1, 1, 3, 1, 100};
        if (category == 2) return new int[]{1, 1, 1};
        return new int[]{3, 33, 1};
    }

    private String[] adviceCards() {
        return new String[]{
                "﴿أَلَا بِذِكْرِ اللَّهِ تَطْمَئِنُّ الْقُلُوبُ﴾ — الرعد: ٢٨\n\nقال رسول الله ﷺ: «الكلمة الطيبة صدقة» — متفق عليه\n\nنصيحة: اجعلي لسانك رطباً بذكر الله.",
                "﴿إِنَّ الصَّلَاةَ تَنْهَىٰ عَنِ الْفَحْشَاءِ وَالْمُنكَرِ﴾ — العنكبوت: ٤٥\n\nقال رسول الله ﷺ: «أحب الأعمال إلى الله أدومها وإن قل» — متفق عليه\n\nنصيحة: حافظي على الصلاة في وقتها.",
                "﴿فَاذْكُرُونِي أَذْكُرْكُمْ﴾ — البقرة: ١٥٢\n\nقال رسول الله ﷺ: «يسروا ولا تعسروا» — متفق عليه\n\nنصيحة: ابدئي يومك بحمد الله وشكره."
        };
    }

    private String pageTitle(int screen) {
        String[] titles = {"", "منبه حنان للطاعة والذكر", "مواقيت الصلاة", "الأذكار", "التسبيح والتهليل",
                "اتجاه القبلة", "نصائح وأحاديث", "التنبيهات", "الإعدادات"};
        return titles[Math.max(0, Math.min(titles.length - 1, screen))];
    }
}
