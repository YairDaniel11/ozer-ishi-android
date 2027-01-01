package il.ozerishi;

import android.content.Context;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** סיכום יומי, דף יומי, תאריכים, כינויים, חירום, עזרה, מצב רשימה והכתבה. */
abstract class AssistantTools extends AssistantPhone {

    AssistantTools(Context c) {
        super(c);
    }


    // ---------- מצב רשימה ----------

    /** האם להקשיב שוב לבד אחרי תשובה (שאלת אישור, או מצב רשימה). */
    boolean wantsListen() {
        return hasPending() || listItems != null;
    }

    boolean inList() {
        return listItems != null;
    }

    boolean inDict() {
        return listItems != null && dictMode;
    }

    Reply listStart(boolean shopping, String title, boolean dict) {
        listItems = new ArrayList<>();
        dictMode = dict;
        listShop = shopping;
        dictFile = null;
        listAt = System.currentTimeMillis();
        if (dict) {
            listTitle = null;
            Reply r = new Reply("דבר, ואני כותב. אפשר לומר \"פסיק\", \"נקודה\", \"סימן שאלה\", \"רד שורה\".\n"
                    + "\"מחק מילה\" - מוחק את המילה האחרונה, \"מחק את האחרון\" - את הקטע האחרון. \"עצור הכתבה\" - שומר לקובץ. \"בטל הכתבה\" - בלי לשמור.");
            r.title = "הכתבה";
            r.speech = "מצב הכתבה. דבר.";
            r.act(Action.Kind.ASK, "עצור ושמור", "עצור הכתבה");
            r.act(Action.Kind.ASK, "בטל הכתבה", "בטל הכתבה");
            return r;
        }
        listTitle = title == null || title.trim().length() == 0 ? null : title.trim();
        Reply r = new Reply("כל משפט שתגיד ייכנס כשורה נפרדת.\n"
                + "\"מחק את האחרון\" - מוחק שורה. \"סיים\" - שומר" + (shopping ? " ברשימת הקניות" : " כפתק") + ". \"בטל רשימה\" - בלי לשמור.");
        r.title = listCardTitle();
        r.speech = "מצב רשימה. אמור את הפריט הראשון.";
        r.act(Action.Kind.ASK, "סיים ושמור", "סיים");
        r.act(Action.Kind.ASK, "בטל רשימה", "בטל רשימה");
        return r;
    }

    /** מה שנכתב עד עכשיו ברשימה/בהכתבה, להקראה ("הקרא לי", כפתור "הקרא" בכרטיס). "" אם ריק. */
    String listReadout() {
        List<String> items = listItems;
        if (items == null || items.isEmpty()) return "";
        if (dictMode) return dictText(items).trim();
        return android.text.TextUtils.join(", ", items);
    }

    static final String READ_BACK = "^(הקרא|תקרא|תקריא|הקריא|קרא|הקריאי|תקריאי)( לי)?( את)?( מה)?( ש)?( מה שכתבת| מה שכתבתי| מה שרשמת| כתבת| כתבתי| רשמת| ההכתבה| הרשימה| הכל| הכול| עד עכשיו)?$";

    Reply readBack() {
        String all = listReadout();
        if (all.length() == 0) return listLine(dictMode ? "(עוד לא נכתב כלום)" : "(הרשימה ריקה)", dictMode ? "עוד לא נכתב כלום" : "הרשימה ריקה");
        Reply r = listLine(dictMode ? "(הקראה של מה שנכתב)" : "עד עכשיו " + listItems.size() + " פריטים.", all);
        return r;
    }

    String listCardTitle() {
        if (dictMode) return "הכתבה";
        return listShop ? "רשימת קניות" : listTitle != null ? "רשימה: " + listTitle : "רשימה";
    }

    Reply listLine(String text, String speech) {
        Reply r = new Reply(text);
        r.title = listCardTitle();
        r.append = true;
        r.tight = true;
        r.speech = speech;
        return r;
    }

    Reply listStep(String raw, String t) {
        List<String> items = listItems;
        if (dictMode) return dictStep(raw, t);
        if (t.matches("^(סיים|סיימתי|תסיים|סיום|זהו|זה הכל|זה הכול|שמור|תשמור|שמור את הרשימה|סוף|סוף רשימה|סיים רשימה"
                + "|נסיים|נסיים את הרשימה|לסיים|סיימנו|סיים את הרשימה|תסיים את הרשימה)$")) {
            return listFinish();
        }
        if (t.matches("^(בטל רשימה|בטל את הרשימה|תבטל את הרשימה|מחק את הרשימה|בטל הכל|בטל הכול|צא בלי לשמור)$")) {
            listItems = null;
            Reply r = new Reply("הרשימה בוטלה ולא נשמרה.");
            r.title = listCardTitle();
            return r;
        }
        if (t.matches("^(מחק|תמחק|בטל|תבטל|הסר|תסיר)( את)?( ה)?(אחרון|שורה האחרונה|פריט האחרון|האחרון|אחרונה)$|^(טעות|מחק)$")) {
            if (items.isEmpty()) return listLine("(הרשימה ריקה)", "הרשימה ריקה");
            String gone = items.remove(items.size() - 1);
            return listLine("✗ נמחק: " + gone, "נמחק");
        }
        if (t.matches(READ_BACK)) return readBack();
        if (t.matches("^(מה ברשימה|תקריא את הרשימה|הקרא את הרשימה|תקריא|כמה פריטים|כמה יש|מה יש ברשימה)$")) {
            if (items.isEmpty()) return listLine("(הרשימה ריקה)", "הרשימה ריקה");
            return listLine("עד עכשיו " + items.size() + " פריטים.", "עד עכשיו: " + android.text.TextUtils.join(", ", items));
        }
        String item = spoken(raw).trim().replaceAll("[.!?,;:]+$", "").replace('\n', ' ').trim();
        if (item.length() == 0) return listLine("(לא נשמע)", "");
        items.add(item);
        // בלי הקראה - כדי שאפשר יהיה להמשיך מיד לפריט הבא
        return listLine(items.size() + ". " + item, "");
    }

    Reply dictStep(String raw, String t) {
        List<String> parts = listItems;
        if (t.matches("^(בטל הכתבה|בטל את ההכתבה|תבטל את ההכתבה|מחק את ההכתבה|צא בלי לשמור)$")) {
            listItems = null;
            dictMode = false;
            dictFile = null;
            Reply r = new Reply("ההכתבה בוטלה ולא נשמרה.");
            r.title = "הכתבה";
            return r;
        }
        if (t.matches("^(מחק|תמחק|בטל|תבטל|הסר|תסיר)( את)?( ה)?(אחרון|קטע האחרון|משפט האחרון|האחרון|אחרונה)$|^(טעות|מחק)$")) {
            if (parts.isEmpty()) return listLine("(עוד לא נכתב כלום)", "");
            String gone = parts.remove(parts.size() - 1);
            return listLine("✗ נמחק: " + gone, "נמחק");
        }
        // "הקרא לי" בתוך הכתבה: מקריאים את מה שנכתב, ולא כותבים את המילים (צילום 8)
        if (t.matches(READ_BACK)) return readBack();
        // "מחק מילה" - המילה האחרונה בלבד
        if (t.matches("^(מחק|תמחק|הסר|תסיר)( את)? (ה)?מילה( האחרונה| אחרונה)?$")) {
            if (parts.isEmpty()) return listLine("(עוד לא נכתב כלום)", "");
            String last = parts.remove(parts.size() - 1).replaceAll("\\s+$", "");
            int cut = Math.max(last.lastIndexOf(' '), last.lastIndexOf('\n'));
            String word = cut < 0 ? last : last.substring(cut + 1);
            String rest = cut < 0 ? "" : last.substring(0, cut);
            if (rest.trim().length() > 0) parts.add(rest);
            return listLine("✗ נמחקה המילה: " + word, "נמחק");
        }
        // "הכתבה" / "הכתבה חדשה" בתוך הכתבה: שומרים את הנוכחית ומתחילים חדשה
        if (t.matches("^(הכתבה חדשה|הכתבה|התחל הכתבה חדשה|מצב הכתבה)$")) {
            Reply saved = dictFinish();
            Reply r = listStart(false, null, true);
            if (saved.title != null && saved.title.startsWith("ההכתבה נשמרה")) r.text = "הקודמת: " + saved.title + ".\n\n" + r.text;
            return r;
        }
        // מילה בודדת לסיום ("עצור", "סיים", "זהו", "צא") - רק כשזה כל מה שנאמר בקטע
        boolean stop = t.matches("^(עצור|תעצור|עצרי|סיים|תסיים|סיימתי|זהו|סטופ|סוף|שמור|תשמור|הפסק|תפסיק|צא|יציאה|תצא"
                + "|צא מהכתבה|צא ממצב הכתבה|יציאה מהכתבה|עצור עצור)$");
        // "עצור הכתבה" - גם בסוף קטע ("... וזהו עצור הכתבה"), גם עם פסיק שהמזהה מוסיף ("עצור, הכתבה"),
        // וגם כשהוא כותב "הקתבה"/"כתבה"/"את ההכתבה"
        Matcher m = Pattern.compile("^(.*?)[\\s,.!?]*(עצור|תעצור|עצרי|סיים|תסיים|סיום|סוף|הפסק|תפסיק|שמור|תשמור)[\\s,.!?]+(את[\\s,.!?]+)?(ה)?(הכתבה|הקתבה|כתבה|הכתבות)[\\s.!?]*$",
                Pattern.DOTALL).matcher(raw.trim());
        if (!stop) stop = m.find();
        else m = null;
        if (stop && m == null) return dictFinish();
        String text = spoken(stop ? m.group(1) : raw);
        Reply r = null;
        if (text.length() > 0) {
            parts.add(text);
            r = listLine(text, "");
            // ממשיכים באותה שורה; אחרי ירידת שורה / סימן - בלי רווח נוסף
            r.sep = parts.size() == 1 ? "\n" : text.matches("(?s)^[,.?!:\\n].*") ? "" : " ";
            if (r.sep.length() > 0 && dictText(parts.subList(0, parts.size() - 1)).endsWith("\n")) r.sep = "";
        }
        if (stop) return dictFinish();
        return r != null ? r : listLine("(לא נשמע)", "");
    }

    Reply dictFinish() {
        List<String> parts = listItems;
        java.io.File target = dictFile; // "המשך הכתבה": שומרים לאותו קובץ
        listItems = null;
        dictMode = false;
        dictFile = null;
        String text = parts == null ? "" : dictText(parts).trim();
        if (text.length() == 0) {
            Reply r = new Reply("לא הוכתב כלום - לא נשמר קובץ.");
            r.title = "הכתבה";
            return r;
        }
        java.io.File f;
        try {
            if (target != null) {
                f = target;
            } else {
                java.io.File dir = dictDir();
                dir.mkdirs();
                String name = "הכתבה " + new java.text.SimpleDateFormat("yyyy-MM-dd HH-mm", java.util.Locale.ROOT).format(new java.util.Date());
                f = new java.io.File(dir, name + ".txt");
                for (int i = 2; f.exists(); i++) f = new java.io.File(dir, name + " (" + i + ").txt");
            }
            Files.writeUtf8(f, text + "\n", false);
        } catch (Throwable e) {
            return fail("השמירה נכשלה: " + Files.why(e));
        }
        Files.log("הכתבה נשמרה: " + f.getAbsolutePath());
        int words = text.split("\\s+").length;
        Reply r = new Reply(text);
        r.title = "ההכתבה נשמרה (" + words + " מילים)";
        r.speech = "ההכתבה נשמרה בקובץ.";
        android.content.Intent share = new android.content.Intent(android.content.Intent.ACTION_SEND);
        share.setType("text/plain");
        share.putExtra(android.content.Intent.EXTRA_TEXT, text.length() > 20000 ? text.substring(0, 20000) : text);
        r.act(Action.Kind.INTENT, "שתף / שלח", uri(share));
        r.text = text + "\n\n(נשמר ב: " + f.getAbsolutePath() + ")";
        return r;
    }

