# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

# עוזר אישי

עוזר קולי בעברית, אופליין לגמרי, מאנדרואיד 4.4 עד 16 (Java, minSdk 19, compileSdk/targetSdk 36, בלי AndroidX). מכשיר יעד: Xiaomi/Duoqin Qin 1S+ (מקשים, 2 ליבות, 512MB RAM). קלט בהקלדה או בהכתבה, תשובה מוצגת ו/או מוקראת לפי בחירת המשתמש. כל התקשורת עם המשתמש - בעברית בלבד.

## בנייה והרצה
- רק ב-GitHub Actions (`.github/workflows/build.yml`). לא לבנות מקומית ולא להוריד SDK/NDK. בדיקות יחידה ב-JVM (`app/src/test`, JUnit 4) רצות ב-job `test` (`gradle testDebugUnitTest -PnoNative`), וה-job `app` תלוי בו - בדיקה שנכשלת עוצרת את ה-Release.
- כל push ל-main מפעיל בנייה ומפרסם Release בשם `v1.N` - N = מספר תגיות `v1.*` שכבר קיימות (v1.0 הראשונה), וה-`versionName` באפליקציה זהה; `versionCode` = מספר הריצה. לעקוב לבד: `gh run list -L 1`, `gh run view <id> --log-failed`. הרשת (NetFree) מנתקת לפעמים - לנסות שוב.
- `ndkVersion` חייב להתאים ל-NDK שבנה את ORT (25.2.9519653). לפני push של C++ - לבדוק מול `onnxruntime_c_api.h` של v1.16.0.
- AGP 8.9.1 (`build.gradle`), Gradle 8.11.1 (`gradle-version` ב-workflow, בשני מקומות), בלי wrapper. ה-APK נקרא `ozer-ishi.apk` (`outputFileName` = שם הפרויקט) - לא לשנות: המשתמשים והעדכון מתוך האפליקציה מכירים את השם.
- בדיקה אחת: `gradle testDebugUnitTest -PnoNative --tests il.ozerishi.ShabbatTest` (רק ב-CI). `testOptions.unitTests.returnDefaultValues = true` - מחלקות אנדרואיד (כולל org.json) הן סטאבים שמחזירים ברירות מחדל, אז בדיקה שתלויה בהן עוברת בלי לבדוק כלום; לבדוק פונקציות טהורות.
- בדיקה במחשב: "גשר" (`gesher-app.cmd install|launch`); באנדרואיד חדש תיקיית העבודה היא `%LOCALAPPDATA%\Gesher\data\media\0\Android\data\il.ozerishi\files\`. קובץ `autotest.txt` שם (שורה לכל בקשה, `@wav` = תמלול `test.wav`) מריץ בקשות בפתיחה ורושם את התשובות ב-`log.txt`.
- קבצים שלא נכנסים למאגר (ב-`.git/info/exclude`): `בדיקות-גרסה-חדשה.md` (רשימת בדיקות למשתמש), `שינויים-*.md`, `פוסט-*.md`, `docs/post-mitmachim.md`, `docs/icon-180.png`, `.claude/`.
- עריכה בסקריפט Python: חלק מהקבצים CRLF (להמיר ולהחזיר), ו-heredoc ב-bash משבש לוכסנים - לכתוב את הסקריפט לקובץ.

## ארכיטקטורה וזרימת נתונים
- `MainActivity` - מסך שיחה שנבנה בקוד (בלי XML): פס עליון, רצף תשובות (כרטיסים עם פעולות), שורת כתיבה עם מיקרופון. מחבר בין הרכיבים; כל ההבנה ב-`Assistant`, כל העיצוב ב-`Ui` (Material 3: 6 ערכות צבע שנגזרות מצבע בסיס, מצב בהיר/כהה/מערכת, רקעים עם מצבי לחיצה ומיקוד - טבעת עבה למקשים, דיאלוגים משלנו כי AlertDialog ב-4.4 לא מקבל עיצוב: `choose`, `input` עם כפתור נוסף, `pick` רשימה ארוכה עם סינון, `sheet` חלון גלילה; השיטה לקוחה מ"מניינים קרובים", הכול נבנה בקוד במקום קובץ XML לכל צבע).
- `Assistant` - הבנת בקשות בכללים (regex, בלי מודל שפה) -> `Reply` (כותרת, טקסט, טקסט להקראה, פעולות, בחירות). שומר הקשר: ערך פתוח ל"המשך", חיוג שמחכה לאישור, איש הקשר האחרון. רץ בתהליכון רקע. מפוצל לשרשרת ירושה (רק לקריאות, הקוד לא שוכתב): `AssistantBase` <- `AssistantPeople` <- `AssistantPhone` <- `AssistantTools` <- `AssistantCommands` <- `AssistantLinks` (האפליקציות הנלוות, דורס את alarm/timer/addNote/listNotes/searchNotes/daily) <- `Assistant` (`handle`/`handleInner`/`extra`). שכבה תחתונה שקוראת למתודה משכבה עליונה - צריכה הצהרת `abstract` ב-`AssistantBase`.
- `Core` ו-`Files`: `Core` מחזיק את Assistant/Recognizer/Speaker מעבר לסיבובי מסך, מריץ בקשות בתהליכון "brain", שומר היסטוריה ב-`files/history.json`. `Core.Screen` (`attach`/`detach`), מסך זמני (חלון ההכתבה) שומר את הקודם ב-`under` ומחזיר אותו ב-detach. `Core.onFinal` מפעיל `HearingFixes` על כל טקסט מוכתב (לא על הקלדה). מתקין handler לקריסות -> `Ozer/crash.txt` + כרטיס בפתיחה הבאה. `Files`: תיקיית עבודה `/sdcard/Ozer` (או התיקייה הפרטית באנדרואיד חדש), לוג `log.txt`, תיקיות לחיפוש קבצי ZIM.
- סדר הכללים ב-`Assistant.handle` חשוב: מצב רשימה -> מצב מתן שם (וביטול השם שנשמר) -> אישורים -> בחירה בקול מהצעות קודמות (`pickOffered`: "הראשון"/"כן"/"לא", תוך 60 שניות) -> חירום (מיד אחרי האישורים) -> פיצול ל"ואז"/"ואחר כך" (`multiStep`, עד 4 חלקים; חלק לא מובן מחזיר null ולא ניחוש - `stepping`) -> `commands` -> עזרה/המשך -> `extra` (ניקוי, גיבוי, מניין, `companion` - האפליקציות הנלוות, קניות, `phoneTools` כולל כינוי בקול לפני השומר, שעון, SMS, ואז "שומר" שמחזיר null לתזכורות/פתקים/חיוג, `moreTools` סיכום יומי/דף יומי/תאריכים/יחידות/כינויים ושומר "מה זה", ואז מכשיר/לוח/זמנים/מחשבון) -> שעה/פרשה/תאריך -> חיוג/תזכורות/פתקים -> אנציקלופדיה -> שם פקודה עם שגיאה של אות אחת (`fuzzyCommand`) -> ניחוש ערך -> "לא הבנתי". כלל חדש רחב מדי "גונב" בקשות - לבדוק מול ביטויים קיימים.
- זרימת פעולות ו-Activity: `Assistant` לא נוגע בממשק. פעולה עם `label == null` מתבצעת מיד ב-`MainActivity.onReply` (חיוג אחרי אישור, צילום, הקלטה, מיקום, פתיחת Intent); עם תווית - כפתור. `PERMIT` מבקש הרשאה ושולח שוב אחרי האישור; הרשאות "מסוכנות" חדשות רק לפי דרישה. `INTENT` = `Intent.toUri` (להוסיף `<queries>` במניפסט לכל Intent חדש - אנדרואיד 11+). כל Activity: `root.setFitsSystemWindows(true)` ב-SDK 35+ ו-`enableOnBackInvokedCallback="false"` במניפסט (`onKeyDown` של חזור ממשיך לעבוד).
- `Backup`: גיבוי/שחזור כל ההעדפות ל-`Ozer/settings-backup.json` (JSON עם סוג לכל ערך, מפענח משלו - `org.json` סטאב בבדיקות). מפתח חדש ב-`Prefs` - להוסיף ל-`Backup.KEYS` (עם טווח אם הוא אינדקס במערך) או ל-`Backup.EXCLUDED` (מצב מכשיר); `BackupTest` נכשל אם שכחו. אחרי שחזור: מצב לילה, מצב שבת, תזכורות, שירות הרקע ומהירות ההקראה מוחלים מחדש; "שחזר הגדרות" בקול - רק אחרי אישור (`pendingRestore`).

## מאגרים ומודולים מקומיים קשורים
מאגרים נפרדים המתממשקים עם "עוזר אישי" (חלקם אפליקציות חדשות שתומכות ב"עוזר אישי" וחלקם מאגרים שכנים/מקורות):
- **קורא ZIM:** `C:\Users\HP\Desktop\מאגרי גיטאב\אפליקציות\קורא ZIM`
- **הקריין 4.4:** `C:\Users\HP\Desktop\מאגרי גיטאב\אפליקציות\הקריין 4.4`
- **מניינים קרובים:** `C:\Users\HP\Desktop\מאגרי גיטאב\אפליקציות\מניינים קרובים`
- **עוזר אישי - לוח:** `C:\Users\HP\Desktop\מאגרי גיטאב\אפליקציות\עוזר אישי - לוח` (אפליקציה חדשה נפרדת שמתממשקת עם "עוזר אישי")
- **עוזר אישי - מקליט:** `C:\Users\HP\Desktop\מאגרי גיטאב\אפליקציות\עוזר אישי - מקליט` (אפליקציה חדשה נפרדת שמתממשקת עם "עוזר אישי")
- **עוזר אישי - פנקס:** `C:\Users\HP\Desktop\מאגרי גיטאב\אפליקציות\עוזר אישי - פנקס` (אפליקציה חדשה נפרדת שמתממשקת עם "עוזר אישי")
- **עוזר אישי - שעון:** `C:\Users\HP\Desktop\מאגרי גיטאב\אפליקציות\עוזר אישי - שעון` (אפליקציה חדשה נפרדת שמתממשקת עם "עוזר אישי")

## מלכודות
- מתחת ל-API 23: `Native` טוען `onnxruntime` לפני `ozer`.
- `nextFocusLeft/Right` פיזיים ולא מתהפכים ב-RTL - לשרשר ידנית.
- `setBackgroundResource`/`setBackgroundDrawable` מאפסים padding - להגדיר אחרי.
- רישיונות: מודל ההכתבה `ivrit-ai/zipformer2-66m-streaming-he` - CC-BY-4.0 (לציין במסך אודות). "אהרון" - רק דרך API ההקראה של המערכת.

## עבודה פתוחה (לקרוא בתחילת כל סשן)
- `PROGRESS.md` - מצב העבודה: מה הושלם, מה נשאר, והחלטות שממתינות למשתמש (push, גרסאות).
- `docs/ecosystem.md` - אפיון גרסה 1.4: ארבע האפליקציות הנלוות, ממשק החיבור (Link) ומה נכנס לעוזר עצמו (פרק 8).
- אין push ואין Release בשום מאגר בלי אישור מפורש של המשתמש.

## מדריכי עומק (לקריאה ממוקדת לפי הצורך)
- `docs/claude/voice-asr.md` - קול, הכתבה, ORT, הכתבה לאפליקציות אחרות ושירות עוזר דיגיטלי.
- `docs/claude/commands-macro.md` - שרשרת `Assistant`, "פקודות שלי", מתן שם, MacroDroid ומצבי רשימה/הכתבה.
- `docs/claude/system-services.md` - טלפון, מוזיקה, רקע/נגישות, עדכונים, מניינים והתממשקות לאפליקציות הנלוות.
- `docs/claude/hebrew-calendar.md` - לוח עברי, זמנים, תזכורות ומקורות מידע/עזרים.