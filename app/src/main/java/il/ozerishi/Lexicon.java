package il.ozerishi;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * מילון המושגים של {@link Understand}: כל פועל נכתב פעם אחת (ציווי, עתיד, מקור, הווה, שם פעולה), וההטיות נגזרות ממנו -
 * "תפתח", "פתחו", "שיפתח", "לפתוח", "נפתח", "פתיחת". שמות עצם נמצאים גם עם אותיות השימוש (ה, ב, ל, מ, ש, ו, כ).
 * מילה שלא נמצאה כמו שהיא נבדקת גם לפי הצליל (ט/ת, כ/ח/ק, ס/ש/ז, א/ע/ה).
 * <p>
 * להוסיף כאן מילה, לא משפט: הסדר, הנימוס והנושא הם העניין של Understand.
 */
final class Lexicon {
    private Lexicon() {
    }

    /** מושג | ציווי, עתיד בלי האות הראשונה, מקור, הווה, שמות פעולה... */
    private static final String[] VERBS = {
            "OPEN|פתח,פתח,לפתוח,פותח,פתיחה,פתיחת,פתוח", "OPEN|היכנס,יכנס,להיכנס,נכנס,כניסה", "OPEN|כנס,כנס,להכנס,נכנס", "OPEN|הרץ,ריץ,להריץ,מריץ,הרצה",
            "OPEN|שגר,שגר,לשגר,משגר",
            "ACTIVATE|הפעל,פעיל,להפעיל,מפעיל,הפעלה,הפעלת",
            "SHOW|הצג,ציג,להציג,מציג,הצגה,הצגת", "SHOW|הראה,ראה,להראות,מראה", "KNOW|ראה,ראה,לראות,רואה", "SHOW|חשוף,חשוף,לחשוף,חושף",
            "RAISE|העלה,עלה,להעלות,מעלה",
            "PLAY|נגן,נגן,לנגן,מנגן", "PLAY|התנגן,תנגן,להתנגן,מתנגן", "PLAY|השמע,שמיע,להשמיע,משמיע,השמעה,השמעת", "PLAY|זמר,זמר,לזמר,מזמר",
            "HEAR|שמע,שמע,לשמוע,שומע,שמיעה", "HEAR|האזן,אזין,להאזין,מאזין,האזנה",
            "PUT|שים,שים,לשים,שם",
            "ON|הדלק,דליק,להדליק,מדליק,הדלקה,הדלקת", "ON|האר,איר,להאיר,מאיר", "LIGHTV|האר,איר,להאיר",
            "OFF|כבה,כבה,לכבות,מכבה,כיבוי", "STOP|עצור,עצור,לעצור,עוצר,עצירה,עצירת", "STOP|הפסק,פסיק,להפסיק,מפסיק,הפסקה,הפסקת",
            "STOP|השהה,שהה,להשהות,משהה,השהיה,השהיית", "STOP|הקפא,קפיא,להקפיא,מקפיא", "STOP|סגור,סגור,לסגור,סוגר,סגירה,סגירת",
            "STOP|נתק,נתק,לנתק,מנתק,ניתוק", "MUTE|השתק,שתיק,להשתיק,משתיק,השתקה,השתקת", "MUTE|השקט,שקיט,להשקיט,משקיט",
            "UP|הגבר,גביר,להגביר,מגביר,הגברה,הגברת", "UP|הרם,רים,להרים,מרים,הרמה,הרמת", "UP|הגבה,גביה,להגביה,מגביה", "UP|חזק,חזק,לחזק,מחזק",
            "UP|הגדל,גדיל,להגדיל,מגדיל,הגדלה,הגדלת",
            "DOWN|הנמך,נמיך,להנמיך,מנמיך,הנמכה,הנמכת", "DOWN|הורד,וריד,להוריד,מוריד,הורדה,הורדת", "DOWN|החלש,חליש,להחליש,מחליש,החלשה",
            "DOWN|הקטן,קטין,להקטין,מקטין,הקטנה,הקטנת", "BRIGHTUP|הבהר,בהיר,להבהיר,מבהיר", "BRIGHTDOWN|החשך,חשיך,להחשיך,מחשיך",
            "BRIGHTDOWN|עמעם,עמעם,לעמעם,מעמעם,עמעום", "BRIGHTDOWN|הכהה,כהה,להכהות",
            "TRY|נסה,נסה,לנסות,מנסה", "TALK|דבר,דבר,לדבר,מדבר", "TALK|שוחח,שוחח,לשוחח,משוחח", "MOVE|עבור,עבור,לעבור,עובר,מעבר", "MOVE|העבר,עביר,להעביר,מעביר,העברה", "SKIP|הקפץ,קפיץ,להקפיץ,מקפיץ", "SKIP|דלג,דלג,לדלג,מדלג,דילוג", "SKIP|קפוץ,קפוץ,לקפוץ,קופץ",
            "SKIP|החלף,חליף,להחליף,מחליף,החלפה", "MOVE|שנה,שנה,לשנות,משנה,שינוי", "SKIP|הקדם,קדם,להתקדם,מתקדם",
            "RETURN|החזר,חזיר,להחזיר,מחזיר,החזרה,החזרת", "RETURN|חזור,חזור,לחזור,חוזר,חזרה",
            "CALL|התקשר,תקשר,להתקשר,מתקשר,התקשרות", "CALL|חייג,חייג,לחייג,מחייג,חיוג", "CALL|צלצל,צלצל,לצלצל,מצלצל", "CALL|טלפן,טלפן,לטלפן,מטלפן",
            "GET|הבא,ביא,להביא,מביא", "GET|השג,שיג,להשיג,משיג", "GET|תן,יתן,לתת,נותן", "GET|שלוף,שלוף,לשלוף,שולף", "OUT|הוצא,וציא,להוציא,מוציא,הוצאה,הוצאת",
            "CONNECT|חבר,חבר,לחבר,מחבר,חיבור", "CONNECT|קשר,קשר,לקשר,מקשר",
            "SEND|שלח,שלח,לשלוח,שולח,שליחה,שליחת", "SMSV|סמס,סמס,לסמס,מסמס", "SEND|שגר,שגר,לשגר,משגר", "TELL|מסור,מסור,למסור,מוסר", "TELL|עדכן,עדכן,לעדכן,מעדכן",
            "TELL|הודע,ודיע,להודיע,מודיע", "SAY|הגד,גיד,להגיד,מגיד", "SAY|אמור,אמר,לומר,אומר,אמירת", "SAY|אמור,אמור,להגיד", "SAY|ספר,ספר,לספר,מספר",
            "REMIND|הזכר,זכיר,להזכיר,מזכיר,הזכרה", "REMIND|נדנד,נדנד,לנדנד,מנדנד", "REMIND|היזכר,יזכר,להיזכר,נזכר",
            "WAKE|הער,עיר,להעיר,מעיר,הערה", "WAKE|השכם,שכים,להשכים,משכים", "WAKE|עורר,עורר,לעורר,מעורר,התעוררות", "WAKE|התעורר,תעורר,להתעורר,מתעורר",
            "WAKE|הקפץ,קפיץ,להקפיץ,מקפיץ", "WAKE|קום,קום,לקום,קם",
            "MEASURE|מדוד,מדוד,למדוד,מודד,מדידה,מדידת", "MEASURE|ספור,ספור,לספור,סופר,ספירה", "MEASURE|תזמן,תזמן,לתזמן,מתזמן,תזמון", "BEEP|צפצף,צפצף,לצפצף,מצפצף,צפצוף", "BEEP|התרע,תריע,להתריע,מתריע,התרעה,התראה",
            "WRITE|רשום,רשום,לרשום,רושם,רישום", "WRITE|כתוב,כתוב,לכתוב,כותב,כתיבה,כתיבת", "WRITE|תעד,תעד,לתעד,מתעד,תיעוד", "WRITE|ציין,ציין,לציין,מציין",
            "KEEP|שמור,שמור,לשמור,שומר,שמירה,שמירת",
            "ADD|הוסף,וסיף,להוסיף,מוסיף,הוספה,הוספת", "ADD|צרף,צרף,לצרף,מצרף,צירוף", "ADD|הכנס,כניס,להכניס,מכניס,הכנסה,הכנסת", "ADD|דאג,דאג,לדאוג,דואג",
            "SEARCH|חפש,חפש,לחפש,מחפש,חיפוש", "SEARCH|מצא,מצא,למצוא,מוצא,מציאת", "SEARCH|אתר,אתר,לאתר,מאתר,איתור", "SEARCH|ברר,ברר,לברר,מברר,בירור",
            "SEARCH|עיין,עיין,לעיין,מעיין,עיון", "LEARN|למד,למד,ללמוד,לומד,לימוד",
            "KNOW|בדוק,בדוק,לבדוק,בודק,בדיקה,בדיקת", "KNOW|דע,דע,לדעת,יודע",
            "BACKUP|גבה,גבה,לגבות,מגבה,גיבוי,גיבויים", "RECORD|הקלט,קליט,להקליט,מקליט,הקלטה,הקלטת",
            "PHOTO|צלם,צלם,לצלם,מצלם,צילום,צלמו", "PHOTO|הנצח,נציח,להנציח,מנציח",
            "PRAY|התפלל,תפלל,להתפלל,מתפלל", "PRAY|ברך,ברך,לברך,מברך",
            "READ|קרא,קרא,לקרוא,קורא,קריאה,קריאת", "READALOUD|הקרא,קריא,להקריא,מקריא,הקראה,הקראת",
            "BLOCK|הזמן,זמין,להזמין,מזמין,הזמנה,הזמנת", "BLOCK|קנה,קנה,לקנות,קונה,קניית", "BLOCK|הדפס,דפיס,להדפיס,מדפיס,הדפסה", "BLOCK|בשל,בשל,לבשל,מבשל",
            "BLOCK|תרגם,תרגם,לתרגם,מתרגם,תרגום", "BLOCK|תקן,תקן,לתקן,מתקן,תיקון", "DELETE|מחק,מחק,למחוק,מוחק,מחיקה,מחיקת", "DELETE|בטל,בטל,לבטל,מבטל,ביטול",
            "CLEAN|נקה,נקה,לנקות,מנקה,ניקוי", "DELETE|הסר,סיר,להסיר,מסיר,הסרה,הסרת",
            "MUL|הכפל,כפיל,להכפיל,מכפיל,כפול,כפל,הכפלה", "DIV|חלק,חלק,לחלק,מחלק,חלקי,חילוק", "MINUS|החסר,חסיר,להחסיר,מחסיר,חיסור", "MINUS|הפחת,פחית,להפחית,מפחית",
            "PLUS|סכם,סכם,לסכם,מסכם,סכום", "CALC|חשב,חשב,לחשב,מחשב,חישוב",
            "NAV|נווט,נווט,לנווט,מנווט,ניווט", "NAV|הגע,גיע,להגיע", "NAV|סע,יסע,לנסוע,נוסע,נסיעה", "NAV|הדרך,דריך,להדריך,מדריך",
            "COPYV|העתק,עתיק,להעתיק,מעתיק,העתקה,העתקת", "COPYV|שכפל,שכפל,לשכפל,משכפל,שכפול", "MAKE|צור,יצור,ליצור,יוצר,יצירת", "SNOOZE|דחה,דחה,לדחות,דוחה,דחייה,דחיית", "DELETE|זרוק,זרוק,לזרוק,זורק",
            "DELETE|השלך,שליך,להשליך", "CLEAN|רוקן,רוקן,לרוקן,מרוקן,ריקון", "CLEAN|אפס,אפס,לאפס,מאפס,איפוס", "SHUFFLE|ערבב,ערבב,לערבב,מערבב,ערבוב", "CONVERT|המר,מיר,להמיר,ממיר,המרה,המרת",
            "CONVERT|הפוך,הפוך,להפוך,הופך", "NAMEV|שנה,שנה,לשנות,משנה,שינוי", "NAMEV|החלף,חליף,להחליף", "MOVE|הזז,זיז,להזיז,מזיז,הזזה", "CONT|המשך,משיך,להמשיך,ממשיך"};