    java.io.File dictDir() {
        return new java.io.File(Files.dataDir(ctx), "הכתבות");
    }

    /** "המשך הכתבה": פותח מחדש את ההכתבה האחרונה שנשמרה, וממשיך לכתוב לאותו קובץ. */
    Reply dictContinue() {
        java.io.File[] all = dictDir().listFiles();
        java.io.File last = null;
        if (all != null) {
            for (java.io.File f : all) {
                if (f.getName().endsWith(".txt") && (last == null || f.lastModified() > last.lastModified())) last = f;
            }
        }
        if (last == null) return listStart(false, null, true);
        String old;
        try {
            old = Files.readUtf8(last).replaceAll("\\s+$", "");
        } catch (java.io.IOException e) {
            return fail("לא הצלחתי לפתוח את ההכתבה הקודמת: " + Files.why(e));
        }
        Reply r = listStart(false, null, true);
        dictFile = last;
        if (old.length() > 0) listItems.add(old);
        String tail = old.length() > 300 ? "..." + old.substring(old.length() - 300) : old;
        r.title = "המשך הכתבה";
        r.text = "ממשיך את: " + last.getName().replaceAll("\\.txt$", "") + "\n" + tail + "\n\n" + r.text;
        r.speech = "ממשיך את ההכתבה הקודמת. דבר.";
        return r;
    }

    Reply listFinish() {
        List<String> items = listItems;
        listItems = null;
        if (items == null || items.isEmpty()) {
            Reply r = new Reply("הרשימה ריקה - לא נשמר כלום.");
            r.title = listCardTitle();
            return r;
        }
        try {
            if (listShop) {
                List<String> all = new ArrayList<>();
                for (String s : items) all.addAll(ShoppingList.split(s));
                shop.add(all);
            } else {
                notes.add((listTitle != null ? listTitle + ": " : "רשימה: ") + android.text.TextUtils.join(", ", items));
            }
        } catch (Throwable e) {
            return fail("השמירה נכשלה: " + Files.why(e));
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) sb.append(i + 1).append(". ").append(items.get(i)).append('\n');
        Reply r = new Reply(sb.toString().trim());
        r.title = (listShop ? "נוסף לרשימת הקניות" : "נשמר כפתק") + " (" + items.size() + " פריטים)";
        r.speech = "נשמרו " + items.size() + " פריטים" + (listShop ? " ברשימת הקניות." : " בפתק.");
        if (!listShop) r.act(Action.Kind.ASK, "הפתקים שלי", "הפתקים שלי");
        return r;
    }

    /** "מי אתה", "מה היכולות שלך", "איך אתה יכול לעזור" - היכרות קצרה עם דוגמאות. */
    Reply intro() {
        Reply r = new Reply("אני עוזר קולי בעברית, ואני עובד בלי אינטרנט. מדברים אליי או מקלידים, ואני עונה על המסך ובקול.\n\n"
                + "כמה דברים שאני יודע לעשות:\n"
                + "• זמנים ולוח: \"מתי השקיעה\", \"מה פרשת השבוע\", \"מתי חנוכה\"\n"
                + "• לימוד יומי: \"בוקר טוב\" לסיכום היום, \"מה הדף היומי\", \"מה הרמב\"ם היומי\"\n"
                + "• שיחות והודעות: \"תתקשר לאבא\", \"שלח הודעה למשה שאני מאחר\", \"מי התקשר\"\n"
                + "• תזכורות ושעון: \"תזכיר לי בעוד רבע שעה לכבות את הגז\", \"תעיר אותי בשש וחצי\"\n"
                + "• פתקים ורשימות: \"רשום פתק לקנות חלב\", \"רשימה חדשה\", \"הכתבה\" לטקסט ארוך\n"
                + "• ידע: \"מי היה הרמב\"ם\", \"מה בירת צרפת\", \"מה פירוש המילה...\" (מקובצי ZIM שבטלפון)\n"
                + "• ניווט: \"נווט לחיפה\", \"חפש במפה בית כנסת\" (בוייז, OsmAnd ועוד - לפי הבחירה בהגדרות)\n"
                + "• הטלפון: \"כמה סוללה\", \"מצב שקט\", \"צלם תמונה\", \"מה המניין הקרוב\"\n\n"
                + "לרשימה המלאה אפשר לומר \"עזרה\". הסבר מפורט נמצא בהגדרות, תחת \"הסבר\".");
        r.title = "נעים להכיר - עוזר אישי";
        r.speech = "אני עוזר קולי בעברית, ואני עובד בלי אינטרנט. אני יכול לומר זמני היום ופרשת השבוע, "
                + "לתת סיכום יומי עם הדף היומי והרמב\"ם, להתקשר ולשלוח הודעות, לקבוע תזכורות ושעון מעורר, "
                + "לרשום פתקים ורשימות, להכתיב טקסט ארוך, לחפש ערכים באנציקלופדיה, ולשלוט בטלפון. "
                + "לרשימה המלאה אמור עזרה.";
        r.act(Action.Kind.ASK, "כל היכולות", "עזרה");
        r.act(Action.Kind.ASK, "סיכום יומי", "בוקר טוב");
        return r;
    }

    Reply help() {
        Reply r = new Reply("אפשר לדבר או להקליד. דוגמאות:\n"
                + "• שעה ותאריך: \"מה השעה\", \"מה התאריך העברי\", \"מה פרשת השבוע\"\n"
                + "• זמני היום: \"מתי השקיעה\", \"סוף זמן קריאת שמע\", \"זמני היום\", \"מתי הדלקת נרות\", \"מתי יוצאת שבת\"\n"
                + "• חגים: \"מתי חנוכה\", \"כמה ימים לפסח\", \"ספירת העומר\", \"מתי ראש חודש\"\n"
                + "• אנשי קשר: \"מה המספר של משה\", \"תתקשר למשה\", \"שלח הודעה למשה שאני מאחר\"\n"
                + "• שעון: \"תעיר אותי בשש וחצי\", \"תעיר אותי חצי שעה לפני הנץ\", \"מתי השעון הבא\", \"טיימר לרבע שעה\", \"כמה נשאר בטיימר\", \"בטל טיימר\"\n"
                + "• תזכורות: \"תזכיר לי בעוד רבע שעה...\", \"תזכיר לי מחר בשמונה בבוקר...\"\n"
                + "• פתקים: \"רשום פתק...\", \"מה רשמתי\", \"מה רשמתי על החשמלאי\", \"קרא את הפתק האחרון\", \"הוסף לפתק האחרון...\", \"מחק את הפתק האחרון\"\n"
                + "• ימי זיכרון והולדת: \"תוסיף יום זיכרון לאבא בי' שבט\", \"יום הולדת ליוסי בכ\"ה כסלו\", \"מתי ימי ההולדת הקרובים\"\n"
                + "• אפליקציות נלוות (שעון, פנקס, לוח, מקליט - בהגדרות): \"מה השעונים המעוררים\", \"אל תעיר אותי מחר\", \"בטל את השעון של שש\", \"הקלט פגישה\"\n"
                + "• לוח שנה: \"מה יש לי היום\", \"מה יש לי מחר\"\n"
                + "• אנציקלופדיה: \"מי היה הרמב\"ם\", \"מה זה פוטוסינתזה\" ואז \"המשך\", ושאלות כמו \"מה בירת צרפת\"\n"
                + "• ניווט: \"נווט לחיפה\", \"קח אותי לכותל ברגל\", \"תנווט הביתה\", \"חפש במפה בית כנסת\"\n"
                + "• מחשבון: \"כמה זה 7 כפול 8\", \"15 אחוז מ-240\"\n"
                + "• רשימה ארוכה: \"רשימה חדשה\" - כל משפט נכנס כשורה, \"סיים\" שומר כפתק\n"
                + "• טקסט ארוך: \"הכתבה\" - כותב כל מה שאומרים (\"פסיק\", \"נקודה\", \"רד שורה\"), \"עצור הכתבה\" שומר לקובץ, \"המשך הכתבה\" ממשיך את האחרונה\n"
                + "• טלפון: \"כמה סוללה\", \"הדלק פנס\", \"מצב שקט\", \"הגבר את הקול\", \"הדלק WiFi\", \"כמה מקום פנוי\", \"פתח את הרדיו\"\n"
                + "• שיחות והודעות: \"מי התקשר\", \"שיחות שלא נענו\", \"תחזור אליו\", \"יש לי הודעות חדשות\", \"מה כתב לי משה\", \"תענה לו ש...\"\n"
                + "• יומן ואנשי קשר: \"תוסיף ליומן חתונה ביום שלישי בשמונה\", \"שמור את המספר 0501234567 בשם יוסי\"\n"
                + "• מצלמה והקלטה: \"צלם תמונה\", \"צלם סלפי\", \"צלם בעוד 5 שניות\", \"תקליט\", \"השמע את ההקלטה האחרונה\"\n"
                + "• מפות וניווט (OsmAnd, Organic Maps, ויז): \"נווט לרחוב הרצל 5 בני ברק\", \"תראה במפה את הכותל\", \"נווט לחיפה בויז\"\n"
                + "• קבצים בטלפון ובכרטיס: \"חפש קובץ חוזה שכירות\", \"הצג את תיקיית ההורדות\", \"תמונות מאתמול\", \"באיזה מסמך כתוב...\", \"העתק את הקובץ חוזה לכרטיס\", \"מחק את הקובץ השני\"\n"
                + "• ספרי אוצריא (מהטלפון או מהכרטיס): \"קרא ברכות דף ב עמוד א\", \"פתח באוצריא תהלים כג\", \"חפש בספרים שמע ישראל\", \"רשימת הספרים\", \"איך מחפשים בספרים\"\n"
                + "• עוד: \"איפה אני\", \"תהילים יומי\", \"כמה בגימטריה שלום\", \"מה פירוש המילה...\", \"הפעל סטופר\", \"מה העתקתי\", \"העתק את התשובה\", \"היסטוריה\", \"חפש בהיסטוריה...\", \"חזור על זה\", \"הפעל מצב לילה\"\n"
                + "• סיכום יומי: \"בוקר טוב\" - תאריך, פרשה, חגים קרובים, זמנים, יומן וסוללה\n"
                + "• דף יומי: \"מה הדף היומי\", \"מה הדף היומי מחר\"; דרשו: \"מה העמוד היומי\", \"מה הדף היומי בהלכה\"\n"
                + "• תאריכים: \"מתי כ\"ג אדר השנה\", \"מתי י' שבט הבא\", \"מה התאריך העברי של 5 במרץ\", \"כמה ימים עד 12.3.2027\"\n"
                + "• תזכורות לפי זמני היום: \"תזכיר לי עשר דקות לפני השקיעה להתפלל מנחה\", \"...בצאת הכוכבים\", \"...לפני הדלקת נרות\"\n"
                + "• תזכורות חוזרות: \"תזכיר לי כל יום בשמונה לקחת כדור\", \"כל ערב שבת לפני הדלקת נרות להפריש חלה\"; \"מחק תזכורת 2\"\n"
                + "• מספרים במילים: \"חייג אפס חמש אפס...\", \"תתקשר ל-0501234567\"\n"
                + "• כינויים: \"תשמור את רחל כהן בתור אמא\" ואז \"תתקשר לאמא\" (גם בהגדרות)\n"
                + "• המרת יחידות: \"כמה זה 5 מייל בקילומטרים\", \"30 מעלות פרנהייט בצלזיוס\", \"כמה מיליליטר בכוס\"\n"
                + "• פקודות שלי: שם שבוחרים לאפליקציה, לקיצור דרך, למסך, למאקרו של מאקרו דרואיד או לבקשה (בהגדרות), "
                + "או \"כשאני אומר רדיו תפתח את אפליקציית הרדיו\"; \"הפקודות שלי\", \"הוסף שם לפקודה רדיו\", \"הפעל מאקרו לילה\"\n"
                + "• תיקוני שמיעה: \"כשאתה שומע מרחק התכוונתי למחק\", \"תיקוני שמיעה\" (גם בהגדרות)\n"
                // efrul-port: learned
                + "• כשלא הבנתי ובחרת אחת ההצעות, בפעם הבאה אני מבצע אותה ישר: \"מה למדת\", \"שכח מה שלמדת\"\n"
                // efrul-port: rules
                + "• כללים: \"כשהטלפון מתחיל להיטען, אחרי חצי שעה תזכיר לי לנתק\", \"כשאבא מתקשר תגיד מי מתקשר\", "
                + "\"כשמגיעה הודעה מוואטסאפ תקריא אותה\"; \"הכללים שלי\", \"מחק את הכלל 2\"\n"
                + "• חירום: \"חירום\" - הודעה עם המיקום לאיש הקשר שבהגדרות (רק באישור), וחיוג למד\"א, משטרה וכבאות");
        r.title = "מה אפשר לבקש";
        r.speech = "אפשר לשאול על השעה, התאריך, פרשת השבוע, זמני היום והחגים. להתקשר ולשלוח הודעות, "
                + "לקבוע שעון מעורר, טיימר ותזכורות, לרשום פתקים, לחשב, לשאול מי היה או מה זה, "
                + "ולשלוט בפנס, בצלצול ובעוצמה. לשאול מי התקשר, לקרוא הודעות, לצלם, להקליט, "
                + "לשאול איפה אני, ותהילים יומי. אחרי תשובה מהאנציקלופדיה אפשר לומר המשך. "
                + "אפשר גם לומר בוקר טוב לסיכום יומי, לשאול מה הדף היומי, להמיר תאריכים ויחידות, "
                + "לקבוע תזכורות לפי זמני היום או תזכורות חוזרות, ובמצב חירום לומר חירום. "
                + "ואפשר להגדיר פקודות משלך: שם שמפעיל אפליקציה, קיצור דרך או מאקרו.";
        return r;
    }

