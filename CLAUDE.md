# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

# עוזר אישי

עוזר קולי בעברית, אופליין לגמרי, לאנדרואיד 4.4 ומעלה (Java, minSdk 19, בלי AndroidX). מכשיר יעד: Xiaomi/Duoqin Qin 1S+ (מקשים, 2 ליבות, 512MB RAM). קלט בהקלדה או בהכתבה, תשובה מוצגת ו/או מוקראת לפי בחירת המשתמש. כל התקשורת עם המשתמש - בעברית בלבד.

## בנייה והרצה
- רק ב-GitHub Actions (`.github/workflows/build.yml`). לא לבנות מקומית ולא להוריד SDK/NDK. אין בדיקות אוטומטיות.
- כל push ל-main מפעיל בנייה ומפרסם Release בשם `v1.N` - N = מספר תגיות `v1.*` שכבר קיימות (v1.0 הראשונה), וה-`versionName` באפליקציה זהה; `versionCode` = מספר הריצה. לעקוב לבד: `gh run list -L 1`, `gh run view <id> --log-failed`. הרשת (NetFree) מנתקת לפעמים - לנסות שוב.
- job `ort`: בונה ONNX Runtime 1.16.0 מקוד מקור (fork של intel, NDK r25c, Eigen מ-GitLab) ל-armeabi-v7a/API 19 (מכשיר) ול-x86_64/API 21 ("גשר" במחשב); נשמר במטמון. זהה למאגר "הקריין 4.4" - שם מתועדות כל המלכודות.
- job `app`: מוריד את מודל ההכתבה מ-Hugging Face (גרסה קבועה `ASR_REV`, בדיקת SHA256, מטמון) אל `app/src/main/assets/asr/`, ובונה עם `gradle assembleDebug`. המודל לא נשמר במאגר (72MB).
- `ndkVersion` חייב להתאים ל-NDK שבנה את ORT (25.2.9519653). לפני push של C++ - לבדוק מול `onnxruntime_c_api.h` של v1.16.0.
- בדיקה במחשב: "גשר" (`gesher-app.cmd install|launch`); באנדרואיד חדש תיקיית העבודה היא `%LOCALAPPDATA%\Gesher\data\media\0\Android\data\il.ozerishi\files\`. קובץ `autotest.txt` שם (שורה לכל בקשה, `@wav` = תמלול `test.wav`) מריץ בקשות בפתיחה ורושם את התשובות ב-`log.txt`.

## ארכיטקטורה
- `MainActivity` - מסך שיחה שנבנה בקוד (בלי XML): פס עליון, רצף תשובות (כרטיסים עם פעולות), שורת כתיבה עם מיקרופון. מחבר בין הרכיבים; כל ההבנה ב-`Assistant`, כל העיצוב ב-`Ui`.
- `Assistant` - הבנת בקשות בכללים (regex, בלי מודל שפה) -> `Reply` (כותרת, טקסט, טקסט להקראה, פעולות, בחירות). שומר הקשר: ערך פתוח ל"המשך", חיוג שמחכה לאישור, איש הקשר האחרון. רץ בתהליכון רקע.
- מקורות: `Contacts` (התאמה מקורבת של שמות), `Wiki` + `zim/` (קורא ZIM מהמאגר "קורא ZIM": חיפוש ערך והפיכת HTML לפסקאות), `Notes` (`Ozer/notes.txt`), `Reminders` (AlarmManager + `Receiver` שמתזמן מחדש אחרי הפעלה), `PhoneCalendar` (CalendarContract), `HebDate` (תאריך עברי - האלגוריתם נבדק מול תאריכים ידועים), `HebNum` (מספרים וזמנים מדוברים).
- קול: `Recognizer` (מיקרופון 16kHz -> `asr_jni.cpp`, עצירה אוטומטית לפי שקט), `Speaker` (TextToSpeech של המערכת = "אהרון"; חלוקה למשפטים, מיקוד שמע).
- `ModelInstaller` - מחלץ את המודל מ-assets ל-`files/asr` בהפעלה הראשונה (ושוב רק אם גודל הקבצים הארוזים השתנה). ה-assets לא דחוסים (`noCompress`).
- `Ui` - מערכת עיצוב בסגנון Material 3: 6 ערכות צבע שנגזרות מצבע בסיס, מצב בהיר/כהה/מערכת, רקעים עם מצבי לחיצה ומיקוד (טבעת עבה למקשים), דיאלוגים משלנו (AlertDialog ב-4.4 לא מקבל עיצוב). השיטה לקוחה מ"מניינים קרובים", אבל הכול נבנה בקוד במקום קובץ XML לכל צבע.
- `Files` - תיקיית עבודה `/sdcard/Ozer` (או התיקייה הפרטית באנדרואיד חדש), לוג `log.txt`, תיקיות לחיפוש קבצי ZIM.
- `Core` - מחזיק את Assistant/Recognizer/Speaker מעבר לסיבובי מסך, מריץ בקשות בתהליכון "brain", שומר היסטוריה ב-`files/history.json`.
- זרימת פעולות: `Assistant` לא נוגע בממשק. פעולה עם `label == null` מתבצעת מיד ב-`MainActivity.onReply` (חיוג אחרי אישור, צילום, הקלטה, מיקום, פתיחת Intent); עם תווית - כפתור. `PERMIT` מבקש הרשאה ושולח את הבקשה שוב אחרי האישור; הרשאות "מסוכנות" חדשות מתבקשות רק לפי דרישה. `INTENT` = `Intent.toUri` (להוסיף `<queries>` במניפסט לכל Intent חדש - אנדרואיד 11+).
- לוח עברי וזמנים: `Parasha`, `Holidays`, `Zmanim`/`SunTimes` (מ"מניינים קרובים"), `Tehillim` - נבדקו מול hebcal (פרשות וחגים 2000-2060, זמנים עד כמה שניות).
- טלפון: `Device` (סוללה, פנס, צלצול, עוצמה, SMS), `Phone` (יומן שיחות, הודעות נכנסות, אפליקציות, WiFi/בלוטות', אחסון, מיקום), `Capture` (צילום ב-Camera הישן על SurfaceTexture בלי תצוגה, הקלטה ב-MediaRecorder), `Guard` (מציאת הטלפון: 3 שיחות מאותו מספר תוך 5 דקות או SMS עם מילת קוד -> צלצול בערוץ ההתראות; מצב לילה ב-AlarmManager, מתוזמן מחדש אחרי הפעלה דרך `Reminders.Receiver`).
- רקע: `Background` - שירות קדמי (specialUse) עם התראה קבועה, שומר את המודל טעון; מופעל לפי הגדרה ובהפעלת המכשיר. `Keys` - שירות נגישות שמסנן מקשים: לחיצה ארוכה על מקש עוצמה פותחת הקשבה (לחיצה קצרה משנה עוצמה ידנית), וצילום מסך באנדרואיד 9+ בלבד.
- `Updater` - עדכון מתוך האפליקציה: GitHub Releases API (latest) -> הורדת ה-APK ל-`getExternalFilesDir("update")` -> מסך ההתקנה (`file://` עד API 23, `Updater$ApkProvider` מ-24). TLS 1.2 מופעל ידנית מתחת ל-API 21 ומעקב הפניות ידני. בדיקה אוטומטית פעם ב-12 שעות כשיש רשת; "אחר כך" דוחה את אותה גרסה ל-3 ימים. עובד רק כי ה-APK נחתם תמיד ב-`app/debug.keystore` הקבוע. זו הפעולה היחידה שמשתמשת ברשת.
- `Minyanim` - "מה המניין הקרוב": שואל את `content://com.meir.minyanimkrovim.query/` (ממשק שנוסף לאפליקציה "מניינים קרובים", מאגר שכן) - `profiles` (מיקומים שמורים) ו-`next?profile=&prayer=&count=`. המיקום נבחר לפי שם התווית בבקשה ("בית", "עבודה"...); כפתור פותח את האפליקציה עם `NEXT_MINYAN` + `extra.PROFILE`. שינוי בממשק - לעדכן בשני המאגרים.
- מצבי רשימה והכתבה (`Assistant.listItems`/`dictMode`): כל קלט עוקף את שאר הכללים, מצטרף לכרטיס אחד (`Reply.append` + `sep`/`tight`, בלי בועת בקשה דרך `isContinue`), והמיקרופון נפתח שוב לבד (`wantsListen`). `spoken()` הופך "פסיק"/"נקודה"/"רד שורה" לסימנים. הכתבה נשמרת ל-`Ozer/הכתבות/*.txt`, רשימה - כפתק או לרשימת הקניות.
- סדר הכללים ב-`Assistant.handle` חשוב: אישורים -> עזרה/המשך -> `extra` (ניקוי, קניות, `phoneTools`, שעון, SMS, ואז "שומר" שמחזיר null לתזכורות/פתקים/חיוג, ואז מכשיר/לוח/זמנים/מחשבון) -> שעה/פרשה/תאריך -> חיוג/תזכורות/פתקים -> אנציקלופדיה. כלל חדש רחב מדי "גונב" בקשות - לבדוק מול ביטויים קיימים.
- עריכה בסקריפט Python: חלק מהקבצים CRLF (להמיר ולהחזיר), ו-heredoc ב-bash משבש לוכסנים - לכתוב את הסקריפט לקובץ.

## מלכודות
- מתחת ל-API 23: `Native` טוען `onnxruntime` לפני `ozer`.
- `nextFocusLeft/Right` פיזיים ולא מתהפכים ב-RTL - לשרשר ידנית.
- `setBackgroundResource`/`setBackgroundDrawable` מאפסים padding - להגדיר אחרי.
- רישיונות: מודל ההכתבה ivrit-ai/zipformer2-66m-streaming-he - CC-BY-4.0 (לציין במסך אודות). "אהרון" - רק דרך API ההקראה של המערכת.