    private static final String[] NOUNS = {
            "SONG|שיר,שירים,שירי,ניגון,ניגונים,ניגוני,מוזיקה,מוסיקה,מוזיקת,מנגינה,מנגינות,נגינה,אלבום,פלייליסט,קטע,קטעים,רצועה,לחן,לחנים,זמירות,פיוטים,הזמר,הזמרים",
            "PLAYER|נגן,מיוזיק,מיוזיקה,מוזיק", "CALLN|שיחה,שיחות,שיחת", "LINE|הקו", "NUMBER|מספר,מספרו,מספרים,נייד,סלולרי,פלאפון", "MSG|הודעה,הודעות,הודעת,סמסים,מסרון,מסרונים",
            "ALARM|השכמה,השכמות,השכמת,יקיצה,מעורר,מעוררים,התעוררות", "CLOCK|שעון,שעונים", "TIMER|טיימר,טיימרים", "REMINDER|תזכורת,תזכורות,תזכורתי",
            "NOTE|פתק,פתקים,פתקית,פנקס,הכתב", "SHOP|קניות,סופר,מכולת,מצרכים,סופרמרקט", "LIST|רשימה,רשימת,רשימות",
            "APP|אפליקציה,אפליקציית,אפליקציות,אפליקצית,תוכנה,תוכנת,יישום", "WIFI|וויפי,ויפי,וואיפיי,ווייפיי,ווייפי,וויפיי,wifi", "BT|בלוטות,בלוטוס,בלוטוט,בלוטוז",
            "SCREEN|מסך,צג,תצוגה,תצוגת", "BRIGHT|בהירות,תאורה,תאורת", "LIGHTER|בהיר,מואר,בהירה,גבוהה", "DARKER|כהה,חשוך,עמום,נמוכה,חלש",
            "BATTERY|סוללה,סוללת,בטריה,בטרייה,בטריית", "STORAGE|אחסון,זיכרון,זכרון", "SPACE|מקום,נפח", "FREE|פנוי,פנויים", "FILE|מסמך,מסמכים,מסמכי,קובץ,קבצים,קובצי,קבצי", "CAMERA|מצלמה,מצלמת", "PICTURE|תמונה,תמונות,תמונת",
            "BOOK|ספר,ספרים,ספרי,ספריה,ספרייה,גמרא,מקורות,אוצריא", "BUS|קו,קווים,אוטובוס,אוטובוסים,קוו", "STOPN|תחנה,תחנת,תחנות",
            "SOUND|סאונד,ווליום,עוצמה,עוצמת,קול,וליום", "NOISE|צליל,צלילים,רעש", "RING|צלצול,צלצולים,צילצול", "SILENT|שקט,שקטה,דממה,דומיה,שתיקה", "VIB|רטט,רטוט,ירטוט,תרטוט,לרטוט,רוטט,ויברציה",
            "FLASH|פנס,הפנס", "LIGHT|אור", "WHERE|איפה,איפו,היכן,מיקום,המיקום,אייפה", "BEME|נמצא,נמצאים,עומד,עומדים,מיקומי,מיקום", "MISSED|אבודות,אבודה,פספסתי,פספסנו,החמצתי,נענו,נענתה,נענו",
            "TRIED|ניסה,ניסו,חיפש,חיפשו,התקשרו,צלצלו", "PAUSE|פאוזה,פוזה", "LESS|פחות", "ENOUGH|מספיק,תספיק,די,חלאס", "OTHER|אחר,אחרת,שונה", "BEFORE|לפני,מקודם,שלפני,לפנכן", "NEXT|הבא,הבאה,שאחרי,אחריו,קדימה,הלאה", "PREV|קודם,קודמת,אחורה,שלפני", "LAST|אחרון,אחרונה,אחרונות,אחרונים", "NEW|חדש,חדשה,חדשות,חדשים,נכנסות,נכנסו",
            "SIDDUR|סידור", "SUNSET|שקיעה,שקיעת,שוקעת,שקיע", "SUN|שמש,חמה", "STARS|כוכבים", "SUNRISE|הנץ,נץ,זריחה,זריחת", "MIDNIGHT|חצות", "SHEMA|שמע", "RECITE|קריאת,קריית,קרית,לקרוא,לקרא",
            "CANDLES|נרות,נר", "SHABBAT|שבת", "EXIT|יוצאת,יוצא,יוצאים,יציאת,צאת,צאתה,מוצאי,צט,תצא", "LIGHTS|מדליקים,מדליק,הדלקת,להדליק,כניסת,נכנסת", "OMER|עומר,העומר", "PARASHA|פרשה,פרשת",
            "DIARY|יומן,פגישות,אירועים,לוז", "REMEMBER|לזכור,שאזכור", "SETTINGS|הגדרות,העדפות", "PHONE|טלפון,מכשיר", "COPYN|עותק,העתק,גיבוי", "CONTACTS|קשר", "PEOPLE|אנשי",
            "Q|מה,כמה,איזה,איזו,אילו,אלו,איפה,מהו,מהי,באיזה,באיזו,האם,היכן", "WHO|מי", "WHEN|מתי,ממתי", "UNTIL|עד,סוף,נגמר,נגמרת,מסתיים,מסתיימת", "LEFT|נשאר,נותר,נשארו,נותרו", "TIME|זמן,זמני,שעה,שעות,דקות",
            "ARRIVE|מגיע,מגיעים,יגיע,יגיעו,עובר,עוברים,יעבור,בא,באים,יבוא,תגיע,להופיע,קרוב,רחוק,מחכים", "PCT|אחוז,אחוזים", "PLUS|ועוד,פלוס", "MINUS|מינוס", "MUL|פעמים",
            "NEG|לא,אל,בלי,אין,שלא,מבלי", "NORMAL|רגיל,רגילה,רגילים", "MORE|עוד,יותר,נוסף,נוספים", "HIGH|חזק,חזקה,גבוה", "LOW|חלש,חלשה,נמוך",
            "FOLDER|תיקייה,תיקיה,תיקיית,תיקית,תיקיות,תקייה,תקיית", "VIDEO|סרטון,סרטונים,סרטוני", "TRASHN|סל,מחזור,אשפה", "CARD|כרטיס", "SINGERS|זמרים,אמנים", "ALL|כל,כולם,כולן", "DUPN|השמעה",
            "BLOCK|מייל,אימייל,דואל,מונית,תנור,מזגן,דוד,פיצה,פיתה,משלוח,כרטיס,תור,כביסה,מדפסת,פקס"};

