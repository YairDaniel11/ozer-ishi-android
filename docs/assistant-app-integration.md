# חיבור אפליקציה ל"עוזר אישי" - אפיון למפתחים

גרסת ממשק 1 · טיוטה · 17.12.2026

המסמך מיועד למפתחי אפליקציות אנדרואיד שרוצים שהמשתמש יוכל לשאול את "עוזר אישי" (החבילה `il.ozerishi`) שאלה, לקבל תשובה מהנתונים של האפליקציה שלהם, ולעבור באותה לחיצה (או באמירה) למקום המדויק בתוך האפליקציה.

הכול עובד **בלי אינטרנט**, על **אנדרואיד 4.4 (API 19) ומעלה**, ובמכשירים עם מקשים ובלי מסך מגע.

---

## 0. דוגמה: אפליקציית נקודות עניין אופליין

1. המשתמש אומר לעוזר: **"איפה יש פיצה ברחוב חזון איש בבני ברק"**.
2. העוזר מזהה שהבקשה מתאימה לאפליקציה שלכם (לפי מה שהיא הצהירה, סעיף 3), ושולח לה שאילתה.
3. האפליקציה מחפשת במאגר שלה ומחזירה רשימה: שם, כתובת, מרחק, טלפון ומזהה לכל עסק.
4. העוזר מציג את הרשימה בשיחה (ממוספרת) ומקריא את הראשונים: "מצאתי 4 פיצריות ברחוב חזון איש בבני ברק. הראשונה: פיצה X, חזון איש 12...".
5. המשתמש בוחר: לחיצה על שורה, או בקול - "השנייה", "תפתח את השלישית", או בשם העסק.
6. העוזר פותח את האפליקציה שלכם **בכרטיס של העסק שנבחר** (סעיף 6).

```
משתמש ──(קול/הקלדה)──► עוזר אישי ──call("search")──► האפליקציה שלכם (ContentProvider)
                                ◄──── JSON: רשימת תוצאות ────
משתמש ──(בחירה)────────► עוזר אישי ──startActivity(OPEN_ITEM, id)──► המסך של הפריט באפליקציה
```

---

## 1. עקרונות

- **האפליקציה שלכם עונה, העוזר מציג.** אין צורך לכתוב ממשק משתמש בשביל העוזר. מחזירים נתונים, והעוזר מציג ומקריא אותם בסגנון שלו.
- **בלי רשת.** השאילתה עוברת בתוך המכשיר (Binder). אסור לאפליקציה לפנות לרשת כדי לענות.
- **בלי תלות.** האפליקציה ממשיכה לעבוד כרגיל גם כשהעוזר לא מותקן. אין צורך בספרייה, ב-AndroidX או בחתימה משותפת.
- **מהיר.** תשובה לחיפוש תוך שנייה במכשיר חלש (סעיף 8).
- **עברית.** כל הטקסט שמוצג או מוקרא למשתמש בעברית.
- **הממשק הזה ציבורי.** הוא נפרד מממשק החיבור הפנימי של העוזר לאפליקציות הנלוות שלו (שעון, פנקס, לוח, מקליט), שמוגן בחתימה. כל מפתח יכול לממש אותו, בחתימה שלו.

---

## 2. מה האפליקציה צריכה לממש

| רכיב | חובה? | מה הוא עושה |
|---|---|---|
| `ContentProvider` עם `intent-filter` של העוזר | חובה | דרכו העוזר מוצא את האפליקציה ושואל אותה (סעיפים 3-5) |
| מתודה `info` | חובה | מי אתם ועל מה אתם עונים |
| מתודה `search` | חובה | מקבלת את הבקשה, מחזירה רשימת תוצאות |
| Activity עם הפעולה `il.ozerishi.action.OPEN_ITEM` | חובה | פתיחת פריט לפי מזהה |
| מתודה `item` | רשות | פרטים מלאים על פריט אחד ("מה שעות הפתיחה שלה?") |
| מתודה `vocab` | רשות | מילים שהזיהוי הקולי צריך להכיר (שמות רחובות, עסקים) |

---

## 3. ההצהרה במניפסט

### 3.1 ה-Provider

```xml
<provider
    android:name=".ozer.OzerProvider"
    android:authorities="com.example.poi.ozer"
    android:exported="true">
    <!-- כך העוזר מוצא את האפליקציה. אסור לשנות את שם הפעולה. -->
    <intent-filter>
        <action android:name="il.ozerishi.action.ASSISTANT_PROVIDER" />
    </intent-filter>
    <!-- גרסת הממשק שהאפליקציה מממשת -->
    <meta-data android:name="il.ozerishi.assistant.api" android:value="1" />
</provider>
```

