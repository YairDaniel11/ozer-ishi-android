# הממשק של מובידוס לאפליקציות אחרות

גרסת-ממשק 1 · 9.12.2026

אפליקציה אחרת — עוזר דיגיטלי, אפליקציית אוטומציה, מסך-בית — יכולה:

1. **לשאול** את מובידוס ולקבל תשובה ב-JSON: חיפוש, תחנה עם זמני-היציאה הקרובים, קו וכיווניו, תחנות של כיוון, לוח-זמנים,
   תחנות קרובות, מסלול, מספר-החיוג, איתור מקום לפי טקסט ([§1](#1-שאילתות)).
2. **לפתוח** מסך במובידוס בקישור `moovidos://` ([§2](#2-פתיחת-מסכים-moovidos)).
3. **לנווט** דרך מובידוס בקישורי-הניווט הרגילים של אנדרואיד — `google.navigation:`, קישור-מסלול של Google Maps,
   Waze, `geo:` ([§3](#3-קישורי-ניווט)).

הכול עובד בלי אינטרנט: התשובות מהנתונים שבמכשיר. שמות התחנות, הקווים והמקומות בעברית, כמו במסד.

---

## 1. שאילתות

### איך שולחים

| | |
|---|---|
| Action | `ari.moovidos.com.action.QUERY` |
| Package | `ari.moovidos.com` (מומלץ — כך רק מובידוס תקבל את השאילתה) |
| Extra `query` | מחרוזת JSON — השאילתה |
| התשובה | Extra `result` — מחרוזת JSON |

שתי דרכים לקבל תשובה:

- **`startActivityForResult`** (או `registerForActivityResult`) — התשובה ב-`onActivityResult`.
- **`PendingIntent`** ב-Extra בשם `reply` — למי שאינו פעילות (שירות, אוטומציה). התשובה נשלחת אליו כ-fill-in עם Extra
  `result`. באנדרואיד 12 ומעלה ה-PendingIntent חייב להיות `FLAG_MUTABLE`, אחרת ה-Extra לא יתווסף.

מובידוס מזהה את האפליקציה השואלת לפי החבילה שלה (`getCallingPackage()`, או מי שיצר את ה-PendingIntent). שאילתה שאי-אפשר
לזהות את שולחה — `startActivity` רגיל בלי `reply` — לא נענית.

```kotlin
// Kotlin — מתוך Activity
val launcher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
    val json = JSONObject(r.data?.getStringExtra("result") ?: return@registerForActivityResult)
    if (json.getBoolean("ok")) {
        val data = json.getJSONObject("data")
        // ...
    } else {
        Log.w("app", "Moovidos: ${json.getString("error")}")
    }
}

val query = JSONObject().put("type", "stop").put("code", "2186").put("departures", 3)
launcher.launch(
    Intent("ari.moovidos.com.action.QUERY")
        .setPackage("ari.moovidos.com")
        .putExtra("query", query.toString())
)
```

```kotlin
// Kotlin — מתוך שירות, עם PendingIntent
val replyIntent = Intent(context, MyReceiver::class.java)   // BroadcastReceiver שלך
val flags = PendingIntent.FLAG_UPDATE_CURRENT or
    (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
val reply = PendingIntent.getBroadcast(context, 0, replyIntent, flags)
context.startActivity(
    Intent("ari.moovidos.com.action.QUERY")
        .setPackage("ari.moovidos.com")
        .putExtra("query", """{"type":"nearby","lat":31.7767,"lon":35.2345}""")
        .putExtra("reply", reply)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
)
// MyReceiver.onReceive: intent.getStringExtra("result")
```

### אישור המשתמש

בפעם הראשונה שאפליקציה שואלת, מובידוס מציגה למשתמש חלון: "האפליקציה X מבקשת לקבל ממובידוס מידע" — **אישור** או **לא**.
ההחלטה נזכרת; אפשר לבטל אותה בהגדרות ← כללי ← **אפליקציות מחוברות**, ואז האפליקציה תישאל שוב בפעם הבאה. סגירת החלון בלי
בחירה (חזור) — תשובה `denied` שאינה נזכרת.

### מבנה התשובה

הצלחה:

```json
{ "ok": true, "type": "stop", "id": 7, "data": { ... } }
```

כישלון:

```json
{ "ok": false, "error": "not_found", "message": "stop 99999", "id": 7 }
```

`id` — אם שלחתם `"id"` בשאילתה (מספר או מחרוזת), הוא חוזר כמו שהוא, לקשר תשובה לשאלה.

| `error` | מתי |
|---|---|
| `bad_request` | השאילתה אינה JSON, `type` לא מוכר, חסר שדה חובה, או ערך לא תקין (`date`, `time`) |
| `denied` | המשתמש לא אישר את האפליקציה |
| `rate_limited` | עברתם את המכסה (ראו למטה) |
| `not_ready` | מובידוס לא הופעלה במכשיר (רישיון / תקופת-ניסיון), או שאין בה נתונים |
| `not_found` | תחנה / וריאנט לא קיימים |
| `from_not_found`, `to_not_found` | במסלול: המוצא / היעד לא נמצאו |
| `internal` | תקלה פנימית |

### מגבלות

- **מכסה:** עד 30 שאילתות בדקה ו-600 ביום לכל אפליקציה.
- **גודל:** חיפוש / תחנות קרובות / קווים — עד 30 פריטים; עד 10 זמני-יציאה לכל כיוון בתחנה; עד 8 מסלולים; לוח-זמנים —
  וריאנט אחד ליום אחד.

### זמנים ותאריכים

- `time` — `"HH:MM"`, `date` — `"yyyyMMdd"`. בלעדיהם — עכשיו.
- יום-השירות מתחיל ב-04:00: שעה לפני 04:00 שייכת ללילה של היום הקודם (נסיעת 00:30 של "שישי בלילה" היא חלק מיום חמישי),
  כמו בכל האפליקציה.
- בתשובות שעה היא `"HH:MM"` (24 שעות), ו-`in_minutes` — כמה דקות מרגע-הייחוס.

---

### `info`

```json
{"type":"info"}
```

```json
{"api_version":1,"app_version":"2.0.240","data_from":"20261201","data_to":"20261231"}
```

`data_from` / `data_to` — טווח-התאריכים של לוחות-הזמנים במכשיר.

### `search` — כמו שדה-החיפוש

```json
{"type":"search","q":"71 סילבר","limit":10,"tab":"all"}
```

`tab`: `all` (ברירת-מחדל) / `lines` (קווים ותחנות) / `places` (מקומות, רחובות, כתובות). `limit` — 1–30.

```json
{
  "lines": [
    {"line":"71","agency_id":"16","agency":"סופרבוס","ref":"17071","destinations":["גילה","רמות"]}
  ],
  "stops": [
    {"code":"2186","name":"סילבר/מורגנטאו","address":"…","lat":31.74,"lon":35.21,"lines":["71","74"],
     "line_context":{"line":"71","agency_id":"16","variant_id":2258,"headsign":"גילה"}}
  ],
  "places": [
    {"kind":"place","name":"סופר-פארם","locality":"קטמון הישנה, ירושלים","type":"shop=chemist",
     "lat":31.76,"lon":35.21,"phone":"02-5555555","hours":"Su-Th 08:00-22:00"}
  ]
}
```

- `line_context` מופיע בחיפוש "קו + כיוון + תחנה" ("71 לגילה סילבר", "71 2186") — באיזה קו וכיוון התחנה נמצאה.
- `kind` של מקום: `place` (נקודת-עניין / יישוב / שכונה), `street`, `address` (כתובת-בית). `phone` / `hours` — רק כשידוע.

### `resolve` — טקסט → מקום

```json
{"type":"resolve","q":"הנרי מורגנטאו 39"}
```

```json
{"places":[{"kind":"address","name":"מורגנטאו הנרי 39, ירושלים","lat":31.74,"lon":35.21,"exact":true}]}
```

רק התאמות טובות: `exact` = השם זהה לטקסט (או כתובת-בית במספר שנשאל, או קוד-תחנה); אחרת השם מתחיל בטקסט. `kind` כמו
ב-`search`, ובנוסף `stop` (עם `code`).

### `stop` — תחנה וזמני-היציאה הקרובים

```json
{"type":"stop","code":"2186","departures":3,"time":"08:00","date":"20261210"}
```

`departures` — לכל כיוון, 1–10 (ברירת-מחדל 3). `time` / `date` — רשות.

```json
{
  "code":"2186","name":"סילבר/מורגנטאו","address":"…","lat":31.74,"lon":35.21,
  "dial":{"uri":"tel:033090300,12186%23*%23","number":"033090300,12186#*#"},
  "lines":[
    {"line":"71","agency_id":"16","agency":"סופרבוס","ref":"17071",
     "directions":[
       {"headsign":"גילה","variant_id":2258,"variant_ids":[2258],
        "departures":[{"time":"08:04","in_minutes":4},{"time":"08:19","in_minutes":19}]}
     ]}
  ]
}
```

- הזמנים מהלוח המתוכנן (אין במובידוס זמן-אמת). כשאין עוד יציאות היום — היציאות של מחר מופיעות בהמשך הרשימה.
- כמה כיוונים של קו באותו שם (בימים או בשעות שונים) הם כיוון אחד: `departures` — הזמנים של כולם, `variant_ids` — כולם, `variant_id` — הכיוון שהיציאה הקרובה שלו (לשאילתות `line_stops` / `schedule`).
- `dial` — מה שמובידוס הייתה מחייגת לתחנה (מוקד הקווים); `uri` מוכן ל-`ACTION_DIAL`. בתחנת רכבת ישראל אין חיוג — `null`.

### `line` — קו וכיווניו

```json
{"type":"line","line":"71","agency_id":"16"}
```

או `{"type":"line","ref":"17071"}`. בלי `agency_id` — כל הקווים בשם הזה (בכל החברות).

```json
{"routes":[{"line":"71","agency_id":"16","agency":"סופרבוס","ref":"17071",
            "directions":[{"headsign":"גילה","variant_id":2258},{"headsign":"רמות","variant_id":2259}]}]}
```

### `line_stops` — תחנות של כיוון

```json
{"type":"line_stops","variant_id":2258}
```

```json
{"variant_id":2258,"line":"71","agency":"סופרבוס","headsign":"גילה","ref":"17071",
 "stops":[{"seq":0,"code":"3519","name":"…","lat":31.8,"lon":35.2,"offset_minutes":0}, …]}
```

`offset_minutes` — כמה דקות אחרי היציאה מתחנת-המוצא הנסיעה מגיעה לתחנה.

### `schedule` — לוח-זמנים של כיוון ליום

```json
{"type":"schedule","variant_id":2258,"stop_code":"2186","date":"20261210"}
```

בלי `stop_code` — היציאות מתחנת-המוצא; עם — השעות בתחנה הזו.

```json
{"variant_id":2258,"line":"71","agency":"סופרבוס","headsign":"גילה","ref":"17071",
 "date":"20261210","stop_code":"2186","times":["05:42","06:02", …]}
```

### `nearby` — תחנות קרובות

```json
{"type":"nearby","lat":31.7767,"lon":35.2345,"limit":10}
```

```json
{"stops":[{"code":"…","name":"…","address":"…","lat":31.77,"lon":35.23,"distance_m":120,"lines":["1","3","5"]}]}
```

`distance_m` — מרחק אווירי.

### `route` — מסלול

```json
{"type":"route","from":"הנרי מורגנטאו 39","to":{"stop":"3523"},"time":"08:30","arrive_by":false,"limit":5}
```

`from` / `to` — מקום, באחת הצורות:

| צורה | דוגמה |
|---|---|
| טקסט (מחפשים במסד, כמו `resolve`) | `"בית ישראל"` או `{"text":"בית ישראל"}` |
| תחנה | `{"stop":"2186"}` |
| נקודה | `{"lat":31.77,"lon":35.21,"name":"הבית"}` |

`arrive_by: true` — `time` היא שעת ההגעה הרצויה. ההגדרות של המשתמש (הליכה מרבית, מספר החלפות, העדפת רכבת) חלות.

```json
{
  "from":{"name":"מורגנטאו הנרי 39, ירושלים","lat":31.74,"lon":35.21},
  "to":{"name":"…","lat":31.79,"lon":35.21,"code":"3523"},
  "date":"20261210",
  "journeys":[
    {"departure":"08:31","arrival":"09:02","duration_minutes":31,"transfers":0,"walk_minutes":6,"recommended":true,
     "legs":[
       {"type":"walk","from":{"name":"מורגנטאו הנרי 39, ירושלים","lat":31.74,"lon":35.21},
        "to":{"code":"2186","name":"סילבר/מורגנטאו"},"departure":"08:31","arrival":"08:35","minutes":4,"meters":290},
       {"type":"ride","line":"71","agency":"סופרבוס","headsign":"רמות","variant_id":2259,
        "from":{"code":"2186","name":"סילבר/מורגנטאו"},"to":{"code":"3523","name":"…"},
        "departure":"08:37","arrival":"09:02"}
     ]}
  ]
}
```

המסלולים המומלצים (`recommended`) ראשונים — כמו בראש מסך התוצאות — ואחריהם השאר לפי שעת ההגעה.

### `dial` — מספר-החיוג לתחנה

```json
{"type":"dial","code":"2186","line":"71"}
```

```json
{"code":"2186","name":"סילבר/מורגנטאו","uri":"tel:033090300,12186%2371%23","number":"033090300,12186#71#"}
```

`line` — רשות (בלי — כל הקווים בתחנה); כמה קווים — מופרדים ב-`*` (`"71*74"`). תחנת רכבת — `uri` ו-`number` הם `null`.

---

## 2. פתיחת מסכים (`moovidos://`)

`Intent(ACTION_VIEW, Uri.parse("moovidos://…"))` — פותח את המסך במובידוס. אין צורך באישור (רק פותח מסך, לא מחזיר מידע);
אם מובידוס עוד לא הופעלה במכשיר — נפתח מסך ההפעלה.

| קישור | המסך |
|---|---|
| `moovidos://stop/2186` | התחנה |
| `moovidos://line/71?agency_id=16` | הכיוונים של הקו (בלי `agency_id` ויש כמה — החיפוש עם המספר) |
| `moovidos://line?ref=17071` | הכיוונים של הקו |
| `moovidos://line_stops?variant_id=2258&stop=2186` | תחנות הכיוון, התחנה מודגשת |
| `moovidos://route?to=…` | תכנון מסלול מהמיקום הנוכחי |
| `moovidos://route?from=…&to=…&time=08:30&date=20261210&arrive_by=1` | תכנון מסלול |
| `moovidos://search?q=71 לגילה` | החיפוש עם הטקסט |
| `moovidos://nearby?lat=31.77&lon=35.21&name=הבית` | התחנות הקרובות לנקודה |

מקום ב-`route` (`from` / `to`): `stop:2186`, `31.77,35.21`, או טקסט. ערכים עם רווחים / עברית — מקודדים (URL-encoding).

```bash
adb shell am start -a android.intent.action.VIEW -d "moovidos://stop/2186"
adb shell am start -a android.intent.action.VIEW -d "moovidos://route?to=stop:3523"
```

---

## 3. קישורי ניווט

מובידוס רשומה כאפליקציית-ניווט: כפתור "נווט" באנשי-קשר, ביומן, בוואטסאפ או באתר — יכול להיפתח בה (אנדרואיד מציג בורר
כשיש כמה אפליקציות). הקישורים:

| קישור | מה קורה |
|---|---|
| `google.navigation:q=31.77,35.21` / `google.navigation:q=יפו 97 ירושלים` | מסלול אל היעד מהמיקום הנוכחי |
| `https://www.google.com/maps/dir/?api=1&destination=…&origin=…` | מסלול (בלי `origin` — מהמיקום הנוכחי) |
| `https://www.google.com/maps/dir/<מוצא>/<יעד>/…` | מסלול |
| `https://maps.google.com/maps?saddr=…&daddr=…` | מסלול |
| `waze://?ll=31.77,35.21&navigate=yes`, `https://waze.com/ul?q=…&navigate=yes` | מסלול; בלי `navigate=yes` — התחנות הקרובות |
| `geo:31.77,35.21`, `geo:0,0?q=31.77,35.21(שם)` | התחנות הקרובות לנקודה |
| `geo:0,0?q=בית ישראל` | המקום מחפשים במסד — התחנות הקרובות אליו |

יעד שהוא טקסט מחפשים במסד (כמו `resolve`); לא נמצא — הודעה, ושדה-החיפוש נפתח עם הטקסט. (שמות באנגלית בדרך-כלל לא יימצאו —
הכתובות במסד בעברית; קישור עם קואורדינטות עובד תמיד.)

---

## 4. למפתחים של מובידוס

| | |
|---|---|
| הפעילות | `app/.../api/ApiActivity.kt` (שקופה; אישור, מכסה, פתיחת המסד, תשובה) |
| השאילתות | `app/.../api/ApiQueries.kt` |
| אישור ומכסה | `app/.../api/ApiConsent.kt` (קובץ-הגדרות `api_consent`; ביטול — `SettingsDialog.setupApiApps`) |
| `moovidos://` | `core/.../data/ApiLinks.kt` → `MainActivity.handleApiOpen` |
| קישורי-ניווט | `core/.../data/NavLinks.kt` → `MainActivity.handleNavRequest` |
| טקסט → מקום | `app/.../utils/PlaceResolver.kt` (גם המסלול בשפה חופשית בשדה-החיפוש) |

שאילתה חדשה = ענף ב-`ApiQueries.run` + סעיף כאן, עם מגבלת-גודל. **אסור** להוסיף שאילתה שמחזירה טבלה שלמה (כל התחנות, כל
הלוחות) — המכסה והגבלות-הגודל הן מה שמונע העתקה של המסד דרך הממשק. המסד נפתח רק עם אסימון-האבטחה התקף
(`AdvancedTrialManager.getSecurityToken`) — אל תעקוף את `ApiActivity.ensureDatabase`.