    /** מילים שלא משנות את הבקשה: נימוס, כינויים, "אני רוצה ש", "עכשיו". */
    private static final Set<String> FILLER = new HashSet<>();

    static {
        for (String w : ("בבקשה נא אנא תודה תודות רבה סליחה מחילה סלח תסלח צדיק נשמה חביבי אחי ידידי יישר ישר כוח כח טובה טובך בטובך רגע שנייה עכשיו כבר מהר מיד דחוף קצת איזה איזשהו משהו אחד אחת"
                + " לי לנו לך אותי אותנו אותו אותה אותם אותן את של שלי שלנו שלך שלו שלה שלהם אני אנחנו אתה רוצה רוצים צריך צריכים מבקש מבקשים אבקש אבקשך נבקש אשמח נשמח מעוניין מעוניינים"
                + " הייתי היינו חייב חייבים מוכן תוכל תוכלו אפשר יכול יכולים אולי בוא בואו בא מתחשק מקווה זה זו זאת הזה הזאת הזו אצלך אצלי ממך ממני אם רק גם שוב אז נו טוב היי הי שלום בוקר ערב לילה"
                + " על אל עם מן כן יאללה פה כאן כאלה ככה איך יש הוא היא תעשה עשה לעשות נעשה תעזור עזור לעזור מאוד ממש לרגע ברקע במקרה זוכר קשה לא_קשה הכל הכול תדאג דאג שיהיה תהיה היום כבודו בעל"
                + " העוזר עוזר אישי אליהם ליד אלי אליי אלינו שמישהו מישהו שאני שאנחנו כי כדי להיות חמוד יקר אהוב תגיד אמור להגיד תגידו לומר שתגיד בסדר ואז ועכשיו טיפה טיפטיפה בלבד נוכחי נוכחית תכף ומיד").split(" ")) FILLER.add(fold(w));
    }