- `authorities`: כל שם ייחודי. מומלץ `<החבילה שלכם>.ozer`.
- `exported="true"` ובלי `android:permission`. הבדיקה מי פונה נעשית בקוד (סעיף 9).
- העוזר מוצא את כל האפליקציות התומכות עם `PackageManager.queryIntentContentProviders()` (קיים מ-API 19), בלי לפנות אליהן.
- `onCreate()` של ה-Provider רץ בתהליכון הראשי כשהתהליך עולה. לא לטעון בו מאגר או אינדקס - רק לאתחל משתנים, ולטעון בעצלתיים בקריאה הראשונה.

### 3.2 פתיחת פריט

```xml
<activity
    android:name=".PlaceActivity"
    android:exported="true">
    <intent-filter>
        <action android:name="il.ozerishi.action.OPEN_ITEM" />
        <category android:name="android.intent.category.DEFAULT" />
    </intent-filter>
</activity>
```

אפשר להשתמש ב-Activity קיים שמציג פריט (למשל כרטיס העסק). פרטים בסעיף 6.

### 3.3 אנדרואיד 11 ומעלה

- האפליקציה שלכם **לא צריכה** `<queries>` כדי לענות לעוזר. מערכת ההפעלה מאפשרת לה לראות את מי שפונה אליה.
- אם רוצים להציג באפליקציה "עובד עם עוזר אישי" רק כשהעוזר מותקן, מוסיפים:

```xml
<queries>
    <package android:name="il.ozerishi" />
</queries>
```

---

## 4. איך קוראים לאפליקציה

```java
Bundle out = getContentResolver().call(
        Uri.parse("content://com.example.poi.ozer"), method, null, extras);
```

- `method`: `"info"`, `"search"`, `"item"` או `"vocab"`.
- כל הפרמטרים ב-`extras` (מחרוזות ומספרים). `arg` לא בשימוש, חוץ ממקרה אחד: אם ב-`search` אין `text` ב-`extras`, יש לקחת את `arg` כ-`text`. זה מאפשר לבדוק מ-adb במכשירים ישנים (סעיף 11).
- הקריאה מגיעה ב-binder thread של האפליקציה שלכם, לא בתהליכון הראשי. מותר לגשת בה ל-SQLite, אבל לא לגעת בממשק.

### 4.1 מבנה כל תשובה

`call()` מחזיר `Bundle` עם המפתחות:

| מפתח | סוג | תוכן |
|---|---|---|
| `ok` | boolean | הצליח או לא |
| `api` | int | גרסת הממשק שהאפליקציה מדברת (כרגע `1`) |
| `json` | String | הנתונים: **אובייקט** JSON כמחרוזת (המבנה בכל מתודה בסעיף 5) |
| `error` | String | רק כש-`ok=false`: קוד שגיאה באנגלית (טבלה בסעיף 5.5) |
| `message` | String | רק כש-`ok=false`, רשות: הסבר קצר **בעברית** שהעוזר יכול להקריא כמו שהוא |

- מתודה שהאפליקציה לא מכירה: `ok=false`, `error="unsupported"`. העוזר יודע להמשיך בלעדיה.
- מפתחות לא מוכרים (בבקשה ובתשובה) - מתעלמים מהם. כך אפשר להוסיף שדות בלי לשבור גרסאות קודמות.
- אסור לזרוק חריגה מ-`call()`. תופסים הכול ומחזירים `ok=false, error="internal"`.

---

## 5. המתודות

### 5.1 `info` - חובה

**בקשה:** בלי פרמטרים.

**תשובה (`json`):**

```json
{
  "name": "נקודות עניין",
  "version": "2.3.1",
  "domains": ["poi"],
  "triggers": ["איפה יש", "איפה נמצא", "איפה אפשר לקנות", "מה יש ברחוב", "מה פתוח עכשיו"],
  "examples": ["איפה יש פיצה ברחוב חזון איש בבני ברק", "איפה יש מכולת קרוב אליי"],
  "wants_location": true,
  "has_item": true,
  "has_vocab": true,
  "needs_consent": false
}
```

