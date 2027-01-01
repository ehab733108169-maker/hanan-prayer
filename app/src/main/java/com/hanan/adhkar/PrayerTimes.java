package com.hanan.adhkar;

import java.util.Calendar;
import java.util.Locale;

final class PrayerTimes {
    static final String[] NAMES = {"الفجر", "الشروق", "الظهر", "العصر", "المغرب", "العشاء"};
    static final City[] CITIES = {
            new City("صنعاء", 15.3694, 44.1910), new City("عدن", 12.7855, 45.0187),
            new City("تعز", 13.5795, 44.0209), new City("الحديدة", 14.7978, 42.9545),
            new City("إب", 13.9667, 44.1833), new City("ذمار", 14.5427, 44.4051),
            new City("المكلا", 14.5425, 49.1242), new City("سيئون", 15.9430, 48.7873),
            new City("مأرب", 15.4625, 45.3258), new City("صعدة", 16.9402, 43.7639),
            new City("حجة", 15.6917, 43.6058), new City("عمران", 15.6594, 43.9439),
            new City("المحويت", 15.4701, 43.5448), new City("ريمة", 14.6107, 43.7153),
            new City("الضالع", 13.6957, 44.7314), new City("لحج", 13.0567, 44.8833),
            new City("أبين", 13.0833, 45.3667), new City("شبوة", 14.5393, 46.8319),
            new City("المهرة", 16.2079, 52.1760), new City("سقطرى", 12.4634, 53.8237),
            new City("البيضاء", 14.1060, 45.5510), new City("الجوف", 16.4650, 45.2990),
            new City("الدمام", 26.4207, 50.0888), new City("أبها", 18.2164, 42.5053),
            new City("تبوك", 28.3838, 36.5550), new City("حائل", 27.5114, 41.7208),
            new City("عرعر", 30.9753, 41.0381), new City("جازان", 16.8892, 42.5511),
            new City("نجران", 17.5650, 44.2289), new City("الباحة", 20.0129, 41.4677),
            new City("سكاكا", 29.9697, 40.2064)
    };

    static final class City {
        final String name;
        final double lat, lon;
        City(String name, double lat, double lon) { this.name = name; this.lat = lat; this.lon = lon; }
    }

    static int[] calculate(City city, Calendar day) {
        return calculate(city, day, 0);
    }

    static int[] calculate(City city, Calendar day, int method) {
        int ordinal = day.get(Calendar.DAY_OF_YEAR);
        double gamma = 2.0 * Math.PI / 365.0 * (ordinal - 1);
        double decl = 0.006918 - 0.399912 * Math.cos(gamma) + 0.070257 * Math.sin(gamma)
                - 0.006758 * Math.cos(2 * gamma) + 0.000907 * Math.sin(2 * gamma)
                - 0.002697 * Math.cos(3 * gamma) + 0.00148 * Math.sin(3 * gamma);
        double eqMinutes = 229.18 * (0.000075 + 0.001868 * Math.cos(gamma)
                - 0.032077 * Math.sin(gamma) - 0.014615 * Math.cos(2 * gamma)
                - 0.040849 * Math.sin(2 * gamma));
        double lat = Math.toRadians(city.lat);
        double noon = 720 - 4 * city.lon - eqMinutes + day.getTimeZone().getOffset(day.getTimeInMillis()) / 60000.0;
        double fajrAngle = hourAngle(lat, decl, Math.toRadians(method == 1 ? -19.5 : method == 2 ? -18.5 : -18));
        double riseAngle = hourAngle(lat, decl, Math.toRadians(-0.833));
        double asrAltitude = Math.atan(1.0 / (1.0 + Math.tan(Math.abs(lat - decl))));
        double asrAngle = hourAngle(lat, decl, asrAltitude);
        int[] result = new int[6];
        result[0] = minuteOfDay(noon - 4 * fajrAngle);
        result[1] = minuteOfDay(noon - 4 * riseAngle);
        result[2] = minuteOfDay(noon);
        result[3] = minuteOfDay(noon + 4 * asrAngle);
        result[4] = minuteOfDay(noon + 4 * riseAngle);
        result[5] = method == 2
                ? (result[4] + 90) % 1440
                : minuteOfDay(noon + 4 * hourAngle(lat, decl, Math.toRadians(method == 1 ? -17.5 : -17)));
        return result;
    }

    static double qiblaBearing(City city) {
        double kaabaLat = Math.toRadians(21.4225), kaabaLon = Math.toRadians(39.8262);
        double lat = Math.toRadians(city.lat), deltaLon = kaabaLon - Math.toRadians(city.lon);
        return (Math.toDegrees(Math.atan2(Math.sin(deltaLon),
                Math.cos(lat) * Math.tan(kaabaLat) - Math.sin(lat) * Math.cos(deltaLon))) + 360) % 360;
    }

    static String format(int minute) {
        return String.format(Locale.getDefault(), "%02d:%02d", (minute / 60) % 24, minute % 60);
    }

    private static double hourAngle(double lat, double decl, double altitude) {
        double c = (Math.sin(altitude) - Math.sin(lat) * Math.sin(decl))
                / (Math.cos(lat) * Math.cos(decl));
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, c))));
    }

    private static int minuteOfDay(double minutes) {
        return ((int) Math.round(minutes) % 1440 + 1440) % 1440;
    }

    private PrayerTimes() {}
}