    /** מילים שמספרות על משהו שהיה: משפט כזה הוא לא בקשה. */
    private static final Set<String> STORY = new HashSet<>(Arrays.asList("הוא", "היא", "הם", "אתמול", "שלשום", "היה", "היו", "היתה", "הייתה", "אמר", "אמרה", "אמרו", "שאל",
            "שאלה", "סיפר", "כבר", "תמיד", "פעם", "ענו", "ענה", "הלך", "הלכה", "הלכנו", "קנינו", "קנית", "נפל", "נפלה", "נשבר", "נשברה", "קיבלנו", "הגיע", "הגיעה", "הגיעו", "התחיל", "התחילה", "התפללנו", "הדלקנו", "שמענו", "קבענו", "נפגשנו", "נתן", "נתנה", "לקח", "בישל", "ישן", "ישנה", "סגור", "סגורה", "נסענו", "דיברנו", "חיפש", "הרים"));

    private static final Map<String, Set<String>> EXACT = new HashMap<>(6000);
    /** שלד צליל ואורך -> הצורות. */
    private static final Map<String, List<String>> SOUND = new HashMap<>(4000);
    /** הטיות פועל: מהן מורידים רק ו/ש/כש בתחילת המילה. */
    private static final Set<String> VERB_FORMS = new HashSet<>(4000);
    /** צורות הווה ("כותב", "שומעים"): מתארות, לא מבקשות. */
    private static final Set<String> PRESENT = new HashSet<>();