| שדה | חובה? | תוכן |
|---|---|---|
| `name` | חובה | השם שהמשתמש קורא לאפליקציה, כפי שהעוזר יגיד אותו. המשתמש יוכל גם לפנות אליכם בשם: "חפש בנקודות עניין פיצה" |
| `version` | חובה | גרסת האפליקציה |
| `domains` | חובה | תחומים מהרשימה הסגורה בסעיף 5.1.1. עוזר לעוזר לבחור למי לשלוח |
| `triggers` | חובה | עד 20 ביטויים שבקשה מתחילה בהם. ביטוי של מילה אחת לא יספיק לבד (שם האפליקציה כן) |
| `examples` | רשות | עד 5 בקשות לדוגמה. העוזר מציג אותן במסך "מה אפשר לשאול" |
| `wants_location` | רשות | `true` אם המיקום משפר את התשובה. העוזר ישלח מיקום רק אם המשתמש אישר |
| `has_item`, `has_vocab` | רשות | האם `item` ו-`vocab` ממומשות |
| `needs_consent` | רשות | `true` אם האפליקציה מבקשת אישור מהמשתמש לפני שהיא עונה (סעיף 9.2) |

העוזר שומר את התשובה ומבקש אותה שוב רק כשגרסת האפליקציה משתנה (`versionCode`). לכן `info` יכולה להיות קבועה.

#### 5.1.1 תחומים (`domains`)

| ערך | מה זה | דוגמה |
|---|---|---|
| `poi` | מקומות, עסקים, כתובות | "איפה יש פיצה ברחוב..." |
| `transit` | תחבורה ציבורית | "מתי האוטובוס הבא בתחנה..." |
| `directory` | אנשים ומוסדות (ספר טלפונים, מוסדות קהילה) | "מה הטלפון של הגמ"ח..." |
| `books` | ספרים וטקסטים | "חפש את המילים... בספר..." |
| `products` | מוצרים ומחירים | "כמה עולה..." |
| `events` | אירועים, שיעורים, תפילות | "מתי השיעור הבא ב..." |
| `media` | שירים, הקלטות, שיעורים מוקלטים | "תמצא שיעור על..." |
| `other` | כל השאר | |

תחום חדש מוסיפים רק בתיאום, ועד אז משתמשים ב-`other`.

### 5.2 `search` - חובה

**בקשה (`extras`):**

| מפתח | סוג | תמיד? | תוכן |
|---|---|---|---|
| `text` | String | כן | הבקשה המלאה כפי שנשמעה, אחרי ניקוי של העוזר: "איפה יש פיצה ברחוב חזון איש בבני ברק" |
| `q` | String | כן | הבקשה בלי ביטוי הפתיחה שהתאים: "פיצה ברחוב חזון איש בבני ברק". אם הבקשה הייתה "חפש ב<שם> ...", זה מה שאחרי השם |
| `trigger` | String | לא | ביטוי הפתיחה שהתאים, מתוך `triggers` |
| `hint_what` | String | לא | ניחוש של העוזר: מה מחפשים ("פיצה") |
| `hint_where` | String | לא | ניחוש של העוזר: איפה ("רחוב חזון איש בבני ברק") |
| `lat`, `lon` | double | לא | מיקום המשתמש. רק אם `wants_location` והמשתמש אישר |
| `accuracy_m` | int | לא | דיוק המיקום במטרים |
| `location_age_s` | int | לא | בן כמה שניות המיקום |
| `limit` | int | כן | כמה תוצאות לכל היותר (ברירת מחדל 10, מקסימום 50) |
| `offset` | int | לא | לדפדוף ("עוד"): מאיזו תוצאה להמשיך. ברירת מחדל 0 |
| `voice` | boolean | כן | האם הבקשה נאמרה בקול (התוצאות יוקראו) |
| `deadline_ms` | long | כן | עד מתי (`System.currentTimeMillis()`) העוזר מחכה. אחרי זה התשובה לא תוצג, ומותר להפסיק לחפש |
| `request_id` | String | כן | מזהה הבקשה. להחזיר כמו שהוא |

`hint_what` ו-`hint_where` הם ניחוש בלבד, והם עלולים להיות שגויים. האפליקציה מכירה את שמות הרחובות והערים שלה טוב יותר מהעוזר, ועדיף לנתח את `q` בעצמה ולהשתמש ברמזים רק כגיבוי.

**תשובה (`json`):**

```json
{
  "request_id": "a81f",
  "handled": true,
  "confidence": 90,
  "title": "פיצה ברחוב חזון איש, בני ברק",
  "speech": "מצאתי 4 פיצריות ברחוב חזון איש בבני ברק.",
  "total": 4,
  "next_offset": -1,
  "results": [
    {
      "id": "biz/18342",
      "title": "פיצה X",
      "subtitle": "חזון איש 12, בני ברק",
      "detail": "פתוח עד 23:00 · כשר",
      "speech": "פיצה X, חזון איש 12",
      "distance_m": 350,
      "lat": 32.0849,
      "lon": 34.8338,
      "phone": "03-1234567",
      "open": null
    }
  ]
}
```

