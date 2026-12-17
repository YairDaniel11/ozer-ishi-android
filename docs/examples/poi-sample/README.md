# אפליקציית דוגמה: נקודות עניין

דוגמה קטנה לאפליקציה שעונה לעוזר אישי לפי `docs/assistant-app-integration.md`.
כל העסקים, הכתובות והטלפונים כאן מומצאים.

| קובץ | מה יש בו |
|---|---|
| `src/main/java/com/example/poi/PoiSearch.java` | המאגר, ניתוח "מה + איפה", ותשובות `search`, `item`, `vocab`. בלי אנדרואיד, רק `org.json`. |
| `src/main/java/com/example/poi/OzerProvider.java` | ה-Provider: מקבל `call()` מהעוזר ומחזיר `Bundle` עם `ok`, `api`, `json`. |
| `src/main/java/com/example/poi/PlaceActivity.java` | כרטיס העסק, נפתח עם `il.ozerishi.action.OPEN_ITEM` ו-`id`. |
| `AndroidManifest.xml` | מה להוסיף למניפסט. |

## לנסות בלי העוזר

אחרי התקנה של אפליקציה שבנויה מהקבצים האלה:

```
adb shell content call --uri content://com.example.poi.ozer --method info
adb shell content call --uri content://com.example.poi.ozer --method search --arg "פיצה ברחוב חזון איש בבני ברק"
adb shell am start -a il.ozerishi.action.OPEN_ITEM -p com.example.poi --es id biz/1
```

## עם העוזר

1. מתקינים את שתי האפליקציות.
2. בעוזר: אומרים "איפה יש פיצה ברחוב חזון איש בבני ברק". בפעם הראשונה העוזר שואל אם לאפשר לו לחפש באפליקציה.
3. העוזר מציג רשימה. בוחרים מקום (בלחיצה או "השני"), ואז "פתח בנקודות עניין" פותח את כרטיס העסק.
4. אפשר גם לבקש לפי שם: "חפש בנקודות עניין מאפיה".

בהגדרות של העוזר, בקטע "אפליקציות שעונות לעוזר", אפשר להפעיל ולכבות כל אפליקציה ולאשר לה מיקום.