    static {
        for (String v : VERBS) {
            int bar = v.indexOf('|');
            String c = v.substring(0, bar);
            String[] p = v.substring(bar + 1).split(",");
            for (String s : new String[]{p[0], plural(p[0]), p[0] + "י"}) verb(s, c);
            String fut = p[1];
            for (char pre : "תינא".toCharArray()) verb(pre + fut, c);
            verb("ת" + plural(fut), c);
            verb("י" + plural(fut), c);
            verb("ת" + fut + "י", c);
            for (int i = 2; i < p.length; i++) {
                verb(p[i], c);
                if (i == 3) {
                    PRESENT.add(fold(p[i]));
                    PRESENT.add(fold(p[i] + "ים"));
                    verb(p[i] + "ים", c);
                    if (!p[i].endsWith("ה") && p[i].length() > 2) { // "שומעת", "מחפשות"
                        PRESENT.add(fold(p[i] + "ת"));
                        PRESENT.add(fold(p[i] + "ות"));
                        verb(p[i] + "ת", c);
                        verb(p[i] + "ות", c);
                    }
                }
            }
        }
        for (String n : NOUNS) {
            int bar = n.indexOf('|');
            for (String w : n.substring(bar + 1).split(",")) put(w, n.substring(0, bar));
        }
    }