| שדה | חובה? | תוכן |
|---|---|---|
| `request_id` | חובה | כמו בבקשה |
| `handled` | חובה | `true` אם הבקשה מתאימה לאפליקציה, **גם אם לא נמצאו תוצאות**. `false` אם היא לא בשבילכם (למשל "איפה יש שיעור..." באפליקציית מסעדות). אז העוזר מנסה אחרים |
| `confidence` | רשות | 0-100: כמה האפליקציה בטוחה שהבינה. כשכמה אפליקציות עונות, העוזר מסדר לפי זה |
| `title` | רשות | כותרת לכרטיס בשיחה |
| `speech` | רשות | משפט פתיחה להקראה. כשאין תוצאות: הסבר ("לא מצאתי פיצה ברחוב חזון איש. יש 2 פיצריות ברחוב רבי עקיבא") |
| `total` | רשות | כמה תוצאות יש בסך הכול (גם מעבר ל-`limit`) |
| `next_offset` | רשות | ה-`offset` לבקשת ההמשך, או `-1` אם אין עוד |
| `results` | חובה | מערך, אולי ריק. **מסודר לפי הרלוונטיות** - העוזר לא ממיין מחדש |

**כל תוצאה:**

| שדה | חובה? | תוכן |
|---|---|---|
| `id` | חובה | מזהה יציב של הפריט באפליקציה, עד 200 תווים. העוזר מחזיר אותו ב-`OPEN_ITEM` וב-`item` |
| `title` | חובה | השם, עד 60 תווים |
| `subtitle` | רשות | שורה שנייה (כתובת), עד 80 תווים |
| `detail` | רשות | שורה שלישית (שעות, הערות), עד 80 תווים |
| `speech` | רשות | מה להקריא על התוצאה הזו. בלי - מוקראים `title` ו-`subtitle` |
| `distance_m` | רשות | מרחק מהמשתמש במטרים, אם נשלח מיקום |
| `lat`, `lon` | רשות | מיקום הפריט. העוזר יכול להציע "נווט" |
| `phone` | רשות | טלפון. העוזר יכול להציע "חייג" (תמיד עם אישור המשתמש) |
| `open` | רשות | Intent מותאם לפתיחה, כ-`Intent.toUri(Intent.URI_INTENT_SCHEME)`. בלעדיו העוזר משתמש ב-`OPEN_ITEM` עם `id` (סעיף 6) |

### 5.3 `item` - רשות

לשאלות המשך על פריט שנבחר: "מה שעות הפתיחה שלה?", "תקריא את הפרטים".

**בקשה:** `id`, `q` (שאלת ההמשך, אם יש), `request_id`, `deadline_ms`.

**תשובה (`json`):** אותם שדות של תוצאה, ובנוסף:

```json
{
  "id": "biz/18342",
  "title": "פיצה X",
  "lines": ["חזון איש 12, בני ברק", "א'-ה' 11:00-23:00, ו' 10:00-14:00", "כשרות: ..."],
  "answer": "פיצה X פתוחה היום עד 23:00."
}
```

- `lines`: עד 15 שורות להצגה בכרטיס.
- `answer`: רשות. תשובה ישירה ל-`q`, אם האפליקציה הבינה אותה.

### 5.4 `vocab` - רשות

הזיהוי הקולי של העוזר עובד במכשיר, ונותן עדיפות לביטויים שהוא מכיר: שמות אנשי קשר, פקודות ועוד. אם האפליקציה מחזירה את השמות שהמשתמשים שלה אומרים, הם יזוהו טוב יותר.

**בקשה:** `limit` (עד 500).

**תשובה (`json`):** `{"phrases": ["חזון איש", "רבי עקיבא", "פיצה", "מכולת", "בני ברק"]}`

- רק אותיות עבריות, ספרות ורווחים. בלי ניקוד וגרשיים.
- עד 4 מילים לביטוי.
- קודם הביטויים הנפוצים ביותר. העוזר עשוי לקצר את הרשימה.
- העוזר מבקש את הרשימה פעם ביום לכל היותר, ואחרי עדכון גרסה.

### 5.5 קודי שגיאה