    // ---------- סיכום יומי, דף יומי, תאריכים, יחידות, כינויים ----------

    Reply moreTools(String t) {
        Matcher m;
        if (t.matches("^(בוקר טוב|בוקר אור|סיכום יומי|סיכום היום|סיכום בוקר|תדריך יומי|תדריך בוקר|מה מחכה לי היום)( לך| עוזר| עוזר אישי)?$")) {
            return daily(t.startsWith("בוקר"));
        }
        // לוחות דרשו - לפני "הדף היומי" ("הדף היומי בהלכה" מכיל את המילים)
        boolean halacha = t.matches(".*(הדף היומי בהלכה|דף היומי בהלכה|דף יומי בהלכה|הלכה יומית|ההלכה היומית|הלכה היומית|משנה ברורה היומי|המשנה ברורה היומית|משנה ברורה יומי).*");
        boolean amud = t.matches(".*(העמוד היומי|עמוד היומי|עמוד יומי).*");
        if (halacha || amud || t.matches(".*(?<![א-ת])(ב|של |ה)?דרשו(?![א-ת]).*")) {
            return dirshu(t.contains("מחר") ? 1 : t.contains("אתמול") ? -1 : 0, amud || !halacha, halacha || !amud);
        }
        if (t.matches(".*(הדף היומי|דף יומי|דף היומי|הדף של היום|איזה דף היום|איזה דף לומדים).*")) {
            return dafYomi(t.contains("מחר") ? 1 : t.contains("אתמול") ? -1 : 0);
        }
        if (t.matches(".*(רמב\"ם|רמבם|הרמב\"ם|הרמבם)( ה)? ?(יומי|היומי|להיום|של היום|של מחר|למחר).*")
                || t.matches(".*(פרק|פרקי|שלושה פרקים|3 פרקים|פרק אחד) (ה)?(רמב\"ם|רמבם).*")) {
            return rambamYomi(t.contains("מחר") ? 1 : t.contains("אתמול") ? -1 : 0);
        }
        Reply d = dates(t);
        if (d != null) return d;
        String[] u = Units.convert(t);
        if (u != null) {
            if (Units.KITCHEN.equals(u[0])) {
                return new Reply("כמה גרם יש בכוס או בכף תלוי במצרך ובאופן המילוי, ואין לי ערך מדויק לזה. "
                        + "אפשר להמיר נפחים, למשל \"כמה מיליליטר בכוס\".");
            }
            Reply r = new Reply(u[0]);
            r.title = "המרה";
            r.speech = u[1];
            r.act(Action.Kind.COPY, "העתק", u[2]);
            return r;
        }
        if (t.matches("^(מה |הצג |תציג |תראה |הראה |תקריא )?(לי )?(את )?(ה)?כינויים( שלי)?$")) return listNicknames();
        if ((m = Pattern.compile("^(מחק|תמחק|בטל|תבטל|הסר|תסיר)( את)? (ה)?כינוי (.+)$").matcher(t)).find()) {
            String nk = m.group(4).trim();
            if (Prefs.nickname(ctx, nk) == null) return fail("אין כינוי \"" + nk + "\".");
            Prefs.setNickname(ctx, nk, null);
            return new Reply("הכינוי \"" + nk + "\" נמחק.");
        }
        return null;
    }

    // ----- גיבוי ושחזור הגדרות -----

    /** "גבה את ההגדרות", "גיבוי הגדרות", "תשמור את ההגדרות". */
    static final String BACKUP_RX = "^(גבה|תגבה|גבי|לגבי|תגבי|לגבות|גיבוי|תעשה גיבוי|עשה גיבוי|תעשה לי גיבוי|שמור|תשמור|שמרי|תשמרי)"
            + "( לי)?( את| של)? (ה)?הגדרות( שלי)?( לקובץ| בקובץ)?$";
    /** "שחזר הגדרות", "תשחזר את ההגדרות מהגיבוי", "שחזור מגיבוי". */
    static final String RESTORE_RX = "^((שחזר|תשחזר|שחזרי|תשחזרי|לשחזר|שחזור|תחזר|תחזור|תחזיר|החזר|להחזיר)( לי)?( את)? (ה)?הגדרות( שלי)?( מ(ה)?קובץ| מ(ה)?גיבוי|[.,]? זו הגדרות)?"
            + "|(שחזר|תשחזר|שחזור) (מ)?(ה)?גיבוי( של)?( ה)?( הגדרות)?)$";

    /** "גיבוי אנשי הקשר", "תגבה את הטלפונים שלי", "שמור את כל אנשי הקשר לקובץ", "ייצא אנשי קשר". */
    static final String CONTACTS_RX = "^(?:(?:אני רוצה|רוצה|אפשר|תוכל|צריך|תעשה לי|תכין לי|תן לי) )?(?:(?:גבה|תגבה|גבי|תגבי|לגבות|גיבוי|(?:תעשה|עשה|תעשי|לעשות)(?: לי)? גיבוי|ייצא|תייצא|יצא|תיצא|לייצא|ייצוא|יצוא)(?: לי)?"
            + "(?: את| של| ל| עבור)?(?: כל)? ?(?:ל)?(?:ה)?(?:אנשי (?:ה)?קשר|טלפונים|מספרים|(?:מספרי|ספר) (?:ה)?טלפונ?(?:ים)?|מספרי (?:ה)?טלפון)(?: שלי| שבטלפון| בטלפון)?(?: (?:ל|ב)קובץ)?"
            + "|(?:שמור|תשמור|תשמרי|שמרי|לשמור)(?: לי)? את (?:כל )?(?:ה)?(?:אנשי (?:ה)?קשר|טלפונים|מספרים)(?: שלי)? (?:ל|ב)קובץ)$";

    /** כך נשמעו "גבה לי" ו"גיבוי" בהכתבה (ניסיון 25.12.2026). הגיבוי רק כותב קובץ, ולכן מבצעים בלי לשאול. */
    private static final String HEARD_BACKUP = "(?:גם|גם בית|גם פה|כי פה|קיפה|יפה|נדבר|גבי|גיבה|גב|מיפוי|ביפוי|קיבוי|כיבוי|ניבוי|עיבוי|דיבוי|ביטוי|ציפוי|זיבוי|גבוי|גבייה|גיבויי)";
    private static final Pattern HEARD_CONTACTS = Pattern.compile("^" + HEARD_BACKUP + "(?: לי| לנו)?(?: את| של| ל)?(?: כל)? ?(?:ל)?(?:ה)?אנשי (?:ה)?קשר(?: שלי)?$");
    /** "אנשי קשר" עם מילה לא ברורה לפניהם. */
    private static final Pattern SOME_CONTACTS = Pattern.compile("^(\\S+(?: \\S+){0,2}?)(?: לי)?(?: את)?(?: כל)? (?:ה)?אנשי (?:ה)?קשר(?: שלי)?$");
    private static final String CLEAR = ".*(?:פתח|הצג|תציג|תרא|הרא|כמה|איפה|היכן|מה |מי |אילו|איזה|מחק|חפש|מצא|סנכר|שתף|שלח|הוסף|תוסיף|ערו|תעדכן|עדכ|העתק|תעתיק|יבא|ייבא|שחזר|רשימ|אפליקצ|הזכיר|תזכיר|נקה|תנקה|מזג|איחוד|אחד|בלי|לא |תסביר|איך|למה|עזרה|הגדר|הקרא|תקרא|קרא).*";

    /** בקשות על אנשי הקשר כולם: גיבוי, גם כשההכתבה שמעה אחרת. null = לא זה. */
    Reply contactsAll(String t) {
        String s = t.replaceAll("[,.?!]+", "").replaceAll("\\s+", " ").trim();
        if (s.matches(CONTACTS_RX) || HEARD_CONTACTS.matcher(s).matches()) return contactsBackup("גיבוי אנשי הקשר");
        Matcher m = SOME_CONTACTS.matcher(s);
        if (!m.matches() || (m.group(1) + " ").matches(CLEAR)) return null;
        Reply r = new Reply("מה לעשות עם אנשי הקשר?");
        r.title = "אנשי הקשר";
        r.choices.add(new Action(Action.Kind.ASK, "גיבוי לקובץ", "גיבוי אנשי הקשר"));
        r.choices.add(new Action(Action.Kind.ASK, "לפתוח אותם", "פתח את אנשי הקשר"));
        return r;
    }