    /** "רשום" -> "רשמו", "פתח" -> "פתחו". */
    private static String plural(String s) {
        int n = s.length();
        if (n == 4 && s.charAt(2) == 'ו') return s.substring(0, 2) + s.charAt(3) + "ו";
        if (s.endsWith("ה") && n > 2) return s.substring(0, n - 1) + "ו";
        return s + "ו";
    }

    /** הטיה של פועל שהעוזר מכיר ("תפתח", "רוצים" - לא). */
    static boolean verbForm(String w) {
        return VERB_FORMS.contains(fold(w));
    }

    private static void verb(String w, String c) {
        VERB_FORMS.add(fold(w));
        put(w, c);
    }

    private static void put(String w, String c) {
        String f = fold(w);
        add(EXACT, f, c);
        String s = sound(f);
        if (f.length() >= 4 && s.length() >= 3) form(s + f.length(), f);
        if (f.length() == 3) form(letters(f), f);
    }

    private static void form(String k, String f) {
        List<String> l = SOUND.get(k);
        if (l == null) SOUND.put(k, l = new ArrayList<>(1));
        if (!l.contains(f)) l.add(f);
    }

    private static void add(Map<String, Set<String>> m, String k, String c) {
        Set<String> s = m.get(k);
        if (s == null) m.put(k, Collections.singleton(c));
        else if (!s.contains(c)) {
            Set<String> n = new HashSet<>(s);
            n.add(c);
            m.put(k, n);
        }
    }