| `error` | מתי |
|---|---|
| `unsupported` | המתודה לא ממומשת |
| `bad_request` | חסר פרמטר חובה או ערך לא תקין |
| `not_ready` | אין עדיין נתונים במכשיר (לא הורד מאגר, האפליקציה לא הופעלה) |
| `not_found` | ב-`item`: אין פריט כזה |
| `consent_required` | המשתמש עוד לא אישר את העוזר (סעיף 9.2) |
| `denied` | המשתמש סירב לאשר את העוזר |
| `busy` | האפליקציה עסוקה (למשל באמצע עדכון מאגר). העוזר ינסה שוב מאוחר יותר |
| `internal` | תקלה פנימית |

ב-`message` כדאי לכתוב משפט שאפשר להקריא כמו שהוא, למשל: "המאגר של נקודות עניין עוד לא הורד. אפשר להוריד אותו מתוך האפליקציה."

---

## 6. פתיחת פריט

כשהמשתמש בוחר תוצאה, העוזר פותח את האפליקציה כך:

```java
Intent i = new Intent("il.ozerishi.action.OPEN_ITEM")
        .setPackage("com.example.poi")
        .putExtra("id", "biz/18342")
        .putExtra("source", "il.ozerishi")
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
startActivity(i);
```

באפליקציה:
- קוראים את `id` מה-Intent (ב-`onCreate`, וגם ב-`onNewIntent` אם ה-Activity הוא `singleTop`/`singleTask`) ומציגים את הפריט.
- `id` שלא נמצא (נמחק מאז החיפוש): מציגים הודעה קצרה ופותחים את המסך הראשי, לא מסך ריק.
- כפתור "חזור" מהפריט חוזר לעוזר. לא לשים מסך פתיחה, פרסומת או בקשת הרשמה לפני הפריט.
- ה-Activity מיוצא, ולכן כל אפליקציה יכולה לפתוח אותו. מותר לו רק **להציג**. אסור שפתיחה שלו תמחק, תשלח, תחייג או תשנה משהו.

**Intent מותאם (`open` בתוצאה):** אם יש לכם כבר קישור עמוק (למשל `myapp://place/18342`), אפשר להחזיר אותו. העוזר יקבל אותו רק אם:
- הוא מכוון לחבילה שלכם (העוזר מציב `setPackage` לחבילה שלכם בכל מקרה);
- הוא נפתח ב-Activity מיוצא שלכם;
- הוא לא מבקש הרשאות ל-URI (`FLAG_GRANT_*`) ואין לו selector.

אחרת העוזר חוזר ל-`OPEN_ITEM`.

---

## 7. איך העוזר מציג ובוחר (לידיעה)

כך העוזר ישתמש בתשובות. אין צורך לממש את זה באפליקציה, אבל כדאי לדעת איך ייראו הנתונים:
- **הצגה:** כרטיס בשיחה עם `title`, ושורות ממוספרות של התוצאות (`title`, `subtitle`, `detail`, ומרחק אם יש). עד 10 בכל פעם, ו"עוד" מבקש את ההמשך עם `next_offset`.
- **הקראה:** `speech` של התשובה, ואחריו עד 3 תוצאות (`speech` של כל תוצאה), ובסוף "אמור מספר כדי לבחור".
- **בחירה בקול:** "הראשון", "השלישית", "האחרון", שם התוצאה ("פיצה X"), "תפתח את השנייה".
- **בחירה בלחיצה או במקשים:** כל שורה היא כפתור. אפשר לנוע ביניהן בחיצים.
- **אחרי בחירה:** כרטיס קצר של הפריט, עם הכפתורים "פתח ב<שם האפליקציה>", ובהתאם לנתונים גם "חייג" ו"נווט". "תפתח" בקול פותח את האפליקציה. "תפתח את השנייה" פותח ישר בלי כרטיס ביניים.
- **כמה אפליקציות:** אם שתי אפליקציות ענו על אותה בקשה, העוזר מציג את מי שענתה ב-`handled=true` עם `confidence` גבוה יותר, ומציע את השנייה בכפתור "גם ב<שם>".

---

## 8. מגבלות ביצועים

| מה | מגבלה |
|---|---|
| `search` - זמן תשובה | עד 1 שנייה. העוזר מחכה עד `deadline_ms` (בדרך כלל 2.5 שניות, כולל עליית התהליך). מה שמגיע אחרי זה - לא מוצג |
| `info`, `vocab` | עד 2 שניות |
| `item` | עד 1 שנייה |
| גודל תשובה | עד 100KB (מגבלת Binder היא 1MB לכל התהליך). אם צריך לקצר - לקצץ תוצאות, לא שדות |
| מספר תוצאות | לכבד את `limit`. לא יותר מ-50 |
| קריאות | העוזר לא ישלח יותר מ-30 קריאות בדקה לאפליקציה. אפשר לענות `busy` אם בכל זאת עמוס |