    /** כל אנשי הקשר לקובץ vcf אחד. לשחזור פותחים את הקובץ, ואפליקציית אנשי הקשר מייבאת אותו. */
    private Reply contactsBackup(String t) {
        if (android.os.Build.VERSION.SDK_INT >= 23 && !granted(android.Manifest.permission.READ_CONTACTS)) {
            return needPerm("כדי לגבות את אנשי הקשר צריך הרשאה אליהם.", t, android.Manifest.permission.READ_CONTACTS);
        }
        try {
            int[] n = new int[1];
            final Core core = Core.get(ctx.getApplicationContext());
            java.io.File f;
            try {
                f = ContactsFile.save(ctx, n, new Updater.Progress() { // 800 אנשי קשר: כ-13 שניות במכשיר מקשים
                    @Override public void onProgress(int pct) { core.setStatus("מגבה את אנשי הקשר... " + pct + "%"); }
                });
            } finally {
                core.setStatus("");
            }
            if (f == null) return fail("אין בטלפון אנשי קשר לגיבוי.");
            Reply r = new Reply(n[0] + " אנשי קשר נשמרו בקובץ:\n" + f.getAbsolutePath()
                    + "\n\nלשחזור, גם בטלפון אחר: פותחים את הקובץ, ואפליקציית אנשי הקשר מוסיפה אותם. התמונות לא נשמרות.");
            r.title = "גיבוי אנשי קשר";
            r.speech = "גיביתי " + n[0] + " אנשי קשר לקובץ. המקום שלו על המסך.";
            return r;
        } catch (Throwable e) {
            Files.log("גיבוי אנשי קשר נכשל: " + e);
            return fail("הגיבוי נכשל: " + Files.why(e) + ".");
        }
    }

    /** גיבוי ההגדרות לקובץ, או שאלת אישור לשחזור (השחזור עצמו - רק אחרי "כן"). null = לא הבקשה הזו. */
    Reply settingsBackup(String t) {
        if (t.matches(BACKUP_RX)) {
            try {
                java.io.File f = Backup.save(ctx);
                Reply r = new Reply("ההגדרות נשמרו בקובץ:\n" + f.getAbsolutePath()
                        + "\n\nאפשר לשלוח את הקובץ מההגדרות > שיחה וגיבוי, ולשחזר ממנו בטלפון אחר או אחרי התקנה מחדש.");
                r.title = "גיבוי הגדרות";
                r.speech = "גיביתי את ההגדרות לקובץ " + Backup.FILE + " בתיקיית העוזר.";
                return r;
            } catch (Throwable e) {
                Files.log("גיבוי הגדרות נכשל: " + e);
                return fail("הגיבוי נכשל: לא הצלחתי לכתוב לקובץ " + Backup.file(ctx).getAbsolutePath() + ".");
            }
        }
        // "אלו הגדרות שוחזרו" (יומן 21.12.2026)
        if (t.matches("^(אילו|אלו|איזה|איזו|מה|כמה) (ה)?(הגדרות )?(שוחזרו|שוחזר|שחזרת|יש בגיבוי|נמצאות בגיבוי|בגיבוי)( מהגיבוי)?$")) {
            try {
                Backup.Parsed p = Backup.readFile(ctx);
                Reply r = new Reply("בקובץ הגיבוי: " + p.values.size() + " הגדרות.\n" + Backup.groups(p.values.keySet()));
                r.title = "ההגדרות שבגיבוי";
                r.speech = "בקובץ הגיבוי יש " + p.values.size() + " הגדרות. הפירוט על המסך.";
                return r;
            } catch (Throwable e) {
                return fail("אין קובץ גיבוי של ההגדרות. לגיבוי: \"גבה את ההגדרות\".");
            }
        }
        if (t.matches(RESTORE_RX)) {
            Backup.Parsed p;
            try {
                p = Backup.readFile(ctx);
            } catch (java.io.FileNotFoundException e) {
                return fail("לא מצאתי קובץ גיבוי (" + Backup.file(ctx).getAbsolutePath()
                        + "). אפשר לגבות עכשיו: \"גבה את ההגדרות\", או לבחור קובץ בהגדרות > שיחה וגיבוי.");
            } catch (IllegalArgumentException e) {
                return fail("קובץ הגיבוי לא תקין: " + Files.why(e));
            } catch (Throwable e) {
                Files.log("קריאת קובץ הגיבוי נכשלה: " + e);
                return fail("לא הצלחתי לקרוא את קובץ הגיבוי.");
            }
            if (p.values.isEmpty()) return fail("אין בקובץ הגיבוי הגדרות שאפשר לשחזר.");
            pendingRestore = true;
            Reply r = new Reply(Backup.summary(p) + ".\nההגדרות הנוכחיות יוחלפו בהגדרות שבקובץ. לשחזר?");
            r.title = "שחזור הגדרות";
            r.speech = "לשחזר את ההגדרות מהגיבוי? ההגדרות הנוכחיות יוחלפו. אמור כן או לא.";
            return r.act(Action.Kind.CONFIRM, "כן, לשחזר", null).act(Action.Kind.CANCEL, "לא", null);
        }
        return null;
    }

    @Override
    Reply restoreConfirmed() {
        try {
            Backup.Parsed p = Backup.readFile(ctx);
            int n = Backup.restore(ctx, p);
            Reply r = new Reply("שוחזרו " + n + " הגדרות מהגיבוי."
                    + (p.skipped.isEmpty() ? "" : " " + p.skipped.size() + " רשומות בקובץ לא מתאימות לגרסה הזו - דילגתי עליהן.")
                    + "\n" + Backup.groups(p.values.keySet()));
            r.speech = "שוחזרו " + n + " הגדרות מהגיבוי.";
            r.title = "שחזור הגדרות";
            return r;
        } catch (Throwable e) {
            Files.log("שחזור הגדרות נכשל: " + e);
            return fail("השחזור נכשל: לא הצלחתי לקרוא את קובץ הגיבוי.");
        }
    }

    // ----- סיכום יומי -----

    Reply daily(boolean greet) {
        Calendar now = Calendar.getInstance();
        long today = HebDate.rdOf(now);
        StringBuilder sb = new StringBuilder(), sp = new StringBuilder();
        String day = dayName(now);
        HebDate heb = HebDate.of(now);
        sb.append(day).append(", ").append(gregText(now)).append("\n").append(heb);
        sp.append("היום ").append(day).append(", ").append(heb).append(". ");
        int dow = now.get(Calendar.DAY_OF_WEEK);
        // פרשת השבוע - מיום חמישי עד שבת
        if (dow == Calendar.THURSDAY || dow == Calendar.FRIDAY || dow == Calendar.SATURDAY) {
            String name = Parasha.of(Parasha.nextShabbat(now));
            if (name != null) {
                String what = Parasha.isPortion(name) ? "פרשת " + name : name;
                sb.append("\nשבת: ").append(what);
                sp.append("השבת: ").append(what).append(". ");
            }
        }
        // חגים, צומות וראש חודש בשבוע הקרוב
        List<String> soon = new ArrayList<>();
        for (Holidays.Holiday h : Holidays.ALL) {
            long s = Holidays.next(h, today);
            long left = s - today;
            if (left <= 0) soon.add("היום " + h.name);
            else if (left <= 7) soon.add(h.name + " " + (left == 1 ? "מחר" : "בעוד " + left + " ימים"));
        }
        long[] rc = Holidays.nextRoshChodesh(today);
        if (rc != null) {
            long left = rc[0] - today;
            String month = HebDate.monthName((int) rc[2], (int) rc[3]);
            if (left <= 0) soon.add("היום ראש חודש " + month);
            else if (left <= 7) soon.add("ראש חודש " + month + " " + (left == 1 ? "מחר" : "בעוד " + left + " ימים"));
        }
        for (String s : soon) {
            sb.append("\n").append(s);
            sp.append(s).append(". ");
        }
        int[] daf = DafYomi.of(today);
        if (daf != null) sb.append("\nהדף היומי: ").append(DafYomi.text(daf));
        String[][] ramb = RambamYomi.three(Calendar.getInstance());
        if (ramb != null) sb.append("\nרמב\"ם (3 פרקים): ").append(RambamYomi.joinThree(ramb));
        // זמני היום
        Zmanim.City city = city();
        int[] z = Zmanim.of(now, city);
        if (z != null) {
            sb.append("\n\nזמני היום (").append(city.name).append("):\nהנץ ").append(Zmanim.hm(z[Zmanim.NETZ]))
                    .append(" · סוף זמן ק\"ש: מג\"א ").append(Zmanim.hm(z[Zmanim.SHMA_MGA]))
                    .append(", גר\"א ").append(Zmanim.hm(z[Zmanim.SHMA]))
                    .append(" · שקיעה ").append(Zmanim.hm(z[Zmanim.SHKIA]));
            sp.append("סוף זמן קריאת שמע לפי המגן אברהם ").append(Zmanim.hm(z[Zmanim.SHMA_MGA]))
                    .append(", לפי הגר\"א ").append(Zmanim.hm(z[Zmanim.SHMA])).append(", שקיעה ").append(Zmanim.hm(z[Zmanim.SHKIA])).append(". ");
            if (dow == Calendar.FRIDAY) {
                String candle = Zmanim.hm(z[Zmanim.SHKIA] - Zmanim.candleMinutes(city, Prefs.candles(ctx)));
                sb.append("\nהדלקת נרות: ").append(candle);
                sp.append("הדלקת נרות ").append(candle).append(". ");
            }
        }
        // יומן ותזכורות של היום
        long from = PhoneCalendar.dayStart(0), to = PhoneCalendar.dayStart(1);
        List<String> items = new ArrayList<>();
        if (granted(android.Manifest.permission.READ_CALENDAR)) {
            try {
                List<PhoneCalendar.Event> ev = PhoneCalendar.between(ctx, from, to);
                if (ev != null) for (PhoneCalendar.Event e : ev) items.add(e.time() + ": " + e.title);
            } catch (Throwable ignored) {
            }
        }
        for (Reminders.Item i : Reminders.all(ctx)) {
            if (i.at >= from && i.at < to) {
                items.add("תזכורת " + new SimpleDateFormat("HH:mm", Locale.ROOT).format(new java.util.Date(i.at)) + ": " + i.text);
            }
        }
        if (!items.isEmpty()) {
            sb.append("\n\nהיום ביומן:");
            for (String s : items) sb.append("\n• ").append(s);
            sp.append("ביומן היום: ").append(join(items, ". ")).append(". ");
        } else {
            sb.append("\n\nאין אירועים ביומן להיום.");
        }
        int[] b = Device.battery(ctx);
        if (b != null) {
            sb.append("\nסוללה: ").append(b[0]).append("%").append(b[1] == 1 ? " (בטעינה)" : "");
            if (b[0] <= 30 && b[1] != 1) sp.append("הסוללה ב-").append(b[0]).append(" אחוז. ");
        }
        Reply r = new Reply(sb.toString());
        boolean morning = now.get(Calendar.HOUR_OF_DAY) < 12;
        r.title = greet && morning ? "בוקר טוב" : "סיכום יומי";
        r.speech = (greet && morning ? "בוקר טוב. " : "") + sp;
        return r;
    }