    /** אותיות סופיות -> רגילות, בלי סימנים וניקוד. */
    static String fold(String w) {
        StringBuilder b = new StringBuilder(w.length());
        for (int i = 0; i < w.length(); i++) {
            char c = w.charAt(i);
            switch (c) {
                case 'ך': c = 'כ'; break;
                case 'ם': c = 'מ'; break;
                case 'ן': c = 'נ'; break;
                case 'ף': c = 'פ'; break;
                case 'ץ': c = 'צ'; break;
                default: break;
            }
            if (c >= 'א' && c <= 'ת' || Character.isDigit(c) || c >= 'a' && c <= 'z') b.append(c);
            else if (c >= 'A' && c <= 'Z') b.append(Character.toLowerCase(c));
        }
        return b.toString();
    }

    /** שלד הצליל של מילה מקופלת. */
    static String sound(String f) {
        StringBuilder b = new StringBuilder(f.length());
        for (int i = 0; i < f.length(); i++) {
            char c = f.charAt(i);
            if (i > 0 && (c == 'ו' || c == 'י' || c == 'א' || c == 'ע' || c == 'ה')) continue;
            c = cls(c);
            if (b.length() > 0 && b.charAt(b.length() - 1) == c) continue;
            b.append(c);
        }
        return b.toString();
    }

    /** אותו שלד צליל, והאורך שונה באות אחת לכל היותר ("בירת" אינה "בהירות"). */
    private static Set<String> near(String f) {
        String s = sound(f);
        if (s.length() < 3) return NONE;
        String best = null;
        double min = 0.7;
        for (int d : new int[]{0, 1, -1}) {
            List<String> l = SOUND.get(s + (f.length() + d));
            if (l == null) continue;
            for (String x : l) {
                double c = Understand.distance(f, x);
                if (c < min) {
                    min = c;
                    best = x;
                }
            }
        }
        return best == null ? NONE : EXACT.get(best);
    }

    /** מילה קצרה: אותן אותיות לפי הצליל, בלי להשמיט כלום ("סים" = "שים"). */
    private static String letters(String f) {
        StringBuilder b = new StringBuilder("=");
        for (int i = 0; i < f.length(); i++) {
            char c = f.charAt(i);
            b.append(c == 'ע' || c == 'ה' || c == 'ז' ? c : cls(c));
        }
        return b.toString();
    }

    static char cls(char c) {
        switch (c) {
            case 'ט': return 'ת';
            case 'ח': case 'ק': return 'כ';
            case 'ע': case 'ה': return 'א';
            case 'ס': case 'ז': return 'ש';
            default: return c;
        }
    }

    private static final Set<String> NONE = Collections.emptySet();

    /** המושגים של מילה מקופלת, בדיוק כמו שהיא (כולל אותיות שימוש). */
    static Set<String> exact(String f) {
        Set<String> s = EXACT.get(f);
        if (s != null) {
            // "הצג" - פועל, וגם הצג (המסך)
            Set<String> n = f.length() > 2 && f.charAt(0) == 'ה' ? NOUN_ONLY.get(f.substring(1)) : null;
            if (n == null || s.containsAll(n)) return s;
            Set<String> b = new HashSet<>(s);
            b.addAll(n);
            return b;
        }
        // "תמחקת תזכורת": ההכתבה הצמידה את "את" לפועל
        if (f.length() > 4 && f.startsWith("ת") && f.endsWith("ת") && VERB_FORMS.contains(f.substring(0, f.length() - 1))) return EXACT.get(f.substring(0, f.length() - 1));
        for (int cut = 1; cut <= 2 && f.length() - cut >= 2; cut++) {
            if ("והבלמשכ".indexOf(f.charAt(cut - 1)) < 0) break;
            String r = f.substring(cut);
            if ((s = EXACT.get(r)) == null) continue;
            // "לתפתח" אינו מילה: מפועל יורדים רק ו, ש, כש
            if (VERB_FORMS.contains(r) && !f.substring(0, cut).matches("[וש]|כש|וש")) {
                Set<String> nouns = new HashSet<>();
                for (String c : s) if (isNoun(r, c)) nouns.add(c);
                if (nouns.isEmpty()) continue;
                return nouns;
            }
            return s;
        }
        return NONE;
    }