- **התחלה קרה:** במכשיר חלש (כמו Qin עם 4.4) העלאת תהליך האפליקציה לוקחת זמן. לא לטעון את כל המאגר לזיכרון בקריאה הראשונה. מומלץ SQLite עם אינדקס, או FTS3/FTS4 (קיימים ב-4.4).
- **זיכרון:** הקריאה יכולה להגיע כשהאפליקציה לא פתוחה. לא לפתוח בה Activity, לא להציג Toast ולא להפעיל שירות קדמי.

---

## 9. אבטחה ופרטיות

### 9.1 מי פונה

ה-Provider מיוצא, ולכן כל אפליקציה במכשיר יכולה לקרוא לו. בתחילת `call()`:

```java
String caller = getCallingPackage(); // ContentProvider.getCallingPackage(), קיים מ-API 19
```

- **נתונים ציבוריים** (נקודות עניין, לוחות זמנים, ספרים): מותר לענות לכל פונה, או רק ל-`il.ozerishi`. ההחלטה שלכם.
- **נתונים אישיים של המשתמש** (פתקים, הודעות, היסטוריה, חשבונות): לענות רק ל-`il.ozerishi`, ורק אחרי אישור המשתמש (9.2).
- בדיקת שם החבילה מונעת פנייה מקרית, אבל היא לא הגנה מלאה. העוזר חתום כרגע במפתח שאינו סודי, ולכן גם בדיקת חתימה לא מבטיחה הרבה. **לא לחשוף דרך הממשק מה שלא הייתם מוכנים שאפליקציה אחרת במכשיר תקבל אחרי אישור המשתמש.** סיסמאות, אסימונים ומספרי חשבון לא יוצאים אף פעם.

### 9.2 אישור המשתמש (אם `needs_consent=true`)

`call()` לא יכול להציג חלון. לכן:
1. בפנייה הראשונה מחזירים `ok=false, error="consent_required"`, וב-`json` את ה-Intent של מסך האישור: `{"consent": "<Intent.toUri(URI_INTENT_SCHEME)>"}`. ה-Intent חייב להיות של Activity בחבילה שלכם.
2. העוזר מציג "<שם האפליקציה> מבקשת אישור כדי לענות לך", עם כפתור שפותח את המסך.
3. במסך: "לאפשר לעוזר אישי לחפש ב<שם האפליקציה>?" - **אישור** / **לא**. שומרים את ההחלטה.
4. בפנייה הבאה עונים כרגיל, או `denied` אם המשתמש סירב. בהגדרות האפליקציה צריכה להיות אפשרות לבטל את האישור.

### 9.3 מה העוזר מבטיח מצדו

- המיקום נשלח רק לאפליקציה שהצהירה `wants_location`, ורק אחרי שהמשתמש אישר את זה בעוזר.
- אפליקציה חדשה שמצהירה על תמיכה מופעלת בעוזר רק אחרי אישור המשתמש, ואפשר לכבות כל אפליקציה בהגדרות העוזר.
- הפקודות המובנות של העוזר (חיוג, שעון מעורר, הודעות) קודמות תמיד ל-`triggers` של אפליקציות.
- חיוג למספר מתוצאה, או כל פעולה אחרת שיוצאת מהמכשיר, תמיד באישור המשתמש.
- התשובות לא נשמרות מעבר להיסטוריית השיחה של העוזר במכשיר, ולא יוצאות מהמכשיר.

---

## 10. עברית וזיהוי דיבור

הבקשה מגיעה מזיהוי דיבור, ולכן היא לא תמיד מדויקת. כדי למצוא תוצאות גם כשהטקסט לא מושלם:
- **ניקוי:** להסיר ניקוד, גרשיים ומירכאות (`׳ ״ ' "`) ומקפים, ולצמצם רווחים.
- **אותיות סופיות:** להשוות ך=כ, ם=מ, ן=נ, ף=פ, ץ=צ.
- **אותיות שימוש:** "ברחוב", "לבני ברק", "והפיצה", "שבחזון איש" - לנסות גם בלי ב/ל/מ/ה/ו/ש/כ בתחילת מילה, אם המילה המלאה לא נמצאה.
- **מילות מילוי:** להתעלם מ"רחוב", "ברחוב", "בעיר", "שכונת", "קרוב", "ליד", "יש", "של", "את" בזמן ההשוואה.
- **מספרים:** "חזון איש 12" ו"חזון איש שתיים עשרה" - הזיהוי מחזיר בדרך כלל ספרות, אבל כדאי לקבל את שניהם.
- **שגיאות כתיב:** לנסות התאמה מקורבת (מרחק עריכה 1 למילה של 4 אותיות ומעלה) כשאין התאמה מדויקת, ולהוריד את `confidence`.
- **מקום ללא עיר:** אם נאמר רק רחוב, להעדיף את העיר הקרובה למיקום (אם נשלח), ואחרת להחזיר את כל הערים ולציין את העיר ב-`subtitle`.

