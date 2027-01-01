package com.hanan.adhkar;

import android.Manifest;
import android.app.Activity;
import android.app.Notification;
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

public class MainActivity extends Activity implements SensorEventListener {
    static final String PREFS = "hanan_preferences";
    static final String[] CITY_NAMES = new String[PrayerTimes.CITIES.length];
    static final String[] DHIKR = {"سبحان الله", "الحمد لله", "الله أكبر", "لا إله إلا الله",
            "سبحان الله وبحمده", "سبحان الله العظيم", "أستغفر الله", "اللهم صل على محمد"};
    static final String[] TYPES = {"أذكار الصباح", "أذكار المساء", "أذكار بعد الصلاة",
            "أذكار النوم", "أذكار الاستيقاظ", "أذكار قبل الشروق",
            "أذكار قبل الغروب", "قيام الليل"};
    static final int GOLD = Color.rgb(255, 215, 64), NAVY = Color.rgb(3, 8, 20);
    final Handler handler = new Handler(Looper.getMainLooper());
    SharedPreferences prefs;
    LinearLayout page;
    Typeface arabicTextFont, arabicHeadingFont;
    SensorManager sensorManager;
    Sensor rotationSensor;
    float[] rotation = new float[9], orientation = new float[3];
    boolean compassActive;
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
        if (!prefs.getBoolean("initial_alarm_permissions_requested", false)) {
            prefs.edit().putBoolean("initial_alarm_permissions_requested", true).apply();
            requestExactAlarmAccess();
            requestBatteryOptimizationExemption();
        }
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR);
        ReminderScheduler.schedule(this);
        showPage(prefs.getBoolean("started", false) ? 1 : 0);
        ticker.post(countdown);
    }

    @Override protected void onDestroy() {
        ticker.removeCallbacks(countdown);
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

    private void requestBatteryOptimizationExemption() {
        if (Build.VERSION.SDK_INT < 23) return;
        android.os.PowerManager power = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        if (power != null && power.isIgnoringBatteryOptimizations(getPackageName())) return;
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:" + getPackageName())));
        } catch (ActivityNotFoundException unavailable) {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
            } catch (ActivityNotFoundException settingsUnavailable) {
                Toast.makeText(this, "افتحي إعدادات توفير البطارية للسماح بتنبيهات المنبه", Toast.LENGTH_LONG).show();
            }
        }
    }

    private void ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel("hanan_reminders", "تنبيهات حنان",
                    NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("تذكيرات الصلاة والذكر");
            channel.enableVibration(true);
            channel.setVibrationPattern(new long[]{0, 500, 200, 500});
            channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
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
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(NAVY);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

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
        TextView developer = text("المطور: إيهاب العامري\n737672643", 14, GOLD, true);
        developer.setGravity(Gravity.CENTER);
        developer.setPadding(dp(4), dp(5), dp(4), dp(5));
        developer.setBackgroundColor(Color.rgb(8, 18, 38));
        root.addView(developer, matchWrap());

        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        nav.setBackgroundColor(Color.rgb(5, 12, 28));
        nav.setPadding(dp(2), dp(5), dp(2), dp(5));
        String[] labels = {"الرئيسية", "الأذكار", "نصائح", "القبلة", "المواقيت", "الإعدادات"};
        int[] screens = {1, 3, 6, 5, 2, 8};
        int[] navColors = {GOLD, Color.rgb(74, 222, 128), Color.rgb(96, 165, 250),
                Color.rgb(244, 114, 182), Color.rgb(251, 146, 60), Color.rgb(168, 85, 247)};
        for (int i = 0; i < labels.length; i++) {
            final int target = screens[i];
            Button item = new Button(this);
            item.setText(labels[i]);
            item.setAllCaps(false);
            item.setTextSize(11);
            item.setTypeface(arabicHeadingFont);
            item.setTextColor(target == screen || (screen == 7 && target == 8) ? navColors[i] : Color.WHITE);
            item.setBackgroundColor(target == screen ? Color.rgb(20, 32, 58) : Color.TRANSPARENT);
            item.setSingleLine(true);
            item.setOnClickListener(v -> showPage(target));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(52), 1);
            lp.setMargins(dp(1), 0, dp(1), 0);
            nav.addView(item, lp);
        }
        root.addView(nav, matchWrap());
        setContentView(root);
    }

    private void buildDedication() {
        addText("السلام عليك يا حنان", 28, GOLD, true, 12);
        addText("منبه حنان للطاعة والذكر", 20, Color.WHITE, true, 2);
        LinearLayout dedication = new LinearLayout(this);
        dedication.setOrientation(LinearLayout.VERTICAL);
        dedication.setPadding(dp(18), dp(18), dp(18), dp(18));
        dedication.setBackground(cardBackground(Color.rgb(20, 42, 74), GOLD));
        addCardText(dedication, "من المطوّر إيهاب العامري", 20, GOLD, true);
        addCardText(dedication, "إهداء من إيهاب إلى حنان حياتي", 22, Color.WHITE, true);
        page.addView(dedication, matchWrap());
        addText("جعل الله هذا العمل في ميزان حسناتكما، وأعانك على الطاعة والذكر", 18, Color.WHITE, false, 18);
        Button start = button("ابدأي بسم الله", GOLD, NAVY);
        start.setOnClickListener(v -> {
            prefs.edit().putBoolean("started", true).apply();
            showPage(1);
        });
        page.addView(start, matchWrap());
    }

    private void buildHome() {
        Calendar now = Calendar.getInstance();
        LinearLayout dedication = card(Color.rgb(20, 42, 74), GOLD);
        addCardText(dedication, "من المطوّر إيهاب العامري", 18, GOLD, true);
        addCardText(dedication, "إهداء من إيهاب إلى حنان حياتي", 20, Color.WHITE, true);
        page.addView(dedication, matchWrap());

        LinearLayout nextCard = card(Color.rgb(44, 24, 74), Color.rgb(192, 132, 252));
        addCardText(nextCard, arabicDate(now), 16, Color.WHITE, true);
        addCardText(nextCard, "الصلاة القادمة", 17, Color.rgb(192, 132, 252), true);
        addCardText(nextCard, nextPrayerDescription(), 21, Color.WHITE, true);
        page.addView(nextCard, matchWrap());

        LinearLayout adviceCard = card(Color.rgb(24, 66, 88), Color.rgb(56, 189, 248));
        addCardText(adviceCard, "نصيحة اليوم", 17, Color.rgb(56, 189, 248), true);
        String[] advice = adviceCards();
        int today = (int) (System.currentTimeMillis() / 86400000L);
        addCardText(adviceCard, advice[Math.floorMod(today, advice.length)], 17, Color.WHITE, false);
        page.addView(adviceCard, matchWrap());

        int[] times = PrayerTimes.calculate(city(), now);
        LinearLayout timesCard = card(Color.rgb(52, 38, 24), Color.rgb(251, 191, 36));
        addCardText(timesCard, "مواقيت اليوم — " + city().name, 18, Color.rgb(251, 191, 36), true);
        int upcoming = upcomingPrayer(times);
        for (int i = 0; i < PrayerTimes.NAMES.length; i++) {
            addCardText(timesCard, PrayerTimes.NAMES[i] + "    " + PrayerTimes.format(times[i]),
                    18, i == upcoming ? GOLD : Color.WHITE, i == upcoming);
        }
        page.addView(timesCard, matchWrap());

        LinearLayout tasbeehCard = card(Color.rgb(48, 32, 24), GOLD);
        addCardText(tasbeehCard, "التسبيح السريع", 18, GOLD, true);
        Button circle = new Button(this);
        circle.setText(tasbeehCount + "\n" + selectedDhikr);
        circle.setTextSize(20);
        circle.setTypeface(arabicHeadingFont);
        circle.setTextColor(NAVY);
        circle.setBackground(roundGold());
        circle.setAllCaps(false);
        circle.setOnClickListener(v -> {
            tasbeehCount++;
            prefs.edit().putLong("total_tasbeeh", prefs.getLong("total_tasbeeh", 0) + 1).apply();
            showPage(1);
        });
        LinearLayout.LayoutParams circleLp = new LinearLayout.LayoutParams(dp(150), dp(150));
        circleLp.gravity = Gravity.CENTER;
        circleLp.setMargins(0, dp(8), 0, dp(8));
        tasbeehCard.addView(circle, circleLp);
        Button reset = button("تصفير العدّاد", NAVY, GOLD);
        reset.setOnClickListener(v -> { tasbeehCount = 0; showPage(1); });
        tasbeehCard.addView(reset, matchWrap());
        page.addView(tasbeehCard, matchWrap());
    }

    private void buildPrayerPage() {
        addText("المحافظات اليمنية والسعودية", 18, Color.rgb(251, 191, 36), true, 10);
        int[] colors = {Color.rgb(20, 42, 74), Color.rgb(52, 38, 24), Color.rgb(24, 66, 88),
                Color.rgb(44, 24, 74), Color.rgb(72, 45, 62)};
        int[] borders = {GOLD, Color.rgb(251, 191, 36), Color.rgb(56, 189, 248),
                Color.rgb(192, 132, 252), Color.rgb(244, 114, 182)};
        Calendar now = Calendar.getInstance();
        for (int i = 0; i < PrayerTimes.CITIES.length; i++) {
            final int position = i;
            LinearLayout locationCard = card(colors[i % colors.length], borders[i % borders.length]);
            addCardText(locationCard, PrayerTimes.CITIES[i].name, 20,
                    borders[i % borders.length], true);
            int[] times = PrayerTimes.calculate(PrayerTimes.CITIES[i], now);
            for (int p = 0; p < times.length; p++) {
                addCardText(locationCard, PrayerTimes.NAMES[p] + "  " + PrayerTimes.format(times[p]),
                        15, Color.WHITE, p == upcomingPrayer(times));
            }
            locationCard.setOnClickListener(v -> {
                prefs.edit().putInt("city", position).apply();
                ReminderScheduler.schedule(MainActivity.this);
                Toast.makeText(MainActivity.this, "تم ضبط الموقع: " + PrayerTimes.CITIES[position].name,
                        Toast.LENGTH_SHORT).show();
                showPage(2);
            });
            page.addView(locationCard, matchWrap());
        }
    }

    private void buildAdhkarPage() {
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        for (int i = 0; i < TYPES.length; i++) {
            final int category = i;
            Button tab = new Button(this);
            tab.setText(TYPES[i]);
            tab.setTextSize(12);
            tab.setAllCaps(false);
            tab.setTypeface(arabicHeadingFont);
            tab.setTextColor(category == dhikrCategory ? NAVY : Color.WHITE);
            tab.setBackground(category == dhikrCategory ? roundGold() : border());
            tab.setOnClickListener(v -> { dhikrCategory = category; dhikrIndex = 0; dhikrRemaining = 0; showPage(3); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(118), dp(48));
            lp.setMargins(dp(3), dp(3), dp(3), dp(3));
            tabs.addView(tab, lp);
        }
        android.widget.HorizontalScrollView tabScroll = new android.widget.HorizontalScrollView(this);
        tabScroll.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        tabScroll.addView(tabs);
        page.addView(tabScroll, matchWrap());

        DhikrEntry[] entries = dhikrEntries(dhikrCategory);
        int[] colors = {Color.rgb(20, 42, 74), Color.rgb(52, 38, 24),
                Color.rgb(24, 66, 88), Color.rgb(44, 24, 74),
                Color.rgb(72, 45, 62), Color.rgb(30, 64, 52)};
        int[] borders = {GOLD, Color.rgb(251, 191, 36), Color.rgb(56, 189, 248),
                Color.rgb(192, 132, 252), Color.rgb(244, 114, 182), Color.rgb(74, 222, 128)};
        for (int i = 0; i < entries.length; i++) {
            final int index = i;
            DhikrEntry entry = entries[i];
            LinearLayout card = card(colors[i % colors.length], borders[i % borders.length]);
            addCardText(card, entry.text, 19, Color.WHITE, false);
            TextView counter = text("المتبقي: " + entry.remaining + "/" + entry.count, 18,
                    borders[i % borders.length], true);
            counter.setTag("dhikr_counter_" + i);
            counter.setGravity(Gravity.CENTER);
            card.addView(counter, matchWrap());
            addCardText(card, "فضله: " + entry.merit, 14, Color.rgb(251, 191, 36), false);
            addCardText(card, "المصدر: " + entry.source, 14, Color.rgb(56, 189, 248), false);
            card.setOnClickListener(v -> {
                if (entry.remaining > 0) {
                    entry.remaining--;
                    TextView current = card.findViewWithTag("dhikr_counter_" + index);
                    if (current != null) current.setText("المتبقي: " + entry.remaining + "/" + entry.count);
                    vibrate(entry.remaining == 0);
                }
            });
            page.addView(card, matchWrap());
        }
        if (entries.length > 0) {
            Button complete = button("أكملت أذكار التصنيف", GOLD, NAVY);
            complete.setOnClickListener(v -> RecordedAudio.play(MainActivity.this, R.raw.voice_dhikr_complete,
                    prefs.getInt("voice_volume", 100), prefs.getInt("speech_speed", 100), null));
            page.addView(complete, matchWrap());
        }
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
        int[] colors = {Color.rgb(20, 42, 74), Color.rgb(52, 38, 24),
                Color.rgb(24, 66, 88), Color.rgb(44, 24, 74),
                Color.rgb(72, 45, 62)};
        int[] borders = {GOLD, Color.rgb(251, 191, 36), Color.rgb(56, 189, 248),
                Color.rgb(192, 132, 252), Color.rgb(244, 114, 182)};
        for (int i = 0; i < cards.length; i++) {
            LinearLayout card = card(colors[i % colors.length], borders[i % borders.length]);
            addCardText(card, cards[i], 18, Color.WHITE, false);
            page.addView(card, matchWrap());
        }
    }

    private void buildNotificationsPage() {
        addText("تعمل التنبيهات عند سماح النظام بالتنبيهات الدقيقة. التنبيهات الصوتية مسجلة وتعمل دون إنترنت.", 15, Color.LTGRAY, false, 10);
        for (int i : new int[]{0, 2, 3, 4, 5}) {
            switchPref("تنبيه صلاة " + PrayerTimes.NAMES[i], "alarm_prayer_" + i, true);
            switchPref("قبل " + PrayerTimes.NAMES[i] + " بعشر دقائق", "alarm_before_" + i, true);
        }
        switchPref("تنبيه قبل الشروق بعشرين دقيقة", "alarm_sunrise", true);
        switchPref("تذكير أذكار الصباح", "alarm_morning", true);
        switchPref("تذكير أذكار المساء", "alarm_evening", true);
        switchPref("تذكير التسبيح كل ساعة", "alarm_hourly", true);
        Button test = button("جرّبي الصوت الآن", NAVY, GOLD);
        test.setOnClickListener(v -> playTestSound());
        page.addView(test, matchWrap());
        Button exact = button("السماح بالتنبيه الدقيق", NAVY, GOLD);
        exact.setOnClickListener(v -> requestExactAlarmAccess());
        page.addView(exact, matchWrap());
        Button save = button("تحديث مواعيد التنبيه", GOLD, NAVY);
        save.setOnClickListener(v -> { ReminderScheduler.schedule(this); Toast.makeText(this, "تم تحديث التنبيهات", Toast.LENGTH_SHORT).show(); });
        page.addView(save, matchWrap());
    }

    private void buildSettingsPage() {
        LinearLayout locationCard = card(Color.rgb(20, 42, 74), GOLD);
        addCardText(locationCard, "الموقع", 20, GOLD, true);
        Spinner cities = spinner(CITY_NAMES);
        cities.setSelection(Math.max(0, Math.min(CITY_NAMES.length - 1, prefs.getInt("city", 0))));
        cities.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            boolean first = true;
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (first) { first = false; return; }
                prefs.edit().putInt("city", position).apply();
                ReminderScheduler.schedule(MainActivity.this);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        locationCard.addView(cities, matchWrap());
        page.addView(locationCard, matchWrap());

        LinearLayout methodCard = card(Color.rgb(52, 38, 24), Color.rgb(251, 191, 36));
        addCardText(methodCard, "طريقة الحساب", 20, Color.rgb(251, 191, 36), true);
        addCardText(methodCard, "محلية — الفجر 18° والعشاء 17° والعصر الشافعي", 16, Color.WHITE, false);
        page.addView(methodCard, matchWrap());

        LinearLayout soundCard = card(Color.rgb(44, 24, 74), Color.rgb(192, 132, 252));
        addCardText(soundCard, "الصوت المسجل", 20, Color.rgb(192, 132, 252), true);
        addCardText(soundCard, "ar-SA-ZariyahNeural — تشغيل دون نت", 15, Color.WHITE, false);
        addTextControl(soundCard, "سرعة الصوت", "speech_speed", 100, 50, 150);
        addTextControl(soundCard, "مستوى الصوت", "voice_volume", 100, 0, 100);
        addTextControl(soundCard, "قوة الاهتزاز", "vibration", 45, 0, 100);
        Button sound = button("جرّبي الصوت الآن", NAVY, GOLD);
        sound.setOnClickListener(v -> playTestSound());
        soundCard.addView(sound, matchWrap());
        page.addView(soundCard, matchWrap());

        LinearLayout notificationCard = card(Color.rgb(24, 66, 88), Color.rgb(56, 189, 248));
        addCardText(notificationCard, "التنبيهات", 20, Color.rgb(56, 189, 248), true);
        for (int i : new int[]{0, 2, 3, 4, 5}) {
            addSwitchCard(notificationCard, "تنبيه صلاة " + PrayerTimes.NAMES[i], "alarm_prayer_" + i, true);
        }
        addSwitchCard(notificationCard, "أذكار الصباح", "alarm_morning", true);
        addSwitchCard(notificationCard, "أذكار المساء", "alarm_evening", true);
        addSwitchCard(notificationCard, "أذكار قبل الشروق", "alarm_sunrise", true);
        addSwitchCard(notificationCard, "أذكار قبل الغروب", "alarm_sunset", true);
        addSwitchCard(notificationCard, "قيام الليل", "alarm_night", true);
        addSwitchCard(notificationCard, "أذكار النوم", "alarm_sleep", true);
        Button exact = button("السماح بالتنبيه الدقيق", NAVY, GOLD);
        exact.setOnClickListener(v -> requestExactAlarmAccess());
        notificationCard.addView(exact, matchWrap());
        Button battery = button("استثناء توفير البطارية", NAVY, GOLD);
        battery.setOnClickListener(v -> requestBatteryOptimizationExemption());
        notificationCard.addView(battery, matchWrap());
        Button save = button("تحديث مواعيد التنبيه", GOLD, NAVY);
        save.setOnClickListener(v -> { ReminderScheduler.schedule(this); Toast.makeText(this, "تم جدولة التنبيهات", Toast.LENGTH_SHORT).show(); });
        notificationCard.addView(save, matchWrap());
        page.addView(notificationCard, matchWrap());
    }

    private void developerCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(cardBackground(Color.rgb(8, 18, 38), GOLD));
        addCardText(card, "المطور: إيهاب العامري", 18, GOLD, true);
        addCardText(card, "737672643", 18, Color.WHITE, true);
        page.addView(card, matchWrap());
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

    private void addTextControl(LinearLayout card, String label, String key, int defaultValue,
                                int minimum, int maximum) {
        addCardText(card, label, 15, Color.WHITE, false);
        SeekBar seek = new SeekBar(this);
        seek.setMax(maximum);
        seek.setProgress(prefs.getInt(key, defaultValue));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) prefs.edit().putInt(key, Math.max(minimum, progress)).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        card.addView(seek, matchWrap());
    }

    private void addSwitchCard(LinearLayout card, String label, String key, boolean defaultValue) {
        android.widget.Switch toggle = new android.widget.Switch(this);
        toggle.setText(label);
        toggle.setTextColor(Color.WHITE);
        toggle.setTextSize(16);
        toggle.setPadding(dp(8), dp(8), dp(8), dp(8));
        toggle.setChecked(prefs.getBoolean(key, defaultValue));
        toggle.setOnCheckedChangeListener((button, checked) -> {
            prefs.edit().putBoolean(key, checked).apply();
            ReminderScheduler.schedule(this);
        });
        card.addView(toggle, matchWrap());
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

    private void playTestSound() {
        RecordedAudio.play(this, R.raw.voice_greeting, prefs.getInt("voice_volume", 100),
                prefs.getInt("speech_speed", 100), null);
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

    private LinearLayout card(int background, int borderColor) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setBackground(cardBackground(background, borderColor));
        LinearLayout.LayoutParams lp = matchWrap();
        lp.setMargins(0, dp(5), 0, dp(5));
        card.setLayoutParams(lp);
        return card;
    }

    private android.graphics.drawable.GradientDrawable cardBackground(int background, int borderColor) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(background);
        d.setCornerRadius(dp(16));
        d.setStroke(dp(2), borderColor);
        return d;
    }

    private void addCardText(LinearLayout card, String value, int size, int color, boolean bold) {
        TextView item = text(value, size, color, bold);
        item.setPadding(dp(4), dp(4), dp(4), dp(4));
        card.addView(item, matchWrap());
    }

    private int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }

    private int indexOf(String[] values, String value) {
        for (int i = 0; i < values.length; i++) if (values[i].equals(value)) return i;
        return 0;
    }

    private static final class DhikrEntry {
        final String text, merit, source;
        final int count;
        int remaining;
        DhikrEntry(String text, int count, String merit, String source) {
            this.text = text;
            this.count = count;
            this.remaining = count;
            this.merit = merit;
            this.source = source;
        }
    }

    private DhikrEntry[] dhikrEntries(int category) {
        switch (category) {
            case 1:
                return new DhikrEntry[]{
                        new DhikrEntry("أمسينا وأمسى الملك لله، والحمد لله، لا إله إلا الله وحده لا شريك له، له الملك وله الحمد وهو على كل شيء قدير.", 1, "من قالها حين يمسي فمات دخل الجنة.", "رواه البخاري"),
                        new DhikrEntry("اللهم بك أمسينا وبك أصبحنا وبك نحيا وبك نموت وإليك المصير.", 1, "توكيل الأمر لله وحفظ القلب.", "رواه الترمذي"),
                        new DhikrEntry("اللهم إني أمسيت أشهدك وأشهد حملة عرشك وملائكتك وجميع خلقك أنك أنت الله لا إله إلا أنت وحدك لا شريك لك وأن محمدًا عبدك ورسولك.", 4, "حرز من الشرك.", "رواه أبو داود"),
                        new DhikrEntry("رضيت بالله رباً وبالإسلام ديناً وبمحمد ﷺ نبياً.", 3, "وجبت له الجنة.", "رواه مسلم"),
                        new DhikrEntry("أعوذ بكلمات الله التامات من شر ما خلق.", 3, "حفظ من الشر عند المساء.", "رواه مسلم"),
                        new DhikrEntry("اللهم إني أسألك العفو والعافية في الدنيا والآخرة.", 1, "خير الدنيا والآخرة.", "رواه أبو داود"),
                        new DhikrEntry("حسبي الله لا إله إلا هو عليه توكلت وهو رب العرش العظيم.", 7, "كفاه الله ما أهمه.", "رواه أبو داود"),
                        new DhikrEntry("آية الكرسي.", 1, "لا يزال معه حافظ من الله.", "رواه البخاري"),
                        new DhikrEntry("قل هو الله أحد والمعوذتان.", 3, "تكفيه بإذن الله.", "رواه أبو داود والترمذي"),
                        new DhikrEntry("سبحان الله وبحمده.", 100, "حطت خطاياه وإن كانت مثل زبد البحر.", "رواه مسلم")
                };
            case 2:
                return new DhikrEntry[]{
                        new DhikrEntry("أستغفر الله.", 3, "مغفرة الذنوب.", "القرآن والسنة"),
                        new DhikrEntry("اللهم أنت السلام ومنك السلام تباركت يا ذا الجلال والإكرام.", 1, "دعاء مشروع بعد الصلاة.", "رواه مسلم"),
                        new DhikrEntry("سبحان الله.", 33, "من التسبيحات المأثورة بعد الصلاة.", "رواه مسلم"),
                        new DhikrEntry("الحمد لله.", 33, "من التسبيحات المأثورة بعد الصلاة.", "رواه مسلم"),
                        new DhikrEntry("الله أكبر.", 34, "من التسبيحات المأثورة بعد الصلاة.", "رواه مسلم"),
                        new DhikrEntry("لا إله إلا الله وحده لا شريك له، له الملك وله الحمد وهو على كل شيء قدير.", 1, "غفر له ذنبه وإن كان مثل زبد البحر.", "رواه مسلم")
                };
            case 3:
                return new DhikrEntry[]{
                        new DhikrEntry("باسمك اللهم أموت وأحيا.", 1, "اعتصم بالله عند النوم.", "رواه البخاري"),
                        new DhikrEntry("اللهم أسلمت نفسي إليك، وفوضت أمري إليك، ووجهت وجهي إليك، ألجأت ظهري إليك رغبة ورهبة إليك.", 1, "من مات على هذه الوصية مات على الفطرة.", "رواه البخاري ومسلم"),
                        new DhikrEntry("اللهم قني عذابك يوم تبعث عبادك.", 3, "حفظ وذكر.", "رواه البخاري"),
                        new DhikrEntry("آية الكرسي.", 1, "حفظ لا ينقطع حتى تصبح.", "رواه البخاري"),
                        new DhikrEntry("قل هو الله أحد والمعوذتان.", 3, "تكفيك من كل شيء.", "رواه البخاري")
                };
            case 4:
                return new DhikrEntry[]{
                        new DhikrEntry("الحمد لله الذي أحيانا بعد ما أماتنا وإليه النشور.", 1, "شكر الله عند الاستيقاظ.", "رواه البخاري"),
                        new DhikrEntry("لا إله إلا الله وحده لا شريك له، له الملك وله الحمد وهو على كل شيء قدير.", 1, "صيامه وقيام احتمالي.", "رواه البخاري"),
                        new DhikrEntry("الحمد لله الذي رد علي روحي وعافاني في جسدي وأذن لي بذكره.", 1, "حمد لله على العافية.", "من أذكار الاستيقاظ")
                };
            case 5:
                return new DhikrEntry[]{
                        new DhikrEntry("سبحان الله وبحمده.", 100, "حطت خطاياه وإن كانت مثل زبد البحر.", "رواه مسلم"),
                        new DhikrEntry("اللهم اجعلني من التوابين واجعلني من المتطهرين.", 1, "دعاء عند الصباح.", "رواه الترمذي"),
                        new DhikrEntry("اللهم هذا الصباح أشرق به وفتحه بالنور والهدى.", 1, "ذكر مشروع قبل الشروق.", "أذكار مشروعه")
                };
            case 6:
                return new DhikrEntry[]{
                        new DhikrEntry("اللهم أجرني من النار.", 7, "دعاء مأثور.", "رواه أبو داود"),
                        new DhikrEntry("أستغفر الله وأتوب إليه.", 100, "من استغفر الله ماتاوب عليه.", "رواه مسلم"),
                        new DhikrEntry("اللهم آتنا في الدنيا حسنة وفي الآخرة حسنة وقنا عذاب النار.", 1, "من أعظم الأدعية.", "رواه البخاري ومسلم")
                };
            case 7:
                return new DhikrEntry[]{
                        new DhikrEntry("اللهم لك الحمد أنت نور السماوات والأرض ومن فيهما.", 1, "دعاء قيام الليل.", "رواه مسلم"),
                        new DhikrEntry("اللهم اغفر لي وارحمني واهدني وعافني وارزقني.", 1, "دعاء جامع.", "رواه مسلم"),
                        new DhikrEntry("سبحان الله والحمد لله ولا إله إلا الله والله أكبر.", 100, "ذكر يرفع الدرجات.", "رواه مسلم"),
                        new DhikrEntry("اللهم لك الحمد كله، لك الملك كله، بيدك الخير كله.", 1, "دعاء مبارك في الليل.", "رواه مسلم"),
                        new DhikrEntry("رب اغفر لي وتب علي إنك أنت التواب الرحيم.", 100, "استغفار وطلب التوبة.", "رواه الترمذي")
                };
            default:
                return new DhikrEntry[]{
                        new DhikrEntry("أصبحنا وأصبح الملك لله، والحمد لله، لا إله إلا الله وحده لا شريك له، له الملك وله الحمد وهو على كل شيء قدير.", 1, "من قالها موقناً بها ومات دخل الجنة.", "رواه البخاري ومسلم"),
                        new DhikrEntry("اللهم بك أصبحنا وبك أمسينا وبك نحيا وبك نموت وإليك النشور.", 1, "توكيل الأمر لله.", "رواه الترمذي"),
                        new DhikrEntry("اللهم إني أصبحت أشهدك وأشهد حملة عرشك وملائكتك وجميع خلقك أنك أنت الله لا إله إلا أنت وحدك لا شريك لك وأن محمدًا عبدك ورسولك.", 4, "حرز من الشرك.", "رواه أبو داود"),
                        new DhikrEntry("رضيت بالله رباً وبالإسلام ديناً وبمحمد ﷺ نبياً.", 3, "وجبت له الجنة.", "رواه أبو داود"),
                        new DhikrEntry("اللهم إني أسألك العفو والعافية في الدنيا والآخرة.", 1, "خير الدنيا والآخرة.", "رواه ابن ماجه"),
                        new DhikrEntry("أعوذ بكلمات الله التامات من شر ما خلق.", 3, "حفظ من الشر.", "رواه مسلم"),
                        new DhikrEntry("حسبي الله لا إله إلا هو عليه توكلت وهو رب العرش العظيم.", 7, "كفاه الله ما أهمه.", "رواه أبو داود"),
                        new DhikrEntry("آية الكرسي.", 1, "حفظ حتى المساء.", "رواه البخاري"),
                        new DhikrEntry("قل هو الله أحد والمعوذتان.", 3, "تكفيه بإذن الله.", "رواه الترمذي"),
                        new DhikrEntry("سبحان الله وبحمده.", 100, "حطت خطاياه وإن كانت مثل زبد البحر.", "رواه مسلم")
                };
        }
    }

    private String[] adviceCards() {
        return new String[]{
                "﴿أَلَا بِذِكْرِ اللَّهِ تَطْمَئِنُّ الْقُلُوبُ﴾ — الرعد: ٢٨\n\nقال رسول الله ﷺ: «الكلمة الطيبة صدقة» — متفق عليه\n\nنصيحة: اجعلي لسانك رطباً بذكر الله.",
                "﴿إِنَّ الصَّلَاةَ تَنْهَىٰ عَنِ الْفَحْشَاءِ وَالْمُنكَرِ﴾ — العنكبوت: ٤٥\n\nقال رسول الله ﷺ: «أحب الأعمال إلى الله أدومها وإن قل» — متفق عليه\n\nنصيحة: حافظي على الصلاة في وقتها.",
                "﴿فَاذْكُرُونِي أَذْكُرْكُمْ﴾ — البقرة: ١٥٢\n\nقال رسول الله ﷺ: «يسروا ولا تعسروا» — متفق عليه\n\nنصيحة: ابدئي يومك بحمد الله وشكره.",
                "قال رسول الله ﷺ: «إنما الأعمال بالنيات» — متفق عليه\n\nنصيحة: اختملي كل عمل نية صالحة؛ فالقليل بإخلاص يعلو.",
                "﴿وَمَن يَتَوَكَّلْ عَلَى اللَّهِ فَهُوَ حَسْبُهُ﴾ — الطلاق: ٣\n\nنصيحة: قفي لله، واجعلي الدعاء والمبادرة معًا.",
                "قال رسول الله ﷺ: «المؤمن القوي خير وأحب إلى الله من المؤمن الضعيف» — رواه مسلم\n\nنصيحة: اعتني بصحتك وعبادتك ووقتك."
        };
    }

    private String pageTitle(int screen) {
        String[] titles = {"", "منبه حنان للطاعة والذكر", "مواقيت الصلاة", "الأذكار", "التسبيح والتهليل",
                "اتجاه القبلة", "نصائح وأحاديث", "التنبيهات", "الإعدادات"};
        return titles[Math.max(0, Math.min(titles.length - 1, screen))];
    }
}
