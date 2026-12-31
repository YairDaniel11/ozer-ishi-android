# LINK: החיבור בין מנהל הקבצים לעוזר

הצד הזה: אפליקציית **מנהל הקבצים**, `il.ozerishi.files`. api = 1.
העוזר שולח בקשה, מקבל תשובה מוכנה להקראה, ואם רוצים פותח כאן את המסך שמראה אותה.

## אבטחה
- שני הצדדים מוגנים ב-`il.ozerishi.permission.LINK` (signature): רק אפליקציה שחתומה באותו מפתח. מנהל הקבצים בודק את ההרשאה גם בתוך `call()`.
- כל השיטות לקריאה בלבד. אין מחיקה, העברה או שינוי דרך `call`.
- מחיקה: רק `open=delete` (למטה), שפותח שאלה על המסך כאן. בלי אישור של המשתמש במסך לא נמחק כלום.

## העוזר צריך במניפסט
```xml
<uses-permission android:name="il.ozerishi.permission.LINK" />
<queries><package android:name="il.ozerishi.files" /></queries>
```

## קריאה
```java
Bundle b = getContentResolver().call(Uri.parse("content://il.ozerishi.files.link"), method, arg, extras);
```
לא מהתהליכון הראשי. חריגה או `null`: האפליקציה לא מותקנת או ישנה.

בכל תשובה:

| שדה | סוג | מה |
|---|---|---|
| `ok` | boolean | הצליח |
| `api` | int | 1 |
| `error` | String | כשלא הצליח: משפט בעברית להקראה, או `unsupported` כשהגרסה לא מכירה את הבקשה |
| `wait` | boolean | התוצאה עוד לא מוכנה (הספירה הראשונה רצה). `error` אומר את זה בעברית, ואפשר לשאול שוב אחרי דקה |
| `say` | String | משפט מוכן להקראה |
| `json` | String | הנתונים |
| `open`, `open_text`, `open_path` | String | איך לפתוח את המסך שמראה את התשובה: הערכים של `open`, `text`, `path` למטה |

## מה הגרסה יודעת: `info`
`version`, `summary` (שורה להגדרות), `granted` (אושרה גישה לקבצים), ו-**`abilities`** (String[]).
לפני שמציעים פקודה בודקים שהשם שלה ב-`abilities`. יכולת חדשה מצטרפת לרשימה בלי ש-`api` משתנה. שמות לא מוכרים: להתעלם.

היום: `space`, `kind`, `folder`, `folders`, `big`, `open`, `delete`.
`photos` (מהטיוטה השנייה) מופיעה ב-`abilities` רק כשהמשתמש הוסיף את הזיהוי וכבר נבדקו תמונות. בלי זה מנהל הקבצים עונה ב-`error` במשפט שמסביר איך מפעילים.

## השיטות

**`space`**: "מה תופס לי מקום?"
`json`: `{"storages":[{"name","path","card","total","free","when","trash","rest","kinds":[{"kind","title","bytes","size","files"}]}]}`
`rest`: אפליקציות ומערכת. `when`: מתי נספר. `size`: טקסט מוכן ("1.9 ג'יגה").
`say`: "תפוס 11.2 ג'יגה ופנוי 2.1 ג'יגה. הכי הרבה מקום: סרטונים 4.3 ג'יגה, אפליקציות ומערכת 3.1 ג'יגה, תמונות 1.9 ג'יגה."

**`kind`**, `arg` או extra `kind`: "כמה מקום תופסים הסרטונים?"
אחד מ: `IMAGE` `VIDEO` `AUDIO` `DOC` `APK` `ARCHIVE` `OTHER`. `json`: `{"kind","title","bytes","size","files"}`

**`folder`**, `arg` או extra `name`: "כמה תופסת התיקייה הורדות?"
לפי השם באחסון (`Download`) או בעברית: הורדות, מצלמה, תמונות, מוזיקה, סרטונים, מסמכים. כשיש כמה, הגדולה. `json`: `{"name","path","place","bytes","size","files"}`

**`folders`**, extra `count` (int, ברירת מחדל 5, עד 50): התיקיות הראשיות לפי גודל. `json`: `{"folders":[{"name","path","bytes","size"}]}`

**`photos`**, `arg` או extra `text`: שם של אדם שקיבל שם, חפץ, או שניהם: `משה`, `חתול`, `משה עם כלב`. `json`: `{"count","files":[נתיבים, עד 50]}`. `say`: "מצאתי 9 תמונות של משה." `open` הוא `photos` ו-`open_text` הוא הטקסט, ואז נפתחות התמונות עצמן.

**`big`**, extra `count` (כנ"ל): קבצים מעל 10 מגה, הגדול קודם. `json`: `{"files":[{"name","path","place","bytes","size","time"}]}`

`space`, `kind`, `folder` ו-`folders` עונים מהספירה השמורה, מיד, ומתחילים ספירה חדשה ברקע. `big` עובר על האחסון, ובטלפון מלא יכול לקחת כמה שניות.

## פתיחת מסך
```java
Intent i = new Intent("il.ozerishi.files.action.OPEN").setPackage("il.ozerishi.files")
        .putExtra("open", "space").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
```

| `open` | מה נפתח | עוד |
|---|---|---|
| `space` | מקום בדיסק | |
| `folders` | תיקיות לפי גודל | |
| `big`, `old`, `twins` | גדולים, ישנים, כפולים | |
| `kind` | כל הקבצים מסוג אחד | `text`: `VIDEO` וכו' |
| `folder` | תיקייה, או התיקייה של קובץ כשהוא במיקוד | `path` |
| `search` | חיפוש, כולל בתוך מסמכים | `text` |
| `people` | תמונות לפי אנשים | |
| `photos` | תמונות. עם `text`: רק של האדם או החפץ | |
| `recent`, `favorites`, `trash`, `apps`, `settings` | המסך הזה | |
| `delete` | הקבצים מסומנים, והשאלה "להעביר לסל?" על המסך. רק אחרי אישור הם עוברים לסל (30 יום) | `paths`: String[] |

## סל המחזור
משותף: `.ozer-trash` בכל אחסון, דרך המנוע (`Trash`). מה שהעוזר מוחק בעצמו מופיע גם כאן, ולהפך.
