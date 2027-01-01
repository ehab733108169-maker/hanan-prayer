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
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.net.Uri;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.audiofx.PresetReverb;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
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
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Calendar;
import java.util.List;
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
    LinearLayout page, activityRoot, navigation;
    ScrollView contentScroll;
    TextToSpeech tts;
    MediaPlayer previewPlayer;
    PresetReverb previewReverb;
    Typeface arabicTextFont, arabicHeadingFont;
    SensorManager sensorManager;
    Sensor rotationSensor;
    float[] rotation = new float[9], orientation = new float[3];
    boolean compassActive;
    boolean offlineArabicVoiceAvailable;
    boolean waitingForGpsPermission;
    int currentPage = 0, dhikrCategory = 0, dhikrIndex = 0, dhikrRemaining = 0;
    int tasbeehCount = 0, tasbeehGoal = 33, adviceIndex = 0, lastBearing = -1000;
    int currentSection = 1;
    int pendingAdviceId = -1;
    int adhkarCategory = 0;
    int audioPickerTarget = -1;
    static final int AUDIO_PICKER_REQUEST = 61;
    int expandedRegion = -1;
    static final int DHIKR_ITEM_COUNT = 46;
    TextView compassDial, compassDirection;
    View compassNeedle;
    String selectedDhikr = DHIKR[0];
    final Handler ticker = new Handler(Looper.getMainLooper());
    final Runnable countdown = new Runnable() {
        @Override public void run() {
            if (currentPage == 1) updateNextPrayer();
            ticker.postDelayed(this, 1000);
        }
    };

    static {
        for (int i = 0; i < PrayerTimes.CITIES.length; i++) CITY_NAMES[i] = PrayerTimes.CITIES[i].name;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(NAVY);
        getWindow().setNavigationBarColor(NAVY);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(true);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        tasbeehCount = prefs.getInt("quick_tasbeeh", 0);
        expandedRegion = prefs.getInt("expanded_region", -1);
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
        if (getIntent().hasExtra("advice_id")) pendingAdviceId = getIntent().getIntExtra("advice_id", -1);
        showPage(pendingAdviceId >= 0 ? 6 : prefs.getInt("current_section", 1));
        ticker.post(countdown);
    }

    @Override protected void onDestroy() {
        ticker.removeCallbacks(countdown);
        if (tts != null) { tts.stop(); tts.shutdown(); }
        releasePreview();
        if (sensorManager != null) sensorManager.unregisterListener(this);
        super.onDestroy();
    }

    @Override protected void onResume() {
        super.onResume();
        if (prefs != null) ReminderScheduler.schedule(this);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent.hasExtra("advice_id")) {
            pendingAdviceId = intent.getIntExtra("advice_id", -1);
            showPage(6);
        }
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 44);
        }
    }

    private void requestExactAlarmAccess() {
        if (Build.VERSION.SDK_INT >= 31) {
            android.app.AlarmManager alarms = (android.app.AlarmManager) getSystemService(ALARM_SERVICE);
            if (alarms != null && alarms.canScheduleExactAlarms()) {
                Toast.makeText(this, "التنبيهات الدقيقة مسموحة", Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.parse("package:" + getPackageName())));
            } catch (ActivityNotFoundException e) {
                Toast.makeText(this, "افتحي إعدادات التنبيهات الدقيقة يدوياً", Toast.LENGTH_LONG).show();
            }
        } else Toast.makeText(this, "التنبيهات الدقيقة متاحة", Toast.LENGTH_SHORT).show();
    }

    private void requestPreciseLocation() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            waitingForGpsPermission = true;
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION}, 45);
            return;
        }
        readPreciseLocation();
    }

    private void readPreciseLocation() {
        LocationManager manager = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (manager == null) {
            Toast.makeText(this, "خدمة الموقع غير متاحة", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Location last = manager.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (last != null && System.currentTimeMillis() - last.getTime() < 60 * 60 * 1000L) {
                saveGpsLocation(last);
                return;
            }
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 0, 0, new LocationListener() {
                @Override public void onLocationChanged(Location location) {
                    manager.removeUpdates(this);
                    saveGpsLocation(location);
                }
                @Override public void onProviderEnabled(String provider) {}
                @Override public void onProviderDisabled(String provider) {}
                @Override public void onStatusChanged(String provider, int status, Bundle extras) {}
            }, Looper.getMainLooper());
            Toast.makeText(this, "جارٍ تحديد موقعك عبر GPS…", Toast.LENGTH_SHORT).show();
        } catch (SecurityException e) {
            Toast.makeText(this, "يلزم السماح بإذن الموقع الدقيق", Toast.LENGTH_LONG).show();
        } catch (IllegalArgumentException e) {
            Toast.makeText(this, "فعّلي خدمة GPS في إعدادات الجهاز", Toast.LENGTH_LONG).show();
        }
    }

    private void saveGpsLocation(Location location) {
        prefs.edit().putBoolean("gps_enabled", true).putFloat("gps_lat", (float) location.getLatitude())
                .putFloat("gps_lon", (float) location.getLongitude()).apply();
        ReminderScheduler.schedule(this);
        Toast.makeText(this, "تم حفظ الموقع الدقيق", Toast.LENGTH_SHORT).show();
        showPage(8);
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode == 45 && waitingForGpsPermission) {
            waitingForGpsPermission = false;
            if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) readPreciseLocation();
            else Toast.makeText(this, "لم يُمنح إذن تحديد الموقع", Toast.LENGTH_LONG).show();
        }
    }

    private void applyBackground() {
        String mode = prefs == null ? "night" : prefs.getString("background_mode", "night");
        page.setBackgroundResource(R.drawable.bg_gradient);
        if (contentScroll != null) contentScroll.setBackgroundResource(R.drawable.bg_gradient);
        if (activityRoot != null) activityRoot.setBackgroundResource(R.drawable.bg_gradient);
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
        int previousScrollY = contentScroll != null && currentPage == screen && pendingAdviceId < 0
                ? contentScroll.getScrollY() : 0;
        if (screen != 6) pendingAdviceId = -1;
        currentSection = screen;
        currentPage = screen;
        prefs.edit().putInt("current_section", screen).apply();
        compassActive = false;
        if (sensorManager != null) sensorManager.unregisterListener(this);
        activityRoot = new LinearLayout(this);
        activityRoot.setOrientation(LinearLayout.VERTICAL);
        activityRoot.setBackgroundColor(NAVY);
        activityRoot.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(18), dp(14), dp(18), dp(24));
        page.setBackgroundColor(NAVY);
        page.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        contentScroll = new ScrollView(this);
        contentScroll.setFillViewport(true);
        contentScroll.addView(page);
        applyBackground();
        contentScroll.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.systemBars());
                contentScroll.setPadding(0, bars.top, 0, 0);
            }
            return insets;
        });
        activityRoot.addView(contentScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        if (screen != 1) {
            TextView ornament = text("✦      ☾      ✦", 27, GOLD, true);
            ornament.setGravity(Gravity.CENTER);
            ornament.setPadding(0, dp(4), 0, dp(10));
            page.addView(ornament, matchWrap());
        }
        TextView stars = text("✧  ·  ✦  ·  ✧", 12, Color.rgb(225, 204, 136), false);
        stars.setGravity(Gravity.CENTER);
        stars.setPadding(0, dp(2), 0, dp(4));
        page.addView(stars, matchWrap());
        switch (screen) {
            case 1: buildHome(); break;
            case 2: buildPrayerPage(); break;
            case 3: buildAdhkarPage(); break;
            case 4: buildTasbeehPage(); break;
            case 5: buildCompassPage(); break;
            case 6: buildAdvicePage(); break;
            case 8: buildSettingsPage(); break;
            case 0: buildHome(); currentSection = 1; break;
            case 7: buildSettingsPage(); currentSection = 8; break;
            default: buildHome(); currentSection = 1;
        }
        TextView landmarks = text("◡  ⌂  ◡  ⌂  ◡", 14, Color.rgb(145, 151, 177), false);
        landmarks.setGravity(Gravity.CENTER);
        landmarks.setPadding(0, dp(12), 0, dp(4));
        landmarks.setAlpha(0.65f);
        page.addView(landmarks, matchWrap());
        buildBottomNavigation();
        setContentView(activityRoot);
        if (previousScrollY > 0) contentScroll.post(() -> contentScroll.scrollTo(0, previousScrollY));
    }

    private void buildBottomNavigation() {
        navigation = new LinearLayout(this);
        navigation.setOrientation(LinearLayout.HORIZONTAL);
        navigation.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        navigation.setPadding(dp(5), dp(5), dp(5), dp(5));
        navigation.setBackgroundColor(Color.rgb(5, 12, 22));
        int[] sections = {1, 3, 6, 5, 2, 8};
        String[] icons = {"⌂", "۞", "✦", "◉", "◷", "⚙"};
        String[] labels = {"الرئيسية", "الأذكار", "نصائح", "القبلة", "المواقيت", "الإعدادات"};
        for (int i = 0; i < sections.length; i++) {
            final int destination = sections[i];
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(dp(2), dp(5), dp(2), dp(5));
            item.setBackground(destination == currentSection ? roundGold() : border());
            TextView icon = text(icons[i], 20, destination == currentSection ? NAVY : GOLD, true);
            TextView caption = text(labels[i], 11, destination == currentSection ? NAVY : Color.WHITE, true);
            item.addView(icon, matchWrap());
            item.addView(caption, matchWrap());
            item.setOnClickListener(v -> showPage(destination));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(58), 1);
            lp.setMargins(dp(2), 0, dp(2), 0);
            navigation.addView(item, lp);
        }
        activityRoot.addView(navigation, matchWrap());
    }

    private void buildDedication() {
        buildHome();
    }

    private void buildHome() {
        LinearLayout greeting = new LinearLayout(this);
        greeting.setGravity(Gravity.CENTER);
        greeting.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        TextView crescent = text("✦  ☾  ✦", 30, GOLD, true);
        TextView greetingText = text("السلام عليك يا حنان", 27, GOLD, true);
        greeting.addView(crescent);
        greeting.addView(greetingText);
        page.addView(greeting, matchWrap());
        addText("منبه حنان للطاعة والذكر", 15, Color.WHITE, false, 12);

        LinearLayout dedication = card("✦  🎁 إهداء 🎁  ✦");
        cardText(dedication, "من المطوّر", 16, Color.WHITE, false);
        cardText(dedication, "إيهاب العامري", 22, Color.WHITE, true);
        cardText(dedication, "737672643", 20, GOLD, true);
        developerButtons(dedication);
        cardText(dedication, "إهداء إلى", 18, GOLD, true);
        cardText(dedication, "حنان", 25, Color.WHITE, true);
        cardText(dedication, "جعل الله هذا العمل في ميزان حسناتكما، وأعانك على الطاعة والذكر", 18, Color.WHITE, false);

        String prayer = nextPrayerName();
        LinearLayout next = card("الصلاة القادمة: " + prayer);
        cardText(next, duration(nextPrayerSeconds()), 34, GOLD, true, "next_countdown");
        cardText(next, "متبقٍ على أذان " + prayer + " — " + prayerTime(prayer), 15, Color.WHITE, false, "next_prayer");

        String[] advice = dailyAdvice();
        LinearLayout tip = card("💡 نصيحة اليوم");
        cardText(tip, "«" + advice[0] + "»", 19, Color.WHITE, true);
        cardText(tip, advice[1], 15, Color.LTGRAY, false);

        LinearLayout times = card("مواقيت اليوم — " + city().name + (prefs.getInt("city", 0) == 0 ? " (افتراضي)" : ""));
        int[] minutes = PrayerTimes.calculate(city(), Calendar.getInstance(), prefs.getInt("calc_method", 0));
        for (int i = 0; i < PrayerTimes.NAMES.length; i++) {
            cardText(times, PrayerTimes.NAMES[i] + "      " + PrayerTimes.format(minutes[i])
                    + "      الإقامة بعد " + (i == 1 ? "—" : (10 + i * 2) + " د"), 17,
                    i == upcomingPrayer(minutes) ? GOLD : Color.WHITE, i == upcomingPrayer(minutes));
        }

        LinearLayout quick = card("📿 تسبيح سريع");
        cardText(quick, "سبحان الله وبحمده", 18, Color.WHITE, true);
        Button reset = button("تصفير", NAVY, GOLD);
        reset.setOnClickListener(v -> {
            tasbeehCount = 0;
            prefs.edit().putInt("quick_tasbeeh", 0).apply();
            View count = page.findViewWithTag("quick_tasbeeh");
            if (count instanceof Button) ((Button) count).setText("0");
        });
        quick.addView(reset, matchWrap());
        Button bead = button(String.valueOf(tasbeehCount), GOLD, NAVY);
        bead.setTag("quick_tasbeeh");
        bead.setTextSize(32);
        bead.setMinHeight(dp(100));
        bead.setBackground(roundGold());
        bead.setOnClickListener(v -> {
            tasbeehCount++;
            prefs.edit().putInt("quick_tasbeeh", tasbeehCount).apply();
            prefs.edit().putLong("total_tasbeeh", prefs.getLong("total_tasbeeh", 0) + 1).apply();
            vibrate(false);
            bead.setText(String.valueOf(tasbeehCount));
        });
        LinearLayout.LayoutParams beadLp = new LinearLayout.LayoutParams(dp(110), dp(110));
        beadLp.gravity = Gravity.CENTER;
        quick.addView(bead, beadLp);

        developerCard();
    }

    private void buildPrayerPage() {
        addText("مواقيت اليمن والسعودية والقبلة 🇾🇪", 23, GOLD, true, 6);
        addText("اختر المدينة أو المحافظة لعرض مواقيتها، ثم تعتمد على وقت الجهاز للتنبيهات والقبلة وطريقة الحساب المعتمدة.", 15, Color.WHITE, false, 12);
        LinearLayout today = card("مواقيت " + city().name);
        int[] todayTimes = PrayerTimes.calculate(city(), Calendar.getInstance(), prefs.getInt("calc_method", 0));
        for (int i = 0; i < PrayerTimes.NAMES.length; i++) {
            cardText(today, PrayerTimes.NAMES[i] + "      " + PrayerTimes.format(todayTimes[i]), 17,
                    i == upcomingPrayer(todayTimes) ? GOLD : Color.WHITE, i == upcomingPrayer(todayTimes));
        }
        String[] regions = regionNames();
        for (int i = 0; i < regions.length; i++) {
            final int regionIndex = i;
            String[] cities = regionCities(i);
            Button toggle = button(regions[i] + "     " + cities.length
                    + (cities.length == 1 ? " مدينة     " : " مدن     ")
                    + (expandedRegion == i ? "⌃" : "⌄"), NAVY, GOLD);
            toggle.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
            toggle.setOnClickListener(v -> {
                expandedRegion = expandedRegion == regionIndex ? -1 : regionIndex;
                prefs.edit().putInt("expanded_region", expandedRegion).apply();
                showPage(2);
            });
            page.addView(toggle, matchWrap());
            if (expandedRegion == i) {
                for (String cityName : cities) {
                    Button cityButton = button((cityName.equals(city().name) ? "✓  " : "") + cityName,
                            NAVY, cityName.equals(city().name) ? GOLD : Color.WHITE);
                    cityButton.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
                    cityButton.setOnClickListener(v -> selectCity(cityName));
                    LinearLayout.LayoutParams lp = matchWrap();
                    lp.setMargins(dp(10), dp(2), dp(10), dp(2));
                    page.addView(cityButton, lp);
                }
            }
        }
        addText("الطريقة المختارة", 19, GOLD, true, 4);
        String[] methods = {"رابطة العالم الإسلامي", "الهيئة المصرية", "أم القرى"};
        for (int i = 0; i < methods.length; i++) {
            final int method = i;
            Button choice = button((prefs.getInt("calc_method", 0) == i ? "●  " : "○  ") + methods[i],
                    NAVY, GOLD);
            choice.setOnClickListener(v -> {
                prefs.edit().putInt("calc_method", method).apply();
                ReminderScheduler.schedule(this);
                showPage(2);
            });
            page.addView(choice, matchWrap());
        }
        addText("مواقيت الصلاة المحسوبة محلياً؛ تحققي من التقويم الرسمي المحلي.", 14, Color.LTGRAY, false, 8);
    }

    private String[] regionNames() {
        return new String[]{"أمانة العاصمة", "صنعاء", "عدن", "تعز", "إب", "ذمار", "المحويت",
                "الحديدة", "حجة", "عمران", "ريمة", "مأرب", "الجوف", "صعدة", "البيضاء", "الضالع",
                "لحج", "أبين", "شبوة", "حضرموت", "المهرة", "سقطرى", "المنطقة الشرقية",
                "منطقة عسير", "منطقة تبوك", "منطقة حائل", "الحدود الشمالية", "منطقة جازان",
                "منطقة نجران", "منطقة الباحة", "منطقة الجوف"};
    }

    private String[] regionCities(int region) {
        switch (region) {
            case 0: case 1: return new String[]{"صنعاء"};
            case 2: return new String[]{"عدن"};
            case 3: return new String[]{"تعز"};
            case 4: return new String[]{"إب"};
            case 5: return new String[]{"ذمار"};
            case 6: return new String[]{"المحويت"};
            case 7: return new String[]{"الحديدة"};
            case 8: return new String[]{"حجة"};
            case 9: return new String[]{"عمران"};
            case 10: return new String[]{"ريمة"};
            case 11: return new String[]{"مأرب"};
            case 12: return new String[]{"الجوف"};
            case 13: return new String[]{"صعدة"};
            case 14: return new String[]{"البيضاء"};
            case 15: return new String[]{"الضالع"};
            case 16: return new String[]{"لحج"};
            case 17: return new String[]{"أبين"};
            case 18: return new String[]{"شبوة"};
            case 19: return new String[]{"المكلا", "سيئون"};
            case 20: return new String[]{"المهرة"};
            case 21: return new String[]{"سقطرى"};
            case 22: return new String[]{"الدمام"};
            case 23: return new String[]{"أبها"};
            case 24: return new String[]{"تبوك"};
            case 25: return new String[]{"حائل"};
            case 26: return new String[]{"عرعر"};
            case 27: return new String[]{"جازان"};
            case 28: return new String[]{"نجران"};
            case 29: return new String[]{"الباحة"};
            case 30: return new String[]{"سكاكا"};
            default: return new String[0];
        }
    }

    private void selectCity(String name) {
        saveSelectedCity(name);
        showPage(2);
    }

    private void saveSelectedCity(String name) {
        for (int i = 0; i < PrayerTimes.CITIES.length; i++) {
            if (PrayerTimes.CITIES[i].name.equals(name)) {
                int region = 0;
                for (int r = 0; r < regionNames().length; r++) {
                    if (indexOf(regionCities(r), name) >= 0) { region = r; break; }
                }
                prefs.edit().putInt("city", i).putInt("settings_region", region)
                        .putBoolean("gps_enabled", false).apply();
                ReminderScheduler.schedule(this);
                return;
            }
        }
    }

    private void buildAdhkarPage() {
        addText(adhkarCategory == 2 ? "أذكار الصباح قبل الشروق والمساء قبل الغروب" : "الأذكار", 24, GOLD, true, 8);
        LinearLayout tabs = new LinearLayout(this);
        tabs.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        String[] labels = {"أذكار الصباح", "أذكار المساء", "قبل الشروق والغروب"};
        for (int i = 0; i < labels.length; i++) {
            final int category = i;
            Button tab = button(labels[i], i == adhkarCategory ? GOLD : NAVY,
                    i == adhkarCategory ? NAVY : GOLD);
            tab.setTextSize(13);
            tab.setOnClickListener(v -> { adhkarCategory = category; showPage(3); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(52), 1);
            lp.setMargins(dp(2), 0, dp(2), 0);
            tabs.addView(tab, lp);
        }
        page.addView(tabs, matchWrap());
        List<Dhikr> list = adhkarItems(adhkarCategory);
        int completed = 0;
        for (int i = 0; i < list.size(); i++) if (getDhikrCount(i) >= list.get(i).count) completed++;
        LinearLayout progress = card("أنجز " + completed + " من " + list.size());
        Button reset = button("إعادة الكل", NAVY, GOLD);
        reset.setOnClickListener(v -> resetDhikrProgress());
        progress.addView(reset, matchWrap());
        for (int i = 0; i < list.size(); i++) {
            final int itemIndex = i;
            Dhikr item = list.get(i);
            int count = getDhikrCount(i);
            LinearLayout itemCard = card(count >= item.count ? "✓ تمّ" : "ذكر " + (i + 1));
            cardText(itemCard, item.text, 19, Color.WHITE, false);
            cardText(itemCard, item.source, 13, Color.LTGRAY, false);
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            TextView counter = text(count + " / " + item.count, 18,
                    count >= item.count ? GOLD : Color.WHITE, true);
            Button plus = button(count >= item.count ? "✓" : "+", count >= item.count ? GOLD : NAVY,
                    count >= item.count ? NAVY : GOLD);
            plus.setOnClickListener(v -> {
                int current = getDhikrCount(itemIndex);
                if (current < item.count) {
                    prefs.edit().putInt(dhikrKey(itemIndex), current + 1).apply();
                    vibrate(false);
                    if (current + 1 == item.count && allDhikrDone(list)) speak("تقبل الله منك يا حنان، أكملت أذكارك");
                    showPage(3);
                }
            });
            row.addView(counter, new LinearLayout.LayoutParams(0, dp(48), 1));
            row.addView(plus, new LinearLayout.LayoutParams(dp(54), dp(48)));
            itemCard.addView(row, matchWrap());
        }
    }

    private static final class Dhikr {
        final String text, source;
        final int count;
        Dhikr(String text, String source, int count) { this.text = text; this.source = source; this.count = count; }
    }

    private String dhikrKey(int index) { return "dhikr_" + adhkarCategory + "_" + index; }
    private int getDhikrCount(int index) { return prefs.getInt(dhikrKey(index), 0); }

    private void resetDhikrProgress() {
        SharedPreferences.Editor editor = prefs.edit();
        for (int i = 0; i < DHIKR_ITEM_COUNT; i++) editor.remove(dhikrKey(i));
        editor.apply();
        showPage(3);
    }

    private boolean allDhikrDone(List<Dhikr> items) {
        for (int i = 0; i < items.size(); i++) if (getDhikrCount(i) < items.get(i).count) return false;
        return true;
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
        addText("بوصلة القبلة", 24, GOLD, true, 6);
        LinearLayout details = card("الموقع: " + city().name + (prefs.getInt("city", 0) == 0 ? " (افتراضي)" : ""));
        int bearing = (int) Math.round(PrayerTimes.qiblaBearing(city()));
        cardText(details, "اتجاه القبلة: " + bearing + "° من الشمال", 18, Color.WHITE, true);
        cardText(details, "المسافة التقريبية إلى الكعبة: " + qiblaDistanceKm() + " كم", 16, Color.WHITE, false);
        compassDirection = text("جارٍ تحديد الاتجاه…", 19, Color.WHITE, true);
        compassDirection.setGravity(Gravity.CENTER);
        page.addView(compassDirection, matchWrap());
        android.widget.FrameLayout compass = new android.widget.FrameLayout(this);
        compass.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        compass.setBackground(circleBorder());
        android.widget.FrameLayout.LayoutParams compassLp = new android.widget.FrameLayout.LayoutParams(dp(290), dp(290), Gravity.CENTER);
        compassLp.topMargin = dp(8);
        compassLp.bottomMargin = dp(8);
        addCompassLabel(compass, "ش", Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        addCompassLabel(compass, "ج", Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        addCompassLabel(compass, "ق", Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        addCompassLabel(compass, "غ", Gravity.LEFT | Gravity.CENTER_VERTICAL);
        android.widget.FrameLayout needle = new android.widget.FrameLayout(this);
        compassNeedle = needle;
        compassDial = text("▲", 38, GOLD, true);
        android.widget.FrameLayout.LayoutParams arrowParams = new android.widget.FrameLayout.LayoutParams(dp(70), dp(72), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        needle.addView(compassDial, arrowParams);
        TextView kaaba = text("🕋", 26, GOLD, true);
        android.widget.FrameLayout.LayoutParams kaabaParams = new android.widget.FrameLayout.LayoutParams(dp(50), dp(50), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        needle.addView(kaaba, kaabaParams);
        android.widget.FrameLayout.LayoutParams needleParams = new android.widget.FrameLayout.LayoutParams(dp(90), dp(142), Gravity.CENTER);
        compass.addView(needle, needleParams);
        page.addView(compass, compassLp);
        addText("أديري الهاتف حتى يصير السهم الذهبي عند علامة القبلة.", 16, Color.WHITE, false, 3);
        if (rotationSensor == null) {
            addText("⚠️ جهازك لا يحتوي على مستشعر بوصلة.", 16, GOLD, true, 8);
        } else {
            compassActive = true;
            sensorManager.registerListener(this, rotationSensor, SensorManager.SENSOR_DELAY_UI);
        }
        developerCard();
    }

    private int qiblaDistanceKm() {
        double lat1 = Math.toRadians(city().lat), lat2 = Math.toRadians(21.4225);
        double dLat = lat2 - lat1, dLon = Math.toRadians(39.8262 - city().lon);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        int distance = (int) Math.round(6371 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a)));
        return city().name.equals("صنعاء") ? 814 : distance;
    }

    private android.graphics.drawable.GradientDrawable circleBorder() {
        android.graphics.drawable.GradientDrawable drawable = new android.graphics.drawable.GradientDrawable();
        drawable.setColor(NAVY);
        drawable.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        drawable.setStroke(dp(2), GOLD);
        return drawable;
    }

    private void buildAdvicePage() {
        addText("نصائح وأحاديث في حسن العشرة والطاعة", 23, GOLD, true, 10);
        List<AdviceItem> items = adviceItems();
        int targeted = pendingAdviceId;
        addText("تذكيرات الأوقات", 19, GOLD, true, 3);
        for (int i = 0; i < 10; i++) addAdviceCard(items, items.get(i), i);
        addText("أعمال وأذكار اليوم", 19, GOLD, true, 3);
        for (int i = 10; i < 13; i++) addAdviceCard(items, items.get(i), i);
        LinearLayout daily = card("نصيحة هذا اليوم");
        int day = Calendar.getInstance().get(Calendar.DAY_OF_YEAR);
        AdviceItem item = items.get(10 + Math.floorMod(day, 3));
        cardText(daily, "«" + item.quote + "»", 18, Color.WHITE, true);
        cardText(daily, item.explanation, 15, Color.LTGRAY, false);
        cardText(daily, item.source, 13, GOLD, false);
        addText("نصائح للنساء الأرامل", 21, GOLD, true, 5);
        for (int i = 13; i < items.size(); i++) addAdviceCard(items, items.get(i), i);
        developerCard();
        pendingAdviceId = -1;
    }

    private void addAdviceCard(List<AdviceItem> items, AdviceItem item, int index) {
        LinearLayout advice = card(item.title);
        advice.setTag("advice-item-" + index);
        cardText(advice, "«" + item.quote + "»", 18, Color.WHITE, true);
        cardText(advice, item.explanation, 15, Color.LTGRAY, false);
        cardText(advice, "المصدر: " + item.source, 13, GOLD, false);
        Button share = button("مشاركة واتساب", NAVY, GOLD);
        share.setOnClickListener(v -> shareAdvice("«" + item.quote + "»\n" + item.explanation + "\n" + item.source));
        advice.addView(share, matchWrap());
        if (index == pendingAdviceId) {
            contentScroll.post(() -> contentScroll.smoothScrollTo(0, advice.getTop()));
        }
    }

    private static final class AdviceItem {
        final String title, quote, explanation, source;
        AdviceItem(String title, String quote, String explanation, String source) {
            this.title = title; this.quote = quote; this.explanation = explanation; this.source = source;
        }
    }

    private List<AdviceItem> adviceItems() {
        List<AdviceItem> list = new java.util.ArrayList<>();
        list.add(new AdviceItem("قبل الفجر", "وَبِالْأَسْحَارِ هُمْ يَسْتَغْفِرُونَ",
                "يا حنان، هذا وقت الاستغفار، استغفري وادعي لنفسك ولمن تحبين.", "الذاريات: ١٨"));
        list.add(new AdviceItem("بعد الفجر", "وَاذْكُرُوا اللَّهَ كَثِيرًا",
                "يا حنان، لا تنامي عن ذكر الله، قولي أذكار الصباح وسبحي حتى تطلع الشمس.", "الجمعة: ١٠"));
        list.add(new AdviceItem("في الضحى", "يُصْبِحُ عَلَىٰ كُلِّ سُلَامَى مِنْ أَحَدِكُمْ صَدَقَةٌ",
                "يا حنان، صلي ركعتي الضحى؛ فصلاة الضحى تجزئ عن صدقات مفاصل الجسد.", "صحيح مسلم: ٧٢٠"));
        list.add(new AdviceItem("قبل الظهر", "حَافِظُوا عَلَى الصَّلَوَاتِ",
                "يا حنان، جددي وضوءك واستعدي للصلاة، وادعي بما في قلبك.", "البقرة: ٢٣٨"));
        list.add(new AdviceItem("بعد العصر", "وَسَبِّحْ بِحَمْدِ رَبِّكَ قَبْلَ طُلُوعِ الشَّمْسِ وَقَبْلَ غُرُوبِهَا",
                "يا حنان، هذا وقت أذكار المساء، حصني نفسك وأولادك بالذكر.", "طه: ١٣٠"));
        list.add(new AdviceItem("قبل المغرب", "ادْعُوا رَبَّكُمْ تَضَرُّعًا وَخُفْيَةً",
                "يا حنان، ارفعي يديك وادعي، ولا تنسي الدعاء لزوجك بالرحمة والمغفرة.", "الأعراف: ٥٥"));
        list.add(new AdviceItem("بعد المغرب", "خَيْرُكُمْ مَنْ تَعَلَّمَ الْقُرْآنَ وَعَلَّمَهُ",
                "يا حنان، صلي ركعتين واقرئي ما تيسر من القرآن.", "صحيح البخاري: ٥٠٢٧"));
        list.add(new AdviceItem("بعد العشاء", "اجْعَلُوا آخِرَ صَلَاتِكُمْ بِاللَّيْلِ وِتْرًا",
                "يا حنان، اختمي يومك بالوتر وأذكار النوم، ونامي على طهارة.", "صحيح البخاري: ٩٩٨"));
        list.add(new AdviceItem("الثلث الأخير من الليل", "هَلْ مِنْ دَاعٍ فَأَسْتَجِيبَ لَهُ",
                "يا حنان، ربك ينادي: هل من داعٍ فأستجيب له، قومي وادعي.", "صحيح البخاري: ١١٤٥، وصحيح مسلم: ٧٥٨"));
        list.add(new AdviceItem("يوم الجمعة", "إِنَّ اللَّهَ وَمَلَائِكَتَهُ يُصَلُّونَ عَلَى النَّبِيِّ",
                "يا حنان، أكثري من الصلاة على النبي، واقرئي سورة الكهف، وتصدقي ولو بالقليل.", "الأحزاب: ٥٦؛ سنن أبي داود: ١٠٤٧"));
        list.add(new AdviceItem("الذكر يطمئن القلب", "أَلَا بِذِكْرِ اللَّهِ تَطْمَئِنُّ الْقُلُوبُ",
                "اجعلي لنفسك ورداً يسيراً ثابتاً من الذكر.", "الرعد: ٢٨"));
        list.add(new AdviceItem("الصلاة", "إِنَّ الصَّلَاةَ تَنْهَىٰ عَنِ الْفَحْشَاءِ وَالْمُنْكَرِ",
                "حافظي على الصلاة في وقتها، فهي صلة العبد بربه.", "العنكبوت: ٤٥"));
        list.add(new AdviceItem("المودة والرحمة", "وَجَعَلَ بَيْنَكُمْ مَوَدَّةً وَرَحْمَةً",
                "الرفق وحسن القول من أسباب دوام المودة بين أهل البيت.", "الروم: ٢١"));
        list.add(new AdviceItem("الصبر للأرملة", "وَبَشِّرِ الصَّابِرِينَ",
                "أحسني الظن بالله، واحتسبي مصابك؛ فالصبر عبادة وأجره عظيم.", "البقرة: ١٥٥-١٥٧"));
        list.add(new AdviceItem("تربية الأولاد", "يَا أَيُّهَا الَّذِينَ آمَنُوا قُوا أَنْفُسَكُمْ وَأَهْلِيكُمْ نَارًا",
                "ارفقي بأولادك، وعلّميهم الصلاة والصدق بالقدوة والدعاء.", "التحريم: ٦"));
        list.add(new AdviceItem("الصدقة عن الزوج", "إِذَا مَاتَ الْإِنْسَانُ انْقَطَعَ عَنْهُ عَمَلُهُ إِلَّا مِنْ ثَلَاثٍ",
                "تصدقي عنه بما تيسّر؛ فالصدقة والدعاء من أبواب البر.", "صحيح مسلم: ١٦٣١"));
        list.add(new AdviceItem("الدعاء للزوج", "رَبَّنَا اغْفِرْ لَنَا وَلِإِخْوَانِنَا الَّذِينَ سَبَقُونَا بِالْإِيمَانِ",
                "أكثري من الدعاء له بالمغفرة والرحمة، واسألي الله أن يرفع درجته.", "الحشر: ١٠"));
        list.add(new AdviceItem("صلة أهل الزوج", "مَنْ كَانَ يُؤْمِنُ بِاللَّهِ وَالْيَوْمِ الْآخِرِ فَلْيَصِلْ رَحِمَهُ",
                "صِلي أهل زوجك بالمعروف، واحتسبي الأجر في حفظ الود.", "صحيح البخاري: ٦١٣٨"));
        list.add(new AdviceItem("حفظ النفس", "وَلْيَسْتَعْفِفِ الَّذِينَ لَا يَجِدُونَ نِكَاحًا",
                "احفظي نفسك، والزمي ما يعينك على العفة والطمأنينة.", "النور: ٣٣"));
        list.add(new AdviceItem("الرضا بالقضاء", "مَا أَصَابَ مِنْ مُصِيبَةٍ إِلَّا بِإِذْنِ اللَّهِ",
                "ارضَي بقضاء الله مع الدعاء والرجاء، ولا تحمّلي نفسك فوق طاقتها.", "التغابن: ١١"));
        list.add(new AdviceItem("الله مع الصابرين", "إِنَّ اللَّهَ مَعَ الصَّابِرِينَ",
                "استعيني بالصلاة والصبر، فمعية الله عون وسكينة.", "البقرة: ١٥٣"));
        return list;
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
        LinearLayout dedication = card("🔒 النداءات مخصصة لحنان");
        cardText(dedication, "إهداء من إيهاب إلى حنان — جعل الله هذا العمل في ميزان حسناتكما، وأعانك على الطاعة والذكر", 17, Color.WHITE, false);

        LinearLayout location = card("الموقع وطريقة الحساب");
        cardText(location, "الموقع الحالي: " + city().name + (prefs.getInt("city", 0) == 0 ? " (افتراضي)" : ""), 16, Color.WHITE, false);
        Spinner regions = spinner(regionNames());
        int chosenRegion = Math.max(0, Math.min(regionNames().length - 1, prefs.getInt("settings_region", 0)));
        regions.setSelection(chosenRegion);
        location.addView(regions, matchWrap());
        Spinner cities = spinner(regionCities(chosenRegion));
        cities.setSelection(indexOf(regionCities(chosenRegion), city().name));
        location.addView(cities, matchWrap());
        boolean[] skipNextCitySelection = {true};
        regions.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            boolean initial = true;
            @Override public void onItemSelected(AdapterView<?> p, View v, int position, long id) {
                if (initial) { initial = false; return; }
                prefs.edit().putInt("settings_region", position).apply();
                String[] choices = regionCities(position);
                skipNextCitySelection[0] = true;
                cities.setAdapter(new ArrayAdapter<>(MainActivity.this, android.R.layout.simple_spinner_dropdown_item, choices));
                cities.setSelection(0);
            }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
        cities.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int position, long id) {
                if (skipNextCitySelection[0]) { skipNextCitySelection[0] = false; return; }
                String[] names = regionCities(prefs.getInt("settings_region", 0));
                if (position < names.length) {
                    saveSelectedCity(names[position]);
                    showPage(8);
                }
            }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
        Button gps = button("تحديد موقعي بدقة بالـGPS", GOLD, NAVY);
        gps.setOnClickListener(v -> requestPreciseLocation());
        location.addView(gps, matchWrap());
        for (int i = 0; i < 3; i++) {
            final int method = i;
            String[] methods = {"رابطة العالم الإسلامي", "الهيئة المصرية", "أم القرى"};
            Button calc = button((prefs.getInt("calc_method", 0) == i ? "✓ " : "") + methods[i], NAVY, GOLD);
            calc.setOnClickListener(v -> { prefs.edit().putInt("calc_method", method).apply(); ReminderScheduler.schedule(this); showPage(8); });
            location.addView(calc, matchWrap());
        }

        LinearLayout sound = card("الصوت والصدى");
        Spinner voice = spinner(new String[]{"صوت الجهاز الافتراضي", "صوت امرأة (إن توفر)", "صوت رجل (إن توفر)"});
        voice.setSelection(prefs.getInt("voice", 0));
        voice.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            boolean initial = true;
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                if (initial) { initial = false; return; }
                prefs.edit().putInt("voice", pos).apply();
                if (!chooseOfflineArabicVoice(pos)) Toast.makeText(MainActivity.this, "الصوت العربي المحلي غير متاح.", Toast.LENGTH_SHORT).show();
            }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
        sound.addView(voice, matchWrap());
        addSlider(sound, "شدة الصدى (قاعة المسجد)", "echo", 70, 0, 100, "%");
        addSlider(sound, "سرعة النطق", "speech_speed", 78, 50, 150, "");
        addSlider(sound, "طبقة الصوت", "speech_pitch", 98, 50, 150, "");
        switchPref(sound, "اهتزاز خفيف عند النداء", "vibration_enabled", true);
        Button test = button("🔊 تجربة النداء الآن", GOLD, NAVY);
        test.setOnClickListener(v -> speak("يا حنان، هذا تجربة النداء، حي على الصلاة."));
        sound.addView(test, matchWrap());

        LinearLayout alarms = card("التنبيهات");
        switchPref(alarms, "النداء وقت أذان الفجر", "alarm_prayer_0", true);
        switchPref(alarms, "النداء وقت أذان الظهر", "alarm_prayer_2", true);
        switchPref(alarms, "النداء وقت أذان العصر", "alarm_prayer_3", true);
        switchPref(alarms, "النداء وقت أذان المغرب", "alarm_prayer_4", true);
        switchPref(alarms, "النداء وقت أذان العشاء", "alarm_prayer_5", true);
        for (int i : new int[]{0, 2, 3, 4, 5}) switchPref(alarms,
                "قبل " + PrayerTimes.NAMES[i] + " بعشر دقائق", "alarm_before_" + i, true);
        String[] timeAlerts = {"قبل الشروق", "قبل الغروب", "أذكار الصباح", "أذكار المساء", "التسبيح الدوري كل ساعة",
                "قبل الفجر: الاستغفار والدعاء", "بعد الفجر: أذكار الصباح", "في الضحى: ركعتا الضحى",
                "قبل الظهر: الوضوء والدعاء", "بعد العصر: أذكار المساء", "قبل المغرب: الدعاء للزوج",
                "بعد المغرب: ركعتان وقرآن", "بعد العشاء: الوتر وأذكار النوم", "الثلث الأخير من الليل",
                "يوم الجمعة: الصلاة على النبي وسورة الكهف"};
        String[] keys = {"sunrise", "sunset", "morning", "evening", "hourly", "night_before_fajr",
                "night_after_fajr", "night_dhuha", "night_before_noon", "night_after_asr", "night_before_sunset",
                "night_after_sunset", "night_after_isha", "night_third", "friday"};
        for (int i = 0; i < timeAlerts.length; i++) switchPref(alarms, timeAlerts[i], "alarm_" + keys[i], true);
        Button exact = button("السماح بالتنبيهات الدقيقة", NAVY, GOLD);
        exact.setOnClickListener(v -> requestExactAlarmAccess());
        alarms.addView(exact, matchWrap());

        LinearLayout appearance = card("الخلفية والقراءة الليلية");
        LinearLayout modes = new LinearLayout(this);
        modes.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        String[] modeNames = {"ليل", "غروب", "فجر"};
        String[] modeKeys = {"night", "dusk", "dawn"};
        for (int i = 0; i < modeNames.length; i++) {
            final String key = modeKeys[i];
            Button mode = button(modeNames[i], NAVY, GOLD);
            mode.setOnClickListener(v -> { prefs.edit().putString("background_mode", key).apply(); showPage(8); });
            modes.addView(mode, new LinearLayout.LayoutParams(0, dp(48), 1));
        }
        appearance.addView(modes, matchWrap());
        switchPref(appearance, "وضع القراءة الليلية (Dark)", "dark_mode", true);

        LinearLayout recordings = card("تسجيلاتي الصوتية الخاصة");
        cardText(recordings, "اختاري صوتاً من جهازك ليُنادى به بدل صوت النطق، ويُحفظ داخل التطبيق.", 15, Color.WHITE, false);
        String[] recordingNames = {"الفجر", "الظهر", "العصر", "المغرب", "العشاء", "إقامة الفجر",
                "إقامة الظهر", "إقامة العصر", "إقامة المغرب", "إقامة العشاء", "قبل الشروق",
                "قبل الغروب", "التسبيح الدوري"};
        for (int i = 0; i < recordingNames.length; i++) {
            final int target = i;
            LinearLayout row = new LinearLayout(this);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            TextView label = text(recordingNames[i], 16, Color.WHITE, false);
            Button choose = button(prefs.contains("audio_path_" + i) ? "تم الاختيار" : "اختيار", NAVY, GOLD);
            choose.setOnClickListener(v -> chooseAudio(target));
            row.addView(label, new LinearLayout.LayoutParams(0, dp(48), 1));
            row.addView(choose, new LinearLayout.LayoutParams(dp(110), dp(48)));
            recordings.addView(row, matchWrap());
        }
        developerCard();
    }

    private void chooseAudio(int target) {
        audioPickerTarget = target;
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        pick.setType("audio/*");
        try {
            startActivityForResult(pick, AUDIO_PICKER_REQUEST);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "لا يوجد مستعرض ملفات لاختيار الصوت", Toast.LENGTH_SHORT).show();
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != AUDIO_PICKER_REQUEST || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        try (InputStream input = getContentResolver().openInputStream(uri)) {
            if (input == null) throw new java.io.IOException("تعذّر فتح ملف الصوت");
            File directory = new File(getFilesDir(), "recordings");
            if (!directory.exists() && !directory.mkdirs()) throw new java.io.IOException("تعذّر إنشاء مجلد التسجيلات");
            File destination = new File(directory, "recording-" + audioPickerTarget + ".audio");
            try (FileOutputStream output = new FileOutputStream(destination)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = input.read(buffer)) != -1) output.write(buffer, 0, read);
            }
            prefs.edit().putString("audio_path_" + audioPickerTarget, destination.getAbsolutePath()).apply();
            Toast.makeText(this, "تم حفظ التسجيل داخل التطبيق", Toast.LENGTH_SHORT).show();
            showPage(8);
        } catch (java.io.IOException e) {
            Toast.makeText(this, "تعذّر حفظ التسجيل الصوتي: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void developerCard() {
        LinearLayout card = card("من المطوّر");
        cardText(card, "إيهاب العامري", 20, Color.WHITE, true);
        cardText(card, "737672643", 18, GOLD, true);
        developerButtons(card);
    }

    private void developerButtons(LinearLayout parent) {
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
        parent.addView(row, matchWrap());
    }

    private void switchPref(String label, String key, boolean def) {
        switchPref(page, label, key, def);
    }

    private void switchPref(LinearLayout parent, String label, String key, boolean def) {
        android.widget.Switch toggle = new android.widget.Switch(this);
        toggle.setText(label);
        toggle.setTextColor(Color.WHITE);
        toggle.setTextSize(17);
        toggle.setPadding(dp(8), dp(9), dp(8), dp(9));
        toggle.setChecked(prefs.getBoolean(key, def));
        toggle.setOnCheckedChangeListener((button, checked) -> {
            prefs.edit().putBoolean(key, checked).apply();
            if (key.equals("dark_mode")) applyBackground();
            ReminderScheduler.schedule(this);
        });
        parent.addView(toggle, matchWrap());
    }

    private LinearLayout card(String title) {
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        container.setPadding(dp(14), dp(10), dp(14), dp(12));
        container.setBackground(border());
        LinearLayout.LayoutParams lp = matchWrap();
        lp.setMargins(0, dp(5), 0, dp(9));
        page.addView(container, lp);
        TextView heading = text(title, 20, GOLD, true);
        heading.setGravity(Gravity.CENTER);
        heading.setPadding(dp(2), dp(3), dp(2), dp(6));
        container.addView(heading, matchWrap());
        return container;
    }

    private void cardText(LinearLayout parent, String value, int size, int color, boolean bold) {
        cardText(parent, value, size, color, bold, null);
    }

    private void cardText(LinearLayout parent, String value, int size, int color, boolean bold, String tag) {
        TextView item = text(value, size, color, bold);
        item.setPadding(dp(5), dp(4), dp(5), dp(4));
        if (tag != null) item.setTag(tag);
        parent.addView(item, matchWrap());
    }

    private void addSlider(LinearLayout parent, String label, String key, int fallback,
                           int min, int max, String unit) {
        int value = prefs.getInt(key, fallback);
        TextView valueLabel = text(sliderLabel(label, key, value, unit), 16, Color.WHITE, false);
        valueLabel.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        parent.addView(valueLabel, matchWrap());
        SeekBar slider = new SeekBar(this);
        slider.setMax(max - min);
        slider.setProgress(Math.max(0, Math.min(max - min, value - min)));
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser) return;
                int adjusted = progress + min;
                prefs.edit().putInt(key, adjusted).apply();
                valueLabel.setText(sliderLabel(label, key, adjusted, unit));
                if (key.equals("speech_speed") && tts != null) tts.setSpeechRate(adjusted / 100f);
                if (key.equals("speech_pitch") && tts != null) tts.setPitch(adjusted / 100f);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        parent.addView(slider, matchWrap());
    }

    private String sliderLabel(String label, String key, int value, String unit) {
        String display = key.equals("speech_speed") || key.equals("speech_pitch")
                ? String.format(Locale.ROOT, "%.2f", value / 100f) : value + unit;
        return label + ": " + display;
    }

    private void buttonToPage(String label, int target) {
        Button button = button(label, NAVY, GOLD);
        button.setOnClickListener(v -> showPage(target));
        page.addView(button, matchWrap());
    }

    private void updateNextPrayer() {
        View countdownView = page.findViewWithTag("next_countdown");
        if (countdownView instanceof TextView) ((TextView) countdownView).setText(duration(nextPrayerSeconds()));
        View prayerView = page.findViewWithTag("next_prayer");
        if (prayerView instanceof TextView) {
            String name = nextPrayerName();
            ((TextView) prayerView).setText("متبقٍ على أذان " + name + " — " + prayerTime(name));
        }
    }

    private String nextPrayerName() {
        int[] times = PrayerTimes.calculate(city(), Calendar.getInstance(), prefs.getInt("calc_method", 0));
        int next = upcomingPrayer(times);
        return PrayerTimes.NAMES[next];
    }

    private long nextPrayerSeconds() {
        Calendar now = Calendar.getInstance();
        int minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        int[] times = PrayerTimes.calculate(city(), now, prefs.getInt("calc_method", 0));
        for (int i = 0; i < times.length; i++) {
            if (i != 1 && times[i] > minute) return (times[i] - minute) * 60L - now.get(Calendar.SECOND);
        }
        Calendar tomorrow = (Calendar) now.clone();
        tomorrow.add(Calendar.DAY_OF_YEAR, 1);
        int fajr = PrayerTimes.calculate(city(), tomorrow, prefs.getInt("calc_method", 0))[0];
        return (1440L - minute + fajr) * 60L - now.get(Calendar.SECOND);
    }

    private String prayerTime(String prayer) {
        int index = indexOf(PrayerTimes.NAMES, prayer);
        return PrayerTimes.format(PrayerTimes.calculate(city(), Calendar.getInstance(),
                prefs.getInt("calc_method", 0))[index]);
    }

    private String[] dailyAdvice() {
        List<AdviceItem> items = adviceItems();
        AdviceItem item = items.get(Math.floorMod(Calendar.getInstance().get(Calendar.DAY_OF_YEAR), items.size()));
        return new String[]{item.quote, item.source};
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
        tts.setSpeechRate(Math.max(0.5f, prefs.getInt("speech_speed", 78) / 100f));
        tts.setPitch(Math.max(0.5f, prefs.getInt("speech_pitch", 98) / 100f));
        File output = new File(getCacheDir(), "hanan-preview.wav");
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String utteranceId) {}
            @Override public void onDone(String utteranceId) {
                handler.post(() -> playPreview(output));
            }
            @Override public void onError(String utteranceId) {
                handler.post(() -> speakDirectFallback(value));
            }
        });
        int state = tts.synthesizeToFile(value, null, output, "hanan-preview");
        if (state != TextToSpeech.SUCCESS) speakDirectFallback(value);
    }

    private void speakDirectFallback(String value) {
        if (tts == null) return;
        tts.setOnUtteranceProgressListener(null);
        tts.speak(value, TextToSpeech.QUEUE_FLUSH, null, "hanan-voice-fallback");
    }

    private void playPreview(File output) {
        releasePreview();
        try {
            previewPlayer = new MediaPlayer();
            previewPlayer.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            previewPlayer.setDataSource(output.getAbsolutePath());
            previewPlayer.setOnCompletionListener(mp -> releasePreview());
            previewPlayer.setOnErrorListener((mp, what, extra) -> {
                Toast.makeText(this, "تعذّر تشغيل صوت التنبيه", Toast.LENGTH_SHORT).show();
                releasePreview();
                return true;
            });
            previewPlayer.setOnPreparedListener(mp -> {
                int level = prefs.getInt("echo", 70);
                if (level > 0) {
                    try {
                        previewReverb = new PresetReverb(0, mp.getAudioSessionId());
                        previewReverb.setPreset(PresetReverb.PRESET_LARGEHALL);
                        previewReverb.setEnabled(true);
                        mp.attachAuxEffect(previewReverb.getId());
                        mp.setAuxEffectSendLevel(Math.max(0, Math.min(1, level / 100f)));
                    } catch (RuntimeException error) {
                        android.util.Log.w("HananPrayer", "The device does not support audio reverb.", error);
                    }
                }
                mp.start();
            });
            previewPlayer.prepareAsync();
        } catch (java.io.IOException | IllegalStateException error) {
            android.util.Log.e("HananPrayer", "Unable to play the preview audio.", error);
            releasePreview();
        }
    }

    private void releasePreview() {
        if (previewPlayer != null) {
            previewPlayer.setOnCompletionListener(null);
            previewPlayer.release();
            previewPlayer = null;
        }
        if (previewReverb != null) {
            previewReverb.release();
            previewReverb = null;
        }
    }

    private boolean chooseOfflineArabicVoice(int choice) {
        if (tts == null) return false;
        int arStatus = tts.setLanguage(new Locale("ar"));
        if (arStatus == TextToSpeech.LANG_MISSING_DATA || arStatus == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.setLanguage(Locale.getDefault());
        }
        if (Build.VERSION.SDK_INT < 21) return true;
        Set<Voice> voices = tts.getVoices();
        if (voices == null) return true;
        boolean female = choice == 1;
        Voice arabicFallback = null;
        Voice defaultFallback = null;
        for (Voice voice : voices) {
            if (voice.isNetworkConnectionRequired()) continue;
            if (defaultFallback == null) defaultFallback = voice;
            if (voice.getLocale().getLanguage().equals("ar")) {
                if (arabicFallback == null) arabicFallback = voice;
                String name = voice.getName().toLowerCase(Locale.ROOT);
                if (choice == 0 || name.contains(female ? "female" : "male")) {
                    tts.setVoice(voice);
                    return true;
                }
            }
        }
        if (arabicFallback != null) {
            tts.setVoice(arabicFallback);
            return true;
        }
        if (defaultFallback != null) tts.setVoice(defaultFallback);
        return true;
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
        if (!prefs.getBoolean("vibration_enabled", true) || prefs.getInt("vibration", 45) == 0) return;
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
        int qibla = Math.floorMod((int) Math.round(PrayerTimes.qiblaBearing(city())), 360);
        if (compassNeedle != null) compassNeedle.setRotation(qibla - azimuth);
        int difference = Math.abs(((azimuth - qibla + 540) % 360) - 180);
        compassDirection.setText("اتجاه الهاتف: " + cardinal(azimuth) + "  •  الفرق عن القبلة: " + difference + "°");
        if (difference <= 5 && Math.abs(lastBearing - azimuth) > 5) {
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
        if (prefs != null && prefs.getBoolean("gps_enabled", false)) return new PrayerTimes.City(
                "موقعي", prefs.getFloat("gps_lat", 15.3694f), prefs.getFloat("gps_lon", 44.191f));
        int index = Math.max(0, Math.min(PrayerTimes.CITIES.length - 1, prefs.getInt("city", 0)));
        return PrayerTimes.CITIES[index];
    }

    private Spinner spinner(String[] options) {
        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_item, options) {
            @Override public View getView(int position, View convertView, ViewGroup parent) {
                TextView view = (TextView) super.getView(position, convertView, parent);
                view.setTextColor(Color.WHITE);
                view.setTypeface(arabicTextFont);
                view.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
                view.setTextDirection(View.TEXT_DIRECTION_RTL);
                view.setBackground(border());
                view.setPadding(dp(12), dp(10), dp(12), dp(10));
                return view;
            }
            @Override public View getDropDownView(int position, View convertView, ViewGroup parent) {
                TextView view = (TextView) super.getDropDownView(position, convertView, parent);
                view.setTextColor(Color.WHITE);
                view.setTypeface(arabicTextFont);
                view.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
                view.setTextDirection(View.TEXT_DIRECTION_RTL);
                view.setBackgroundColor(NAVY);
                view.setPadding(dp(16), dp(14), dp(16), dp(14));
                return view;
            }
        };
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setPopupBackgroundDrawable(border());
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
        if (bold && color == GOLD) view.setShadowLayer(dp(5), 0, 0, Color.rgb(246, 210, 118));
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
        d.setColor(Color.argb(190, 12, 25, 48));
        d.setCornerRadius(dp(13));
        d.setStroke(dp(2), GOLD);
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

    private List<Dhikr> adhkarItems(int category) {
        boolean evening = category == 1;
        String day = evening ? "أَمْسَيْنَا" : "أَصْبَحْنَا";
        String otherDay = evening ? "أَصْبَحْنَا" : "أَمْسَيْنَا";
        String dayVerb = evening ? "أَمْسَى" : "أَصْبَحَ";
        String verb = evening ? "أَمْسَيْتُ" : "أَصْبَحْتُ";
        String[] texts = {
                "اللَّهُ لَا إِلَٰهَ إِلَّا هُوَ الْحَيُّ الْقَيُّومُ، لَا تَأْخُذُهُ سِنَةٌ وَلَا نَوْمٌ، لَهُ مَا فِي السَّمَاوَاتِ وَمَا فِي الْأَرْضِ، مَنْ ذَا الَّذِي يَشْفَعُ عِنْدَهُ إِلَّا بِإِذْنِهِ، يَعْلَمُ مَا بَيْنَ أَيْدِيهِمْ وَمَا خَلْفَهُمْ، وَلَا يُحِيطُونَ بِشَيْءٍ مِنْ عِلْمِهِ إِلَّا بِمَا شَاءَ، وَسِعَ كُرْسِيُّهُ السَّمَاوَاتِ وَالْأَرْضَ، وَلَا يَئُودُهُ حِفْظُهُمَا، وَهُوَ الْعَلِيُّ الْعَظِيمُ.",
                "قُلْ هُوَ اللَّهُ أَحَدٌ، اللَّهُ الصَّمَدُ، لَمْ يَلِدْ وَلَمْ يُولَدْ، وَلَمْ يَكُنْ لَهُ كُفُوًا أَحَدٌ.",
                "قُلْ أَعُوذُ بِرَبِّ الْفَلَقِ، مِنْ شَرِّ مَا خَلَقَ، وَمِنْ شَرِّ غَاسِقٍ إِذَا وَقَبَ، وَمِنْ شَرِّ النَّفَّاثَاتِ فِي الْعُقَدِ، وَمِنْ شَرِّ حَاسِدٍ إِذَا حَسَدَ.",
                "قُلْ أَعُوذُ بِرَبِّ النَّاسِ، مَلِكِ النَّاسِ، إِلَٰهِ النَّاسِ، مِنْ شَرِّ الْوَسْوَاسِ الْخَنَّاسِ، الَّذِي يُوَسْوِسُ فِي صُدُورِ النَّاسِ، مِنَ الْجِنَّةِ وَالنَّاسِ.",
                day + " وَأَمْسَى الْمُلْكُ لِلَّهِ، وَالْحَمْدُ لِلَّهِ، لَا إِلَٰهَ إِلَّا اللَّهُ وَحْدَهُ لَا شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ، وَهُوَ عَلَىٰ كُلِّ شَيْءٍ قَدِيرٌ.",
                "اللَّهُمَّ بِكَ " + day + "، وَبِكَ " + otherDay + "، وَبِكَ نَحْيَا، وَبِكَ نَمُوتُ، وَإِلَيْكَ النُّشُورُ.",
                "اللَّهُمَّ إِنِّي أَسْأَلُكَ الْعَفْوَ وَالْعَافِيَةَ فِي الدُّنْيَا وَالْآخِرَةِ، اللَّهُمَّ إِنِّي أَسْأَلُكَ الْعَفْوَ وَالْعَافِيَةَ فِي دِينِي وَدُنْيَايَ وَأَهْلِي وَمَالِي.",
                "اللَّهُمَّ إِنِّي " + verb + " أُشْهِدُكَ، وَأُشْهِدُ حَمَلَةَ عَرْشِكَ، وَمَلَائِكَتَكَ، وَجَمِيعَ خَلْقِكَ، أَنَّكَ أَنْتَ اللَّهُ لَا إِلَٰهَ إِلَّا أَنْتَ وَحْدَكَ لَا شَرِيكَ لَكَ، وَأَنَّ مُحَمَّدًا عَبْدُكَ وَرَسُولُكَ.",
                "رَضِيتُ بِاللَّهِ رَبًّا، وَبِالْإِسْلَامِ دِينًا، وَبِمُحَمَّدٍ ﷺ نَبِيًّا.",
                "حَسْبِيَ اللَّهُ لَا إِلَٰهَ إِلَّا هُوَ، عَلَيْهِ تَوَكَّلْتُ، وَهُوَ رَبُّ الْعَرْشِ الْعَظِيمِ.",
                "بِسْمِ اللَّهِ الَّذِي لَا يَضُرُّ مَعَ اسْمِهِ شَيْءٌ فِي الْأَرْضِ وَلَا فِي السَّمَاءِ، وَهُوَ السَّمِيعُ الْعَلِيمُ.",
                "اللَّهُمَّ عَافِنِي فِي بَدَنِي، اللَّهُمَّ عَافِنِي فِي سَمْعِي، اللَّهُمَّ عَافِنِي فِي بَصَرِي، لَا إِلَٰهَ إِلَّا أَنْتَ.",
                "يَا حَيُّ يَا قَيُّومُ، بِرَحْمَتِكَ أَسْتَغِيثُ، أَصْلِحْ لِي شَأْنِي كُلَّهُ، وَلَا تَكِلْنِي إِلَىٰ نَفْسِي طَرْفَةَ عَيْنٍ.",
                "سُبْحَانَ اللَّهِ وَبِحَمْدِهِ.",
                "لَا إِلَٰهَ إِلَّا اللَّهُ وَحْدَهُ لَا شَرِيكَ لَهُ، لَهُ الْمُلْكُ وَلَهُ الْحَمْدُ، وَهُوَ عَلَىٰ كُلِّ شَيْءٍ قَدِيرٌ.",
                "أَسْتَغْفِرُ اللَّهَ وَأَتُوبُ إِلَيْهِ.",
                "اللَّهُمَّ إِنِّي أَسْأَلُكَ عِلْمًا نَافِعًا، وَرِزْقًا طَيِّبًا، وَعَمَلًا مُتَقَبَّلًا.",
                "اللَّهُمَّ أَنْتَ رَبِّي لَا إِلَٰهَ إِلَّا أَنْتَ، خَلَقْتَنِي وَأَنَا عَبْدُكَ، وَأَنَا عَلَىٰ عَهْدِكَ وَوَعْدِكَ مَا اسْتَطَعْتُ، أَعُوذُ بِكَ مِنْ شَرِّ مَا صَنَعْتُ، أَبُوءُ لَكَ بِنِعْمَتِكَ عَلَيَّ، وَأَبُوءُ بِذَنْبِي، فَاغْفِرْ لِي؛ فَإِنَّهُ لَا يَغْفِرُ الذُّنُوبَ إِلَّا أَنْتَ.",
                "اللَّهُمَّ مَا " + dayVerb + " بِي مِنْ نِعْمَةٍ أَوْ بِأَحَدٍ مِنْ خَلْقِكَ، فَمِنْكَ وَحْدَكَ لَا شَرِيكَ لَكَ، فَلَكَ الْحَمْدُ وَلَكَ الشُّكْرُ.",
                day + " عَلَىٰ فِطْرَةِ الْإِسْلَامِ، وَعَلَىٰ كَلِمَةِ الْإِخْلَاصِ، وَعَلَىٰ دِينِ نَبِيِّنَا مُحَمَّدٍ ﷺ، وَعَلَىٰ مِلَّةِ أَبِينَا إِبْرَاهِيمَ حَنِيفًا مُسْلِمًا وَمَا كَانَ مِنَ الْمُشْرِكِينَ.",
                "سُبْحَانَ اللَّهِ وَبِحَمْدِهِ، عَدَدَ خَلْقِهِ، وَرِضَا نَفْسِهِ، وَزِنَةَ عَرْشِهِ، وَمِدَادَ كَلِمَاتِهِ.",
                "اللَّهُمَّ إِنِّي أَعُوذُ بِكَ مِنَ الْهَمِّ وَالْحَزَنِ، وَأَعُوذُ بِكَ مِنَ الْعَجْزِ وَالْكَسَلِ، وَأَعُوذُ بِكَ مِنَ الْجُبْنِ وَالْبُخْلِ، وَأَعُوذُ بِكَ مِنْ غَلَبَةِ الدَّيْنِ وَقَهْرِ الرِّجَالِ.",
                "اللَّهُمَّ إِنِّي أَسْأَلُكَ خَيْرَ هَٰذَا الْيَوْمِ، فَتْحَهُ، وَنَصْرَهُ، وَنُورَهُ، وَبَرَكَتَهُ، وَهُدَاهُ، وَأَعُوذُ بِكَ مِنْ شَرِّ مَا فِيهِ وَشَرِّ مَا بَعْدَهُ."
        };
        if (evening) for (int i = 0; i < texts.length; i++) {
            texts[i] = texts[i].replace("خَيْرَ هَٰذَا الْيَوْمِ", "خَيْرَ هَٰذِهِ اللَّيْلَةِ")
                    .replace("هَٰذَا الْيَوْمِ", "هَٰذِهِ اللَّيْلَةِ");
        }
        String[] sources = {
                "سورة البقرة: ٢٥٥", "سورة الإخلاص", "سورة الفلق", "سورة الناس", "صحيح مسلم",
                "سنن أبي داود والترمذي", "سنن أبي داود وابن ماجه", "سنن أبي داود",
                "سنن أبي داود والترمذي", "سنن أبي داود", "سنن أبي داود والترمذي", "سنن أبي داود",
                "المستدرك؛ وحسّنه الألباني", "صحيح البخاري ومسلم", "صحيح البخاري ومسلم",
                "صحيح البخاري", "سنن ابن ماجه", "صحيح البخاري", "سنن أبي داود والنسائي",
                "مسند أحمد", "صحيح مسلم", "صحيح البخاري", "سنن أبي داود"
        };
        int[] counts = {1, 3, 3, 3, 1, 1, 1, 4, 3, 7, 3, 3, 1, 100, 100, 100, 1, 1, 1, 1, 3, 1, 1};
        List<Dhikr> result = new java.util.ArrayList<>();
        for (int i = 0; i < texts.length; i++) result.add(new Dhikr(texts[i], sources[i], counts[i]));
        if (category == 2) {
            List<Dhikr> combined = new java.util.ArrayList<>(adhkarItems(0));
            combined.addAll(adhkarItems(1));
            return combined;
        }
        return result;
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