    // ----- דף יומי -----

    // ---------- ספרי אוצריא (seforim.db) ----------

    private static final Pattern BOOKS_WHERE = Pattern.compile(
            "\\s*(באוצריא|בזית|במאגר הספרים|בספרים|בספריה|בספרייה|בספרי הקודש)(?![א-ת])\\s*");
    private static final Pattern READ = Pattern.compile(
            "^(פתח|תפתח|תפתחי|הצג|תציג|תראה|הראה|קרא|תקרא|תקראי|הקרא|תקריא|תקריאי)( לי)?( את)?\\s+(.+)$");
    private static final Pattern SEARCH = Pattern.compile(
            "^(חפש|תחפש|תחפשי|חיפוש|מצא|תמצא)( לי)?\\s+(ב|ב-)?(ספרים|אוצריא|זית|ספריה|ספרייה|ספרי הקודש|ספרי קודש|מאגר הספרים)(?![א-ת])( את| על)?\\s*(.*)$");
    private static final Pattern WHERE_WRITTEN = Pattern.compile(
            "^(איפה|היכן|מאיפה|מה המקור|מה המקור של|מה המקור ל|מקור ל|המקור של)( כתוב| נאמר| מופיע| מובא)?( ש)?\\s+(.+)$");

    /** "קרא ברכות ב א", "פתח באוצריא תהלים כג", "חפש בספרים שמע ישראל", "איפה כתוב ..." */
    Reply seforim(String t, String raw) {
        if (t.matches("^(פתח|תפתח|חלץ|תחלץ|פרוס|תפרוס)( את)? (ה)?(קבצי|קובצי) (ה)?ספרים (ה)?דחוסים$")) return unpackSeforim();
        Reply asked = booksAsk(t);
        if (asked != null) return asked;
        Matcher m = SEARCH.matcher(t);
        if (m.find()) return seforimSearch(m.group(6));
        if ((m = WHERE_WRITTEN.matcher(t)).find() && (m.group(2) != null || m.group(1).contains("מקור"))) {
            // רק כשיש מאגר - אחרת "איפה כתוב..." נשאר לשאר העוזר
            if (!Seforim.available(ctx)) return null;
            return seforimSearch(m.group(4));
        }
        String comment = SeforimApp.commentary(t);
        if (comment != null && (Seforim.available(ctx) || SeforimApp.on(ctx))) t = comment;
        if (!(m = READ.matcher(t)).find()) return null;
        String rest = m.group(4);
        boolean marked = BOOKS_WHERE.matcher(" " + rest + " ").find()
                || rest.matches("^(ה)?(ספר|מסכת|גמרא)(?![א-ת]).*");
        boolean app = SeforimApp.on(ctx), aloud = m.group(1).matches("קרא|תקרא|תקראי|הקרא|תקריא|תקריאי");
        // "הצג" משאיר בשיחה (כפתור "המשך" של כרטיס קטע)
        boolean here = aloud || m.group(1).equals("הצג");
        // בלי מילה מפורשת - רק אם כבר יש מאגר, ורק בשם ספר מדויק
        if (!Seforim.available(ctx)) {
            String where = BOOKS_WHERE.matcher(" " + rest + " ").replaceAll(" ").trim();
            if (app && (marked || SeforimApp.base(where) != null)) {
                Reply r = SeforimApp.find(ctx, where);
                if (r != null || !marked) return r;
            }
            if (!marked) return null;
        }
        if (rest.matches("^(ה)?(פתק|פתקים|הודעה|הודעות|מייל|קובץ|קבצים|מסמך|אפליקציה|אפליקציית|הגדרות|יומן|תזכורות|רשימת)(?![א-ת]).*")) return null;
        // "פתח את הכרזת מתקשר" - שם מדויק של אפליקציה: בלי לפתוח את קובצי הספרים (יומן 22.12.2026: 3.5 שניות)
        if (!marked && appExact(rest)) return null;
        rest = BOOKS_WHERE.matcher(" " + rest + " ").replaceAll(" ").trim();
        // "פתח בספרים שמות יג" כשבטלפון יש רק את המפרשים על שמות
        Reply missing = missingBook(rest, marked);
        if (missing != null) return missing;
        trace("books_search", rest);
        String[] err = new String[1];
        Seforim.Passage p = Seforim.read(ctx, rest, marked, err);
        if (p == null) {
            if (err[0] != null) {
                if (!marked && !err[0].startsWith("לא מצאתי \"")) return null;
                Reply r = fail(err[0]);
                if (err[0].contains("דחוסים")) r.act(Action.Kind.ASK, "פתיחת הקבצים", Seforim.UNPACK);
                else if (err[0].contains("להוריד")) r.act(Action.Kind.INTENT, "הורדת ספרים", uri(DownloadsActivity.intent(ctx, false)));
                return r;
            }
            return marked ? fail("לא מצאתי ספר בשם \"" + rest + "\" במאגר הספרים.") : null;
        }
        return app && !here ? SeforimApp.opened(p.bookId, p.book, p.where, p.from) : passage(p, aloud);
    }

    /** קטע מספר ככרטיס בשיחה: המשך, ופתיחה במסך הספרים (הפרק הקודם והבא). */
    Reply passage(Seforim.Passage p, boolean aloud) {
        String head = p.book + (p.where.length() > 0 ? " · " + p.where : "");
        Reply r = new Reply(p.text.length() > 0 ? p.text : "(אין טקסט בקטע הזה)");
        r.title = head;
        r.speech = aloud && p.text.length() > 0 ? head + ". " + cut(p.text, 3000) : head;
        boolean app = SeforimApp.on(ctx);
        String verb = aloud ? "קרא" : app ? "הצג" : "פתח";
        if (p.next >= 0) r.act(Action.Kind.ASK, "המשך", verb + " בספרים " + p.book + " שורה " + (p.next + 1));
        r.act(Action.Kind.INTENT, app ? "פתיחה בנר לרגלי" : "פתיחה במסך הספרים", uri(app ? SeforimApp.at(p.bookId, p.book, p.from) : BooksActivity.at(ctx, p.bookId, p.from)));
        return r;
    }

    /** רשימת הספרים, הסבר איך מחפשים, וחיפוש ("חפש בספרים ...", "חפש ... בספרים"). null = לא על הספרים. */
    Reply booksAsk(String t) {
        SeforimAsk.Req q = SeforimAsk.parse(t);
        if (q == null) return null;
        if (q.kind == SeforimAsk.Kind.SEARCH) return seforimSearch(q.q);
        return q.kind == SeforimAsk.Kind.HOW ? booksHelp() : booksList(q.q);
    }

    /** כשאין ספרים: ההודעה עם כפתור מתאים (פתיחת הדחוסים / הורדה). */
    private Reply noBooks(String err) {
        Reply r = fail(err);
        if (err.contains("דחוסים")) r.act(Action.Kind.ASK, "פתיחת הקבצים", Seforim.UNPACK);
        else r.act(Action.Kind.INTENT, "הורדת ספרים", uri(DownloadsActivity.intent(ctx, false)));
        return r;
    }

    /** "תציג לי את רשימת הספרים": כמה ספרים יש בכל נושא, והמסך עם הרשימה נפתח. filter - רק ספרים בשם הזה. */
    private Reply booksList(String filter) {
        trace("books_list", filter);
        if (filter.length() == 0 && !Seforim.available(ctx) && SeforimApp.on(ctx)) {
            Reply r = new Reply("פותח את רשימת הספרים בנר לרגלי.");
            return r.act(Action.Kind.INTENT, null, uri(SeforimApp.screen("library")));
        }
        String[] err = new String[1];
        List<SeforimRef.Book> all = Seforim.allBooks(ctx, err);
        if (all.isEmpty()) return noBooks(err[0] != null ? err[0] : "אין ספרים בקבצים שבטלפון. אפשר להוריד ספרים בהגדרות של העוזר.");
        StringBuilder b = new StringBuilder("יש בטלפון " + SeforimCat.amount(all) + ":");
        SeforimCat.Node root = Seforim.tree(ctx);
        for (SeforimCat.Node k : root.kids) b.append("\n• ").append(k.title).append(": ").append(SeforimCat.amount(k.all()));
        b.append("\n\nברשימה: בוחרים נושא, ספר ופרק. הקלדה מסננת את הרשימה, או מחפשת בתוכן.");
        Reply r = new Reply(b.toString());
        r.title = "הספרים בטלפון";
        r.speech = "יש " + SeforimCat.amount(all) + ". פותח את הרשימה.";
        // רשימה מסוננת - במסך של העוזר; הספרייה כולה - באפליקציה, אם היא מותקנת
        String u = uri(filter.length() == 0 && SeforimApp.on(ctx) ? SeforimApp.screen("library") : BooksActivity.list(ctx, filter));
        r.act(Action.Kind.INTENT, null, u);
        r.act(Action.Kind.INTENT, "רשימת הספרים", u);
        r.act(Action.Kind.ASK, "איך מחפשים", "איך לחפש בספרים");
        return r;
    }

    /** "איך אני יכול לחפש בספרים". */
    private Reply booksHelp() {
        String[] err = new String[1];
        List<SeforimRef.Book> all = Seforim.allBooks(ctx, err);
        String ex = null;
        for (SeforimRef.Book x : all) {
            if (x.norm.equals("בראשית") || x.norm.equals("רשי על בראשית")) {
                ex = x.title + " א";
                break;
            }
        }
        if (ex == null && !all.isEmpty()) ex = all.get(0).title;
        Reply r = new Reply((all.isEmpty() ? "אין עדיין ספרים בטלפון. אחרי שיהיו:\n" : "יש בטלפון " + SeforimCat.amount(all) + ".\n")
                + "• חיפוש בתוכן: \"חפש בספרים מים אחרונים\", או \"איפה כתוב מים אחרונים\"\n"
                + "• פתיחת ספר: \"פתח בספרים " + (ex != null ? ex : "בראשית א") + "\". \"קרא\" במקום \"פתח\" - גם בקול\n"
                + "• מה יש: \"רשימת הספרים\" - לפי נושא, ספר ופרק\n"
                + "• במסך הרשימה: מקלידים כמה מילים, ו\"לחפש בתוך הספרים\" היא השורה הראשונה");
        r.title = "חיפוש בספרים";
        r.speech = "אומרים חפש בספרים, ואחר כך את המילים. למשל: חפש בספרים מים אחרונים. לרשימה אומרים: רשימת הספרים.";
        if (all.isEmpty()) r.act(Action.Kind.INTENT, "הורדת ספרים", uri(DownloadsActivity.intent(ctx, false)));
        else r.act(Action.Kind.INTENT, "רשימת הספרים", uri(BooksActivity.list(ctx, "")));
        return r;
    }