    private static final Map<String, Set<String>> NOUN_ONLY = new HashMap<>();

    static {
        for (String n : NOUNS) {
            int bar = n.indexOf('|');
            for (String w : n.substring(bar + 1).split(",")) add(NOUN_ONLY, fold(w), n.substring(0, bar));
        }
    }

    private static boolean isNoun(String f, String c) {
        Set<String> s = NOUN_ONLY.get(f);
        return s != null && s.contains(c);
    }

    /** המושגים לפי הצליל ("תסקיר" = "תזכיר"). ריק כשאין. */
    static Set<String> heard(String f) {
        if (f.length() == 3) {
            List<String> l = SOUND.get(letters(f));
            return l == null || l.size() != 1 ? NONE : EXACT.get(l.get(0));
        }
        if (f.length() < 4) return NONE;
        Set<String> r = near(f);
        if (r.isEmpty() && f.length() >= 5 && "והבלמש".indexOf(f.charAt(0)) >= 0) r = near(f.substring(1));
        if (!r.isEmpty()) return r;
        return NONE;
    }

    /** שגיאת הקלדה במילה ארוכה: שתי אותיות שהתחלפו, אות מיותרת או אות חסרה - רק כשיש פירוש אחד. */
    static Set<String> typo(String f) {
        if (f.length() < 5 || f.length() > 12) return NONE;
        Set<String> hit = NONE;
        int n = f.length();
        for (int i = 0; i + 1 < n; i++) {
            hit = one(hit, f.substring(0, i) + f.charAt(i + 1) + f.charAt(i) + f.substring(i + 2));
            if (hit == null) return NONE;
        }
        for (int i = 0; i < n; i++) {
            hit = one(hit, f.substring(0, i) + f.substring(i + 1));
            if (hit == null) return NONE;
        }
        for (int i = 1; i <= n; i++) {
            for (char c = 'א'; c <= 'ת'; c++) {
                hit = one(hit, f.substring(0, i) + c + f.substring(i));
                if (hit == null) return NONE;
            }
        }
        return hit;
    }

    /** null = כבר שני פירושים שונים. */
    private static Set<String> one(Set<String> have, String w) {
        Set<String> s = w.length() >= 5 ? EXACT.get(w) : null;
        if (s == null && w.length() >= 6 && "הבלש".indexOf(w.charAt(0)) >= 0) s = NOUN_ONLY.get(w.substring(1));
        if (s == null || s.equals(have)) return have;
        return have.isEmpty() ? s : null;
    }

    static boolean verb(String f) {
        return VERB_FORMS.contains(f) || f.length() > 3 && (f.charAt(0) == 'ו' || f.charAt(0) == 'ש') && VERB_FORMS.contains(f.substring(1));
    }

    static boolean present(String f) {
        return PRESENT.contains(f) || f.length() > 3 && f.charAt(0) == 'ה' && PRESENT.contains(f.substring(1));
    }

    static boolean filler(String f) {
        return FILLER.contains(f) || f.length() > 2 && f.charAt(0) == 'ו' && FILLER.contains(f.substring(1));
    }

    static boolean story(String f) {
        for (String s : new String[]{f, f.length() > 3 && (f.charAt(0) == 'ו' || f.charAt(0) == 'ש') ? f.substring(1) : f}) if (STORY_F.contains(s)) return true;
        // "דיברתי", "התקשרנו" - עבר בגוף ראשון ("היינו", "רצינו" - נימוס)
        return f.length() >= 5 && f.endsWith("תי") && !filler(f) && !f.equals("הייתי");
    }

    private static final Set<String> STORY_F = new HashSet<>();

    static {
        for (String s : STORY) STORY_F.add(fold(s));
        STORY_F.remove(fold("כבר"));
    }
}