---

## 11. בדיקה בלי העוזר

שאילתה מה-adb (במכשיר עם USB debugging):

```
adb shell content call --uri content://com.example.poi.ozer --method info
adb shell content call --uri content://com.example.poi.ozer --method search --arg "איפה יש פיצה ברחוב חזון איש בבני ברק"
```

באנדרואיד חדש אפשר להעביר גם פרמטרים: `--extra limit:i:5`. בגרסאות ישנות שבהן `content call` חסר או לא מקבל פרמטרים, בודקים במכשיר חדש יותר.

פתיחת פריט:

```
adb shell am start -a il.ozerishi.action.OPEN_ITEM -p com.example.poi --es id "biz/18342"
```

בדיקות שכדאי שיעברו:
- `info` מחזירה `ok=true` עם `name`, `domains` ו-`triggers`.
- `search` עם בקשה שאינה שלכם מחזירה `handled=false` מהר.
- `search` בלי תוצאות מחזירה `handled=true` עם `speech` שמסביר.
- מתודה בשם `xyz` מחזירה `error="unsupported"`.
- `OPEN_ITEM` עם `id` שלא קיים לא קורס.
- 20 קריאות `search` ברצף לא מאטות את המכשיר ולא מגדילות זיכרון.

---

## 12. גרסאות

- גרסת הממשק במניפסט (`il.ozerishi.assistant.api`) ובכל תשובה (`api`). כרגע `1`.
- שדות ומתודות חדשים נוספים **בלי** להעלות גרסה. מי שלא מכיר אותם מתעלם.
- הגרסה עולה רק כשמשהו קיים משתנה בצורה שוברת. העוזר ימשיך לתמוך בגרסה 1 גם אחרי זה.
- העוזר שולח `api` (הגרסה הגבוהה שהוא מכיר) ב-`extras` של כל קריאה. אפשר להתעלם מזה בגרסה 1.

---

## 13. דוגמת קוד מינימלית (Java, API 19)