    /** ספר תנ"ך או מסכת שלא בטלפון, אבל יש עליהם פירושים: בוחרים מהם. always - גם בלי הפניה ("פתח בספרים שמות"). */
    private Reply missingBook(String rest, boolean always) {
        List<SeforimRef.Book> on = new ArrayList<>();
        String[] m = Seforim.missingBase(ctx, rest, on);
        if (m == null) return null;
        boolean place = SeforimAsk.isPlace(m[1]);
        if (!place && !(always && m[1].length() == 0)) return null;
        if (on.isEmpty()) {
            String need = Prefs.otzariaOpen(ctx) ? SeforimCat.packOf(m[0]) : null;
            if (!Prefs.otzariaOpen(ctx)) return fail("הספר \"" + m[0] + "\" לא נמצא בקובצי הספרים שבטלפון.\n\n" + Seforim.CLOSED);
            return noBooks("הספר \"" + m[0] + "\" לא נמצא בקובצי הספרים שבטלפון." + (need == null ? "" : " הוא נמצא בחבילה \"" + need + "\"."));
        }
        Reply r = new Reply("הספר \"" + m[0] + "\" עצמו לא נמצא בקובצי הספרים שבטלפון. יש עליו " + on.size()
                + (on.size() == 1 ? " פירוש" : " פירושים") + ". מה לפתוח?");
        String pack = Prefs.otzariaOpen(ctx) ? SeforimCat.packOf(m[0]) : null;
        if (pack != null) r.text += "\n\nהספר עצמו נמצא בחבילה \"" + pack + "\", במסך הורדת הספרים.";
        r.title = m[0] + (place ? " " + m[1] : "");
        r.speech = "הספר " + m[0] + " עצמו לא נמצא בטלפון, אבל יש עליו פירושים. בחר איזה לפתוח.";
        for (SeforimRef.Book b : on) {
            if (r.choices.size() >= 25) break;
            r.choices.add(new Action(Action.Kind.ASK, b.title, "פתח בספרים " + b.title + (place ? " " + m[1] : "")));
        }
        if (Prefs.otzariaOpen(ctx)) r.act(Action.Kind.INTENT, "הורדת ספרים", uri(DownloadsActivity.intent(ctx, false)));
        return r;
    }

    /** "פרשת המן", "תפתח לי את עשרת הדיברות": קטע ידוע בתנ"ך לפי שמו. null = לא. */
    Reply namedPlace(String t) {
        String at = SeforimRef.named(t);
        if (at == null) return null;
        boolean own = Seforim.available(ctx);
        if (!own && !SeforimApp.on(ctx)) return noBooks("זה כתוב ב" + at + ", ואין בטלפון קובצי ספרים לקרוא מהם.");
        if (SeforimApp.on(ctx) && (!own || t.matches("^(?:תפתח|פתח|תפתחי|פתחי)(?: .*)?$"))) {
            Reply r = seforim("פתח בספרים " + at, "פתח בספרים " + at);
            if ((r == null || r.error) && at.split(" ").length > 2) { // לספרים בלי פסוקים ברשימת הפרקים: לפחות הפרק
                String ch = "פתח בספרים " + at.substring(0, at.lastIndexOf(' '));
                r = seforim(ch, ch);
            }
            if (r != null && !r.error) return r;
        }
        Seforim.Passage p = Seforim.place(ctx, at);
        if (p == null && Files.testDir == null) { // אולי החבילה הועתקה עכשיו, והרשימה השמורה ישנה
            Seforim.rescan();
            p = Seforim.place(ctx, at);
        }
        if (p == null) return missingBook(at, true);
        return passage(p, t.matches("^(?:תקרא|קרא|תקריא|הקרא|הקרא|תקראי)(?: .*)?$"));
    }

    /** "שמות יג", "רש"י על שמות יג", "ברכות דף ב" - שם ספר והפניה בלי פועל. null = לא. */
    Reply barePlace(String t) {
        String[] w = SeforimRef.norm(t).split(" ");
        if (w.length < 2 || w.length > 9 || !SeforimAsk.isPlace(w[w.length - 1]) || !Seforim.available(ctx)) return null;
        Seforim.Passage p = Seforim.place(ctx, t);
        if (p != null) return passage(p, false);
        String[] m = SeforimCat.missingBase(t, new java.util.HashMap<String, List<SeforimRef.Book>>());
        if (m != null && SeforimAsk.isPlace(m[1]) && Files.testDir == null) { // אולי הקובץ הועתק עכשיו, והרשימה השמורה ישנה
            Seforim.rescan();
            if ((p = Seforim.place(ctx, t)) != null) return passage(p, false);
        }
        return m != null && SeforimAsk.isPlace(m[1]) ? missingBook(t, false) : null;
    }

    /** כמה זמן לחפש ציטוט שלא התבקש במפורש. */
    private static final long QUOTE_MS = 1500;

    /** "מים אחרונים חובה" - בקשה שלא הובנה, 3 מילים ומעלה, שמופיעה ברצף בספרים: התוצאות. null = לא. */
    Reply quote(String t) {
        // לא בהרצות החוזרות של ניחושים ותיקונים: כל אחת חיפשה שוב בכל הספרים, ו"לא הבנתי" הגיע אחרי 15 שניות
        // (יומן 22.12.2026)
        if (TypoRescue.busy() || NluHook.busy()) return null;
        if (!SeforimAsk.maybeQuote(t) || SeforimRef.norm(t).split(" ").length < 3 || !Seforim.available(ctx)) return null;
        List<Seforim.Hit> hits = spread(Seforim.search(ctx, t, null, Seforim.PHRASE, CARD, PER_BOOK, QUOTE_MS, new String[1]));
        if (hits.isEmpty()) return null;
        Files.log("ציטוט מהספרים: " + hits.size() + " מקומות");
        return hitsReply(t, hits);
    }

    /** ציטוט ארוך מהגמרא: הצעה לחפש אותו, בלי לבצע כלום. null = לא ציטוט כזה. */
    Reply talmud(String t) {
        String q = SeforimAsk.talmud(t);
        if (q == null) return null;
        Reply r = new Reply(Seforim.available(ctx) ? "נשמע כמו ציטוט מהגמרא. לחפש בספרים \"" + q + "\"?"
                : "נשמע כמו ציטוט מהגמרא. כדי לחפש אותו צריך ספרים בטלפון.");
        r.title = "ציטוט";
        if (Seforim.available(ctx)) {
            r.offer = new ArrayList<>();
            Action a = new Action(Action.Kind.ASK, "לחפש בספרים", "חפש בספרים " + q);
            r.actions.add(a);
            r.offer.add(a);
        }
        return r;
    }

    /** "לא הבנתי": כשיש ספרים והבקשה יכולה להיות ציטוט - גם כפתור לחיפוש בספרים. */
    Reply offerBooks(String t, Reply r) {
        if (r == null || !r.notUnderstood || !SeforimAsk.maybeQuote(t) || !Seforim.available(ctx)) return r;
        String q = t.trim();
        Action a = new Action(Action.Kind.ASK, "לחפש בספרים: " + (q.length() > 24 ? q.substring(0, 24) + "…" : q), "חפש בספרים " + q);
        // "פרשת המן": שתי מילים שמופיעות ברצף בספרים קודמות להצעות שרק נשמעות דומה
        List<Seforim.Hit> hits = SeforimRef.norm(t).split(" ").length == 2 && !TypoRescue.busy() && !NluHook.busy()
                ? Seforim.search(ctx, t, null, Seforim.PHRASE, CARD, PER_BOOK, QUOTE_MS, new String[1]) : new ArrayList<Seforim.Hit>();
        if (!hits.isEmpty()) {
            Reply b = new Reply("אין לי פקודה כזו, אבל \"" + q + "\" מופיע בספרים.");
            b.notUnderstood = true;
            b.speech = "אין לי פקודה כזו, אבל זה מופיע בספרים. לחפש?";
            b.actions.add(a);
            for (Action x : r.actions) if (x.kind == Action.Kind.ASK) b.actions.add(x);
            b.offer = new ArrayList<>();
            b.offer.add(a);
            if (r.offer != null) b.offer.addAll(r.offer);
            return b;
        }
        int at = 0;
        while (at < r.actions.size() && !"עזרה".equals(r.actions.get(at).label)) at++;
        r.actions.add(at, a);
        if (r.offer == null) r.offer = new ArrayList<>();
        r.offer.add(a);
        return r;
    }

    static final String DELETE_ORIGINALS = "מחק את קבצי הספרים הדחוסים";
    static final String DELETE_ORIGINALS_RX = "^(?:מחק|תמחק|תמחקי|למחוק|מחיקת|הסר|תסיר)(?: לי)?(?: את)? (?:ה?קבצים (?:ה?דחוסים|ה?מקוריים)(?: ה?מקוריים)?(?: של ה?ספרים)?|(?:קבצי|קובצי) ה?ספרים ה?(?:דחוסים|מקוריים))$";

    /** הקבצים הדחוסים נפתחו: שאלה אם למחוק את המקוריים. none - כשאין מה למחוק. */
    Reply askOriginals(String before, String none) {
        final List<java.io.File> z = Seforim.originals(ctx);
        Reply r = new Reply(z.isEmpty() ? none : before + "\n\n" + Seforim.deleteAsk(z));
        r.title = "קובצי הספרים";
        if (z.isEmpty()) return r;
        pendingLater = new Later() {
            @Override public Reply run() {
                Reply d = new Reply(Seforim.deleteOriginals(z));
                d.title = "קובצי הספרים";
                return d;
            }
        };
        return r.act(Action.Kind.CONFIRM, "כן, למחוק", null).act(Action.Kind.CANCEL, "להשאיר", null);
    }

    /** פתיחת קובצי הספרים הדחוסים (.db.zst) ברקע; התוצאה מגיעה כהודעה בשיחה. */
    Reply unpackSeforim() {
        final android.content.Context app = ctx.getApplicationContext();
        if (Seforim.unpacking()) return new Reply("הקבצים כבר נפתחים עכשיו.");
        if (Seforim.zstFiles(app).isEmpty()) {
            Seforim.rescan(); // אולי הועתקו עכשיו
            if (Seforim.zstFiles(app).isEmpty()) return askOriginals("כל קובצי הספרים הדחוסים כבר נפתחו.", "אין בטלפון קובצי ספרים דחוסים.");
        }
        final Core core = Core.get(app);
        new Thread(new Runnable() {
            @Override public void run() {
                core.setStatus("פותח את קובצי הספרים...");
                final String res = Seforim.unpackAll(app, new Updater.Progress() {
                    @Override public void onProgress(int pct) { core.setStatus("פותח את קובצי הספרים... " + pct + "%"); }
                }, null);
                core.setStatus("");
                new android.os.Handler(android.os.Looper.getMainLooper()).post(new Runnable() {
                    @Override public void run() {
                        // באמצע שאלה אחרת - "כן" שלה לא יהפוך למחיקה: רק כפתור שמבקש את המחיקה
                        boolean busy = core.assistant.hasPending();
                        Reply r = busy ? new Reply(res) : core.assistant.askOriginals(res, res);
                        if (busy && !Seforim.originals(app).isEmpty()) r.act(Action.Kind.ASK, "מחיקת הקבצים המקוריים", DELETE_ORIGINALS);
                        r.title = "קובצי הספרים";
                        r.speech = res.startsWith("נפתח") ? "קובצי הספרים נפתחו." + (r.actions.isEmpty() ? "" : " למחוק את הקבצים הדחוסים המקוריים?") : "פתיחת קובצי הספרים נכשלה. הפרטים על המסך.";
                        core.deliver(r);
                    }
                });
            }
        }, "seforim-unzstd").start();
        Reply r = new Reply("פותח את קובצי הספרים הדחוסים. זה לוקח כמה דקות; ההתקדמות בשורת המצב, ואודיע כשיסתיים.");
        r.title = "קובצי הספרים";
        return r;
    }

