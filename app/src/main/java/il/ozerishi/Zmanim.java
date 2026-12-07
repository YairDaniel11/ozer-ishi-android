package il.ozerishi;

import java.util.Calendar;

/**
 * זמני היום לעוזר: החישוב עצמו ב-SunTimes ורשימת הערים - הועתקו מהאפליקציה "מניינים קרובים"
 * (אותו חישוב בשתי האפליקציות). נבדק מול hebcal: הפרש של שניות.
 * חישוב אסטרונומי כללי בגובה פני הים - לא תחליף ללוח זמנים מוסמך.
 */
final class Zmanim {
    private Zmanim() { }

    static final class City {
        final String name;
        final double lat, lon;

        City(String name, double lat, double lon) {
            this.name = name;
            this.lat = lat;
            this.lon = lon;
        }

        /** ברירת מחדל להדלקת נרות: ירושלים 40, חיפה 30, אחרות 20 דקות לפני השקיעה. */
        int defaultCandles() {
            if (name.startsWith("ירושלים")) return 40;
            if (name.equals("חיפה")) return 30;
            return 20;
        }
    }

    static final City[] CITIES = {
            new City("בני ברק", 32.0807, 34.8338),
            new City("בני ברק - מתחם הסופרים", 32.1050, 34.8440),
            new City("ירושלים - רוממה", 31.7876, 35.2007),
            new City("ירושלים - רמת שלמה", 31.8127, 35.2225),
            new City("ירושלים - נווה יעקב", 31.8319, 35.2364),
            new City("ירושלים - גבעת שאול", 31.7867, 35.1926),
            new City("ירושלים - מרכז העיר", 31.7683, 35.2137),
            new City("ירושלים - גאולה / מאה שערים", 31.7870, 35.2200),
            new City("ירושלים - סנהדריה", 31.7960, 35.2160),
            new City("ירושלים - קריית משה / בית וגן", 31.7750, 35.1880),
            new City("ירושלים - הר נוף", 31.7880, 35.1730),
            new City("ירושלים - רמות", 31.8100, 35.1980),
            new City("ירושלים - פסגת זאב", 31.8290, 35.2460),
            new City("ירושלים - תלפיות / בקעה", 31.7540, 35.2200),
            new City("גבעת זאב", 31.8642, 35.1721),
            new City("אלעד", 32.0500, 34.9500),
            new City("תל אביב", 32.0853, 34.7818),
            new City("מודיעין עילית", 31.9337, 35.0480),
            new City("ביתר עילית", 31.6970, 35.1170),
            new City("בית שמש", 31.7306, 34.9886),
            new City("אשדוד", 31.8044, 34.6553),
            new City("אשקלון", 31.6688, 34.5743),
            new City("חיפה", 32.7940, 34.9896),
            new City("רחובות", 31.8928, 34.8113),
            new City("ראשון לציון", 31.9730, 34.7925),
            new City("חולון", 32.0158, 34.7874),
            new City("בת ים", 32.0231, 34.7503),
            new City("רמת גן", 32.0684, 34.8248),
            new City("גבעת שמואל", 32.0780, 34.8500),
            new City("קריית אונו", 32.0630, 34.8550),
            new City("לוד", 31.9520, 34.8950),
            new City("רמלה", 31.9290, 34.8700),
            new City("יבנה", 31.8780, 34.7390),
            new City("נתניה", 32.3215, 34.8532),
            new City("הרצליה", 32.1624, 34.8447),
            new City("רעננה", 32.1840, 34.8710),
            new City("כפר סבא", 32.1780, 34.9070),
            new City("הוד השרון", 32.1500, 34.8890),
            new City("עמנואל", 32.1650, 35.1290),
            new City("צפת", 32.9646, 35.4960),
            new City("טבריה", 32.7922, 35.5312),
            new City("כרמיאל", 32.9140, 35.2950),
            new City("קריית שמונה", 33.2075, 35.5700),
            new City("קריית גת", 31.6100, 34.7642),
            new City("קריית מלאכי", 31.7290, 34.7440),
            new City("אופקים", 31.3141, 34.6203),
            new City("שדרות", 31.5250, 34.5960),
            new City("ערד", 31.2589, 35.2128),
            new City("באר שבע", 31.2518, 34.7913),
            new City("נתיבות", 31.4231, 34.5895),
            new City("פתח תקווה", 32.0870, 34.8882),
    };

    static String[] cityNames() {
        String[] n = new String[CITIES.length];
        for (int i = 0; i < n.length; i++) n[i] = CITIES[i].name;
        return n;
    }

    static City city(int i) {
        return CITIES[i >= 0 && i < CITIES.length ? i : 0];
    }

    static final String[] CANDLE_NAMES = {"לפי העיר", "18 דקות", "20 דקות", "30 דקות", "40 דקות"};
    private static final int[] CANDLE_MIN = {-1, 18, 20, 30, 40};

    static int candleMinutes(City c, int choice) {
        int m = CANDLE_MIN[choice >= 0 && choice < CANDLE_MIN.length ? choice : 0];
        return m < 0 ? c.defaultCandles() : m;
    }

    /** הזמנים לפי סדר היום: שם, ודקות מחצות (שעון מקומי). */
    static final String[] NAMES = {
            "עלות השחר (16.1°)", "עלות השחר (72 דקות)", "הנץ החמה",
            "סוף זמן ק\"ש - מג\"א", "סוף זמן ק\"ש - גר\"א", "סוף זמן תפילה - מג\"א", "סוף זמן תפילה - גר\"א",
            "חצות היום", "מנחה גדולה", "מנחה קטנה", "פלג המנחה", "שקיעת החמה",
            "צאת הכוכבים (8.5°)", "צאת הכוכבים - ר\"ת (72 דקות)"};

    static final int ALOT = 0, ALOT72 = 1, NETZ = 2, SHMA_MGA = 3, SHMA = 4, TFILA_MGA = 5, TFILA = 6, CHATZOT = 7,
            MINCHA_G = 8, MINCHA_K = 9, PLAG = 10, SHKIA = 11, TZEIT = 12, TZEIT_RT = 13;

    /** דקות מחצות לכל זמן לפי NAMES, או null אם אי אפשר לחשב. */
    static int[] of(Calendar day, City c) {
        SunTimes.Zmanim z = SunTimes.computeZmanim(c.lat, c.lon, day);
        if (!z.valid) return null;
        return new int[]{z.alotHashachar, z.alot72, z.netzHachama, z.sofZmanShemaMga, z.sofZmanShemaGra,
                z.sofZmanTefilaMga, z.sofZmanTefilaGra, z.chatzotHayom, z.minchaGedola, z.minchaKetana,
                z.plagHamincha, z.shkiatHachama, z.tzeitHakochavim, z.tzeitRt72};
    }

    static String hm(int minutes) {
        int m = ((minutes % 1440) + 1440) % 1440;
        return String.format(java.util.Locale.ROOT, "%d:%02d", m / 60, m % 60);
    }
}