```java
package com.example.poi.ozer;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;

/** ממשק "עוזר אישי", גרסה 1. */
public class OzerProvider extends ContentProvider {
    private static final int API = 1;
    private static final String ASSISTANT = "il.ozerishi";

    @Override public boolean onCreate() {
        return true; // לא לטעון כאן את המאגר
    }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        Bundle out = new Bundle();
        out.putInt("api", API);
        if (extras == null) extras = new Bundle();
        try {
            // נתונים ציבוריים: עונים לכל פונה. לנתונים אישיים - לבדוק ASSISTANT ואישור משתמש.
            String caller = getCallingPackage();
            if ("info".equals(method)) return ok(out, info());
            if ("search".equals(method)) {
                String text = extras.getString("text");
                if (text == null) text = arg; // בדיקה מ-adb
                if (text == null) return fail(out, "bad_request", null);
                return ok(out, search(text, extras));
            }
            if ("item".equals(method)) {
                JSONObject item = item(extras.getString("id"));
                return item != null ? ok(out, item) : fail(out, "not_found", "לא מצאתי את המקום הזה.");
            }
            return fail(out, "unsupported", null);
        } catch (Throwable t) {
            return fail(out, "internal", "משהו השתבש בנקודות עניין.");
        }
    }

    private JSONObject info() throws Exception {
        return new JSONObject()
                .put("name", "נקודות עניין")
                .put("version", getContext().getPackageManager()
                        .getPackageInfo(getContext().getPackageName(), 0).versionName)
                .put("domains", new JSONArray().put("poi"))
                .put("triggers", new JSONArray().put("איפה יש").put("איפה נמצא").put("איפה אפשר לקנות"))
                .put("examples", new JSONArray().put("איפה יש פיצה ברחוב חזון איש בבני ברק"))
                .put("wants_location", true)
                .put("has_item", true);
    }

    private JSONObject search(String text, Bundle x) throws Exception {
        String q = x.getString("q", text);
        int limit = Math.max(1, Math.min(50, x.getInt("limit", 10)));
        int offset = Math.max(0, x.getInt("offset", 0));
        double lat = x.getDouble("lat", Double.NaN), lon = x.getDouble("lon", Double.NaN);

        // PoiDb.Query: הניתוח והחיפוש של האפליקציה (מה + איפה, עם ניקוי לפי סעיף 10)
        PoiDb.Query parsed = PoiDb.parse(getContext(), q);
        JSONObject res = new JSONObject().put("request_id", x.getString("request_id", ""));
        if (parsed == null) return res.put("handled", false).put("results", new JSONArray());

        List<PoiDb.Place> found = PoiDb.search(getContext(), parsed, lat, lon, offset, limit + 1);
        boolean more = found.size() > limit;
        JSONArray arr = new JSONArray();
        for (int i = 0; i < found.size() && i < limit; i++) {
            PoiDb.Place p = found.get(i);
            JSONObject r = new JSONObject()
                    .put("id", "biz/" + p.id)
                    .put("title", p.name)
                    .put("subtitle", p.street + " " + p.number + ", " + p.city)
                    .put("speech", p.name + ", " + p.street + " " + p.number);
            if (p.phone != null) r.put("phone", p.phone);
            if (p.hours != null) r.put("detail", p.hours);
            r.put("lat", p.lat).put("lon", p.lon);
            if (!Double.isNaN(lat)) r.put("distance_m", (int) PoiDb.distance(lat, lon, p.lat, p.lon));
            arr.put(r);
        }
        res.put("handled", true)
                .put("confidence", parsed.exact ? 90 : 60)
                .put("title", parsed.what + (parsed.where != null ? " ב" + parsed.where : ""))
                .put("next_offset", more ? offset + limit : -1)
                .put("results", arr);
        if (offset == 0) {
            res.put("speech", arr.length() == 0
                    ? "לא מצאתי " + parsed.what + (parsed.where != null ? " ב" + parsed.where : "") + "."
                    : "מצאתי " + (more ? "יותר מ-" + limit : String.valueOf(arr.length())) + " תוצאות.");
        }
        return res;
    }

    private JSONObject item(String id) throws Exception {
        if (id == null || !id.startsWith("biz/")) return null;
        PoiDb.Place p = PoiDb.get(getContext(), Long.parseLong(id.substring(4)));
        if (p == null) return null;
        return new JSONObject().put("id", id).put("title", p.name)
                .put("lines", new JSONArray().put(p.street + " " + p.number + ", " + p.city).put(p.hours));
    }

    private static Bundle ok(Bundle out, JSONObject data) {
        out.putBoolean("ok", true);
        out.putString("json", data.toString());
        return out;
    }

    private static Bundle fail(Bundle out, String error, String message) {
        out.putBoolean("ok", false);
        out.putString("error", error);
        if (message != null) out.putString("message", message);
        return out;
    }

    // ה-Provider משמש רק ל-call()
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
```

ובמסך הפריט:

```java
@Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    show(getIntent());
}

@Override protected void onNewIntent(Intent i) {
    super.onNewIntent(i);
    setIntent(i);
    show(i);
}

private void show(Intent i) {
    String id = i.getStringExtra("id");
    PoiDb.Place p = id != null && id.startsWith("biz/") ? PoiDb.get(this, Long.parseLong(id.substring(4))) : null;
    if (p == null) {
        Toast.makeText(this, "המקום לא נמצא", Toast.LENGTH_SHORT).show();
        startActivity(new Intent(this, MainActivity.class));
        finish();
        return;
    }
    // ... הצגת כרטיס העסק
}
```

---

## 14. רשימת בדיקה לפני שחרור

- [ ] Provider עם `intent-filter` לפעולה `il.ozerishi.action.ASSISTANT_PROVIDER`, `exported="true"`, ו-meta-data עם גרסת הממשק.
- [ ] `info` ו-`search` מחזירות `ok`, `api` ו-`json` במבנה שבסעיף 5.
- [ ] בקשה שאינה שלכם - `handled=false`. בלי תוצאות - `handled=true` עם `speech`.
- [ ] תשובה תוך שנייה במכשיר חלש, גם בקריאה הראשונה.
- [ ] `call()` לא זורק חריגה ולא נוגע בממשק.
- [ ] Activity עם `il.ozerishi.action.OPEN_ITEM` שפותח בדיוק את הפריט, ולא קורס על `id` לא קיים.
- [ ] כל הטקסט למשתמש בעברית.
- [ ] נתונים אישיים - רק ל-`il.ozerishi` ורק אחרי אישור המשתמש.
- [ ] האפליקציה עובדת כרגיל כשהעוזר לא מותקן.

שאלות ובקשות לשדות חדשים: לפנות למפתח "עוזר אישי".