    private static String cut(String s, int max) {
        if (s.length() <= max) return s;
        int sp = s.lastIndexOf(' ', max);
        return s.substring(0, sp > max / 2 ? sp : max) + "...";
    }

    private Reply seforimSearch(String q) {
        q = q == null ? "" : q.trim();
        trace("books_search", q);
        if (q.length() == 0) {
            if (Seforim.available(ctx) || SeforimApp.on(ctx)) booksAskAt = System.currentTimeMillis();
            Reply ask = new Reply("מה לחפש בספרים? אפשר לומר רק את המילים, או למשל: \"חפש בספרים שמע ישראל\".");
            ask.speech = "מה לחפש בספרים?";
            return ask;
        }
        if (!Seforim.available(ctx) && SeforimApp.on(ctx)) {
            Reply r = new Reply("מחפש \"" + q + "\" בנר לרגלי.");
            return r.act(Action.Kind.INTENT, null, uri(SeforimApp.screen("search", "q", q)));
        }
        String[] err = new String[1];
        // "מה זה שמיטה": קודם המשפט עצמו ברצף (אולי הוא ציטוט), ואם אין - רק המילה
        String about = SeforimAsk.about(q);
        List<Seforim.Hit> hits = about == null ? null : spread(Seforim.search(ctx, q, null, Seforim.PHRASE, CARD, PER_BOOK, QUOTE_MS, err));
        if (hits == null || hits.isEmpty() && err[0] == null) {
            if (about != null) q = about;
            hits = spread(Seforim.search(ctx, q, null, Seforim.FORMS, CARD, PER_BOOK, Seforim.SEARCH_MS, err));
        }
        if (hits.isEmpty()) {
            if (err[0] != null) {
                Reply r = fail(err[0]);
                if (err[0].contains("דחוסים")) r.act(Action.Kind.ASK, "פתיחת הקבצים", Seforim.UNPACK);
                else if (err[0].contains("אינדקס") ? Prefs.otzariaOpen(ctx) : err[0].contains("להוריד")) {
                    r.act(Action.Kind.INTENT, err[0].contains("אינדקס") ? "הורדת אינדקס" : "הורדת ספרים", uri(DownloadsActivity.intent(ctx, false)));
                }
                return r;
            }
            Reply none = new Reply("לא מצאתי \"" + q + "\" בספרים" + (Seforim.cutShort ? " (החיפוש נעצר באמצע כי המילים נפוצות מדי)" : "") + ".");
            none.act(Action.Kind.INTENT, "רשימת הספרים", uri(BooksActivity.list(ctx, "")));
            return none;
        }
        return hitsReply(q, hits);
    }

    /** אחרי "מה לחפש בספרים?": המשפט הבא, עד דקה, הוא מה לחפש. 0 = לא מחכים. */
    long booksAskAt;

    boolean booksAsking() {
        return booksAskAt > 0 && System.currentTimeMillis() - booksAskAt <= 60000;
    }

    /** התשובה ל"מה לחפש בספרים?". null = זו בקשה אחרת. */
    Reply booksAnswer(String t) {
        booksAskAt = 0;
        if (t.matches("^(ביטול|בטל|תבטל|לא|עזוב|תעזוב|לא משנה|אין צורך|כלום)$")) return new Reply("בסדר, לא חיפשתי.");
        if (!SeforimAsk.isAnswer(t) || SeforimAsk.parse(t) != null) return null;
        return seforimSearch(t);
    }

    private static final int CARD = 25, PER_BOOK = 3;

    /** לכרטיס בשיחה: עד 25 תוצאות, ולא יותר משלוש מאותו ספר (כל התוצאות - במסך הספרים). */
    private static List<Seforim.Hit> spread(List<Seforim.Hit> l) {
        List<Seforim.Hit> out = new ArrayList<>();
        java.util.Map<Long, Integer> n = new java.util.HashMap<>();
        for (Seforim.Hit h : l) {
            Integer c = n.get(h.bookId);
            n.put(h.bookId, c == null ? 1 : c + 1);
            if ((c == null || c < 3) && out.size() < 25) out.add(h);
        }
        return out;
    }

    private Reply hitsReply(String q, List<Seforim.Hit> hits) {
        Reply r = new Reply("מצאתי " + hits.size() + (hits.size() >= 25 ? " מקומות ויותר" : hits.size() == 1 ? " מקום" : " מקומות")
                + " עם \"" + q + "\". בחר כדי לפתוח:");
        r.title = "חיפוש בספרים";
        r.speech = "מצאתי ב" + hits.get(0).book + (hits.size() == 2 ? " ובעוד מקום אחד" : hits.size() > 2 ? " ובעוד " + (hits.size() - 1) + " מקומות" : "") + ".";
        for (Seforim.Hit h : hits) {
            String head = h.book + (h.where.length() > 0 ? " · " + h.where : "") + ": ";
            Action a = new Action(Action.Kind.ASK, head + h.snippet, "פתח בספרים " + h.ref);
            a.mark = q;
            a.markFrom = head.length();
            r.choices.add(a);
        }
        r.act(Action.Kind.INTENT, SeforimApp.on(ctx) ? "כל התוצאות בנר לרגלי" : "פתיחה במסך הספרים",
                uri(SeforimApp.on(ctx) ? SeforimApp.screen("search", "q", q) : BooksActivity.search(ctx, q)));
        return r;
    }

    Reply dafYomi(int offset) {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_MONTH, offset);
        int[] d = DafYomi.of(c);
        if (d == null) return fail("לא הצלחתי לחשב את הדף היומי.");
        String when = offset == 0 ? "היום" : offset == 1 ? "מחר" : "אתמול";
        Reply r = new Reply("מסכת " + DafYomi.NAMES[d[0]] + ", דף " + HebDate.gematria(d[1]) + "\n(מחזור " + d[2] + ")");
        r.title = "הדף היומי " + when;
        r.speech = "הדף היומי " + when + ": מסכת " + DafYomi.NAMES[d[0]] + ", דף " + d[1];
        if (offset != 1) r.act(Action.Kind.ASK, "הדף של מחר", "מה הדף היומי מחר");
        r.act(Action.Kind.COPY, "העתק", DafYomi.text(d));
        return r;
    }

    /** העמוד היומי והדף היומי בהלכה של דרשו (ראו StudyCalendar). */
    Reply dirshu(int offset, boolean wantAmud, boolean wantHalacha) {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_MONTH, offset);
        String day = StudyCalendar.key(c);
        java.util.TreeMap<String, String[]> cal = StudyCalendar.load(ctx, day);
        String[] e = cal.get(day);
        String when = offset == 0 ? "היום" : offset == 1 ? "מחר" : "אתמול";
        StringBuilder text = new StringBuilder(), speech = new StringBuilder(), copy = new StringBuilder();
        boolean missing = false;
        if (wantAmud) {
            String a = e != null && e[0].length() > 0 ? e[0] : null;
            if (a == null) {
                int[] x = StudyCalendar.amud(HebDate.rdOf(c));
                if (x != null) a = StudyCalendar.amudText(x);
            }
            if (a != null) {
                text.append("העמוד היומי: ").append(StudyCalendar.spoken(a));
                speech.append("העמוד היומי ").append(when).append(": ").append(StudyCalendar.spoken(a)).append(". ");
                copy.append("עמוד יומי: ").append(a);
            } else {
                text.append("העמוד היומי: אין לי לוח לתאריך הזה.");
                missing = true;
            }
        }
        if (wantHalacha) {
            if (text.length() > 0) text.append("\n");
            if (e == null) {
                text.append("הדף היומי בהלכה: אין לי לוח לתאריך הזה.");
                missing = true;
            } else if (e[1].length() == 0) {
                text.append("הדף היומי בהלכה: אין שיעור חדש ").append(when).append(" לפי הלוח.");
                speech.append("בדף היומי בהלכה אין שיעור חדש ").append(when).append(". ");
            } else {
                text.append("הדף היומי בהלכה (משנה ברורה): ").append(e[1]);
                speech.append("הדף היומי בהלכה: משנה ברורה ").append(e[1].replace("/", " ו").replace(" - ", " עד ")).append(". ");
                if (copy.length() > 0) copy.append("\n");
                copy.append("דף יומי בהלכה: משנה ברורה ").append(e[1]);
            }
        }
        if (missing) {
            text.append("\n\nאת לוח הלימוד של דרשו (הקובץ ").append(StudyCalendar.FILE)
                    .append(") אפשר להעתיק לתיקיית Ozer בטלפון או להוריד לתיקיית ההורדות, והעוזר ימצא אותו.");
        }
        Reply r = new Reply(text.toString());
        r.title = "דרשו " + when;
        r.speech = speech.length() > 0 ? speech.toString().trim() : null;
        if (offset != 1) r.act(Action.Kind.ASK, "של מחר", wantAmud && !wantHalacha ? "מה העמוד היומי מחר"
                : wantHalacha && !wantAmud ? "מה הדף היומי בהלכה מחר" : "מה לומדים מחר בדרשו");
        if (copy.length() > 0) r.act(Action.Kind.COPY, "העתק", copy.toString());
        return r;
    }

    Reply rambamYomi(int offset) {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_MONTH, offset);
        String[] one = RambamYomi.one(c);
        String[][] three = RambamYomi.three(c);
        if (one == null || three == null) return fail("לא הצלחתי לחשב את הרמב\"ם היומי.");
        String when = offset == 0 ? "היום" : offset == 1 ? "מחר" : "אתמול";
        String threeText = RambamYomi.joinThree(three);
        Reply r = new Reply("שלושה פרקים: " + threeText + "\nפרק אחד: " + one[0] + " " + one[1]);
        r.title = "הרמב\"ם היומי " + when;
        r.speech = "הרמב\"ם היומי " + when + ". שלושה פרקים: " + threeText + ". פרק אחד: " + one[0] + " פרק " + one[1] + ".";
        if (offset != 1) r.act(Action.Kind.ASK, "של מחר", "מה הרמב\"ם היומי מחר");
        r.act(Action.Kind.COPY, "העתק", r.text);
        return r;
    }

    private static final Pattern OTHER_DAY = Pattern.compile("^(?:תגיד(?: לי)? )?(?:(?:מה |איזה )?(?:ה)?תאריך|איזה יום|מה היום)(?: (?:ה)?(?:לועזי|עברי))?"
            + "(?: (?:יהיה|היה|יוצא|יש|זה|של))?(?: (?:ה)?תאריך)? ((?:מחר|מחרתיים|אתמול|שלשום)|ב?יום (?:ראשון|שני|שלישי|רביעי|חמישי|שישי)(?: הקרוב)?|ב?שבת(?: הקרובה)?|(?:ב)?עוד (?:\\S+ ימים|יומיים|שבוע|שבועיים))$");

    /** כמה ימים מהיום, או 0 אם לא ברור. */
    private static int dayOffset(String d, int dow) {
        if (d.equals("מחר")) return 1;
        if (d.equals("מחרתיים") || d.endsWith("יומיים")) return 2;
        if (d.equals("אתמול")) return -1;
        if (d.equals("שלשום")) return -2;
        if (d.endsWith("שבועיים")) return 14;
        if (d.endsWith("שבוע")) return 7;
        if (d.endsWith("ימים")) {
            String n = d.replaceFirst("^ב?עוד ", "").replace(" ימים", "");
            HebNum.Num v = HebNum.parse(new String[]{n}, 0);
            return v == null || v.value > 3000 ? 0 : v.value;
        }
        String[] days = {"ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת"};
        for (int i = 0; i < 7; i++) if (d.contains(days[i])) return (i + 1 - dow + 7) % 7;
        return 0;
    }

    Reply dates(String t) {
        Matcher m;
        Calendar now = Calendar.getInstance();
        long today = HebDate.rdOf(now);
        int gy = now.get(Calendar.YEAR);
        // "איזה יום יהיה מחר", "תאריך מחרתיים", "מה התאריך ביום שלישי": לא התאריך של היום
        if ((m = OTHER_DAY.matcher(t)).matches()) {
            int off = dayOffset(m.group(1), now.get(Calendar.DAY_OF_WEEK));
            if (off != 0) {
                if (t.contains("עברי")) return hebrewOf(today + off, today);
                Calendar c = HebDate.toCalendar(today + off);
                Reply r = new Reply(dayName(c) + ", " + gregText(c) + " (" + relDays(off) + ")\n" + HebDate.of(c));
                r.title = "תאריך";
                r.speech = dayName(c) + ", " + gregText(c) + ", " + HebDate.of(c);
                return r;
            }
        }
        // לועזי -> עברי: "מה התאריך העברי של 5 במרץ", "...של 12.3.2027"
        if (t.matches(".*(תאריך העברי|תאריך עברי|בלוח העברי|העברי של|עברי של).*")) {
            int[] g = DateTalk.gregorian(t);
            if (g != null) {
                long rd = DateTalk.gregRd(g, today, gy);
                if (rd < 0) return fail("אין תאריך כזה.");
                return hebrewOf(rd, today);
            }
            if (t.matches(".*(^|\\s)מחר(\\s|$).*")) return hebrewOf(today + 1, today);
            if (t.matches(".*(^|\\s)אתמול(\\s|$).*")) return hebrewOf(today - 1, today);
            return null;
        }
        // עברי -> לועזי: "מתי כ"ג אדר השנה", "מתי י' שבט הבא" (חג מוכר - נענה בתשובת החגים)
        if ((m = Pattern.compile("^(מתי|באיזה תאריך|באיזה יום|איזה יום|מה התאריך הלועזי של|מה התאריך של|התאריך הלועזי של|איזה תאריך לועזי)( לועזי)?( זה| חל| יחול| יוצא| יהיה| היה| יוצאים)?\\s+(.+)$").matcher(t)).find()
                && Holidays.find(t) == null) {
            DateTalk.Heb h = DateTalk.hebrew(m.group(4));
            if (h != null) return gregorianOf(h, t, today);
        }
        // "כמה ימים עד 5 במרץ" / "כמה ימים לכ"ג אדר"
        if ((m = Pattern.compile("^(עוד )?(כמה ימים|כמה זמן)( נשארו| נשאר| יש| נותרו)?( עד| ל-| ל)\\s*(.+)$").matcher(t)).find()
                && Holidays.find(t) == null) {
            String what = m.group(5);
            int[] g = DateTalk.gregorian(what);
            if (g != null) {
                long rd = DateTalk.gregRd(g, today, gy);
                if (rd < 0) return fail("אין תאריך כזה.");
                Calendar c = HebDate.toCalendar(rd);
                Reply r = new Reply(dayName(c) + ", " + gregText(c) + " (" + HebDate.of(c) + ")\n" + relDays(rd - today));
                r.speech = "עד " + gregText(c) + ": " + relDays(rd - today);
                return r;
            }
            DateTalk.Heb h = DateTalk.hebrew(what);
            if (h != null) return gregorianOf(h, t, today);
        }
        return null;
    }

    Reply hebrewOf(long rd, long today) {
        Calendar c = HebDate.toCalendar(rd);
        HebDate h = HebDate.of(c), next = HebDate.of(HebDate.toCalendar(rd + 1));
        Reply r = new Reply(h + "\n" + dayName(c) + ", " + gregText(c) + (rd != today ? " (" + relDays(rd - today) + ")" : "")
                + "\n(ביום עצמו. מהשקיעה בערב - כבר " + HebDate.gematria(next.day) + " ב" + next.monthName() + ")");
        r.title = "תאריך עברי";
        r.speech = gregText(c) + " הוא " + h;
        return r;
    }

    /** תאריך עברי -> לועזי. "השנה" = בשנה העברית הנוכחית; "הבא" = המופע שאחרי היום; "בשנה הבאה" = בשנה העברית הבאה. */
    Reply gregorianOf(DateTalk.Heb h, String t, long today) {
        int mode = t.matches(".*(שנה הבאה|לשנה הבאה).*") ? DateTalk.NEXT_YEAR
                : t.matches(".*(^|\\s)(הבא|הבאה)(\\s|$).*") ? DateTalk.STRICT_NEXT
                : t.matches(".*(^|\\s)השנה(\\s|$).*") ? DateTalk.THIS_YEAR : DateTalk.UPCOMING;
        List<long[]> l = DateTalk.hebRds(h, today, mode);
        if (l.isEmpty()) return fail("בשנה הזו אין " + HebDate.gematria(h.day) + " בחודש הזה (החודש קצר יותר).");
        StringBuilder sb = new StringBuilder(), sp = new StringBuilder();
        for (long[] x : l) {
            Calendar c = HebDate.toCalendar(x[0]);
            String hd = HebDate.gematria(h.day) + " ב" + HebDate.monthName((int) x[1], (int) x[2]) + " " + HebDate.gematria((int) (x[1] % 1000));
            if (sb.length() > 0) sb.append("\n\n");
            sb.append(hd).append(":\n").append(dayName(c)).append(", ").append(gregText(c)).append(" (").append(relDays(x[0] - today)).append(")");
            sp.append(hd).append(" יחול ב").append(dayName(c)).append(", ").append(gregText(c)).append(". ");
        }
        if (l.size() > 1) {
            sb.append("\n\nהשנה מעוברת: יש אדר א' ואדר ב', ולכן מוצגים שניהם. "
                    + "אפשר לשאול על \"אדר א'\" או \"אדר ב'\". ביארצייט ובר מצווה - כדאי לברר עם רב באיזה מהם.");
        }
        Reply r = new Reply(sb.toString());
        r.title = "תאריך לועזי";
        r.speech = sp.toString();
        return r;
    }

    // ----- כינויים -----

    Reply saveNickname(String who, String nickName) {
        String nk = nickName.trim().replaceAll("^[\"']|[\"']$", "").trim();
        String target = who.trim();
        if (nk.length() == 0 || target.length() == 0) return null;
        List<Contacts.Person> list;
        try {
            list = Contacts.find(ctx, target, 4);
        } catch (SecurityException e) {
            return needPerm("כדי לשמור כינוי צריך הרשאה לאנשי הקשר.", "תשמור את " + target + " בתור " + nk,
                    android.Manifest.permission.READ_CONTACTS);
        }
        if (list.isEmpty()) return fail("לא מצאתי איש קשר בשם \"" + target + "\".");
        if (list.size() > 1 && list.get(0).score == list.get(1).score) {
            Reply r = new Reply("את מי לשמור בתור \"" + nk + "\"?");
            for (Contacts.Person p : list) r.choices.add(new Action(Action.Kind.ASK, p.name, "תשמור את " + p.name + " בתור " + nk));
            return r;
        }
        Contacts.Person p = list.get(0);
        Prefs.setNickname(ctx, nk, p.name);
        Reply r = new Reply("מעכשיו \"" + nk + "\" = " + p.name + ".\nאפשר לומר למשל \"תתקשר ל" + nk + "\". את הכינויים מנהלים בהגדרות.");
        r.title = "הכינוי נשמר";
        r.speech = "בסדר. מעכשיו " + nk + " זה " + p.name;
        return r;
    }

    Reply listNicknames() {
        java.util.LinkedHashMap<String, String> m = Prefs.nicknames(ctx);
        if (m.isEmpty()) return new Reply("אין כינויים. אפשר לומר למשל \"תשמור את רחל כהן בתור אמא\", או להוסיף בהגדרות.");
        StringBuilder sb = new StringBuilder();
        for (java.util.Map.Entry<String, String> e : m.entrySet()) sb.append("• ").append(e.getKey()).append(" = ").append(e.getValue()).append('\n');
        Reply r = new Reply(sb.toString().trim());
        r.title = "כינויים";
        return r;
    }

    // ----- חירום -----

    /** קישור מפה למיקום האחרון הידוע (בלי לחכות ל-GPS), או null. */
    String emergencyLocation() {
        if (!granted(android.Manifest.permission.ACCESS_FINE_LOCATION) && !granted(android.Manifest.permission.ACCESS_COARSE_LOCATION)) return null;
        android.location.Location l = Phone.lastLocation(ctx);
        if (l == null) return null;
        long min = (System.currentTimeMillis() - l.getTime()) / 60000;
        return String.format(Locale.ROOT, "https://maps.google.com/?q=%.5f,%.5f", l.getLatitude(), l.getLongitude())
                + (min > 10 ? " (מלפני " + min + " דקות)" : "");
    }

    /** "חירום": SMS עם המיקום לאיש הקשר לחירום (רק אחרי אישור), וכפתורי חיוג למד"א, משטרה וכבאות. */
    Reply emergency() {
        String em = Prefs.emergency(ctx).trim();
        String num = null, name = null;
        if (em.length() > 0) {
            String raw = rawNumber(em);
            if (raw != null) {
                num = raw;
                name = em;
            } else {
                try {
                    List<Contacts.Person> p = Contacts.find(ctx, nick(em), 1);
                    if (!p.isEmpty() && !p.get(0).numbers.isEmpty()) {
                        num = p.get(0).numbers.get(0);
                        name = p.get(0).name;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        Reply r;
        if (num != null) {
            String loc = emergencyLocation();
            String text = "הודעת חירום: צריך עזרה דחופה." + (loc != null ? " המיקום שלי: " + loc : "");
            pendingSmsNumber = num;
            pendingSmsName = name;
            pendingSmsText = text;
            r = new Reply("הודעה ל" + name + ":\n" + text + (loc == null ? "\n(המיקום לא ידוע)" : "")
                    + "\n\nההודעה תישלח רק אחרי אישור.");
            r.speech = "מצב חירום. לשלוח ל" + name + " הודעה" + (loc != null ? " עם המיקום" : "") + "? אמור כן או לחץ שלח. "
                    + "אפשר גם להתקשר למד\"א, מאה ואחת.";
            r.act(Action.Kind.CONFIRM, "שלח הודעת חירום", null);
            r.act(Action.Kind.CALL, "התקשר ל" + name, num);
        } else {
            r = new Reply(em.length() > 0
                    ? "לא מצאתי את איש הקשר לחירום \"" + em + "\". אפשר לתקן בהגדרות > טלפון ואפליקציות."
                    : "לא הוגדר איש קשר לחירום (בהגדרות > טלפון ואפליקציות).");
            r.speech = "מצב חירום. אפשר להתקשר למד\"א, מאה ואחת, למשטרה, מאה, או לכבאות, מאה ושתיים.";
        }
        r.title = "מצב חירום";
        r.act(Action.Kind.CALL, "מד\"א 101", "101").act(Action.Kind.CALL, "משטרה 100", "100").act(Action.Kind.CALL, "כבאות 102", "102");
        if (num != null) r.act(Action.Kind.CANCEL, "ביטול", null);
        return r;
    }

}
