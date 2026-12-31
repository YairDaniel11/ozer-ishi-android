# בדיקה בלבד: אוזנייה "מחוברת" שלא נפתחת לשמע, ובלי מודל הכתבה (הגרסה הקלה)
import re
M = 'app/src/main/java/il/ozerishi/'
def ed(f, *subs):
    s = open(M + f, encoding='utf-8').read()
    for a, b in subs:
        assert a in s, (f, a); s = s.replace(a, b)
    open(M + f, 'w', encoding='utf-8').write(s)
ed('MainActivity.java', ('if (!rec.hasModel()', 'if (false && !rec.hasModel()'),
   ('        recState = s;\n', '        recState = s;\n        Files.log("@TEST " + s);\n'),
   ('            if (dock != null) { // efrul-port: design - המצב', '            Files.log("@TEXT " + st);\n            if (dock != null) { // efrul-port: design - המצב'),
   ('    private void toggleMic() {\n', '    private void toggleMic() {\n        Files.log("@PRESS");\n'))
ed('Recognizer.java', ('    private void listen(Session s) {\n        try {\n', '    private void listen(Session s) {\n        try {\n            while (recording) try { Thread.sleep(50); } catch (InterruptedException e) { }\n            if (recording == false) { Files.log("@BUSY"); try { Thread.sleep(4000); } catch (InterruptedException e) { } return; }\n'))
ed('DictateActivity.java', ('        boolean starting = s', '        Files.log("@DICT " + s);\n        boolean starting = s'))
# מילת ההפעלה בלי מודל: קובץ סימן "משמיע" את המילה
ed('WakeWord.java',
   ('if (handle == 0 && !load())', 'if (!FAKE.getParentFile().exists() && !load())'),
   ('    private long handle;\n', '    static final File FAKE = new File("/sdcard/Ozer/say");\n    private long handle;\n'),
   ('            rec.startRecording();\n', '            rec.startRecording();\n            Files.log("@WAKE mic on state=" + rec.getRecordingState());\n'),
   ('                double rms = rms(b);\n', '                if (FAKE.exists() && FAKE.delete()) { Files.log("@WAKE said"); return 1; }\n                double rms = rms(b); if (rms >= 0) continue;\n'),
   ('            rec.release();\n        }\n    }', '            rec.release();\n            Files.log("@WAKE mic off");\n        }\n    }'))
s = open(M + 'Recognizer.java', encoding='utf-8').read()
a = '                    r.startRecording();\n'
assert a in s
s = s.replace(a, a + '                    Files.log("@REC state=" + r.getRecordingState());\n')
open(M + 'Recognizer.java', 'w', encoding='utf-8').write(s)
ed('Core.java', ('        if (recognizer.hasModel()) r.run();\n', '        if (true) r.run();\n'))
ed('SettingsActivity.java', ('        render();\n        if (b == null && OPEN_COMMANDS', '        if (getIntent().getIntExtra("t", -1) >= 0) { topic = getIntent().getIntExtra("t", 0); direct = true; }\n        render();\n        if (b == null && OPEN_COMMANDS'))

# "מה תופס לי מקום" בלי מנהל הקבצים: תשובה לדוגמה
ed('FilesApp.java', ('        if (!Link.installed(c, PKG)) {', """        if (new java.io.File("/sdcard/Ozer/space").exists() && q.ability.equals("space")) {
            android.os.Bundle f = new android.os.Bundle();
            f.putString("say", "תפוס 11 ג'יגה");
            f.putString("json", "{\\"storages\\":[{\\"name\\":\\"זיכרון הטלפון\\",\\"total\\":14495514624,\\"free\\":2684354560,\\"rest\\":3221225472,\\"kinds\\":[{\\"kind\\":\\"VIDEO\\",\\"title\\":\\"סרטונים\\",\\"bytes\\":4617089843,\\"size\\":\\"4.3 ג'יגה\\"},{\\"kind\\":\\"IMAGE\\",\\"title\\":\\"תמונות\\",\\"bytes\\":2040109465,\\"size\\":\\"1.9 ג'יגה\\"},{\\"kind\\":\\"AUDIO\\",\\"title\\":\\"שירים והקלטות\\",\\"bytes\\":734003200,\\"size\\":\\"700 מגה\\"},{\\"kind\\":\\"OTHER\\",\\"title\\":\\"אחר\\",\\"bytes\\":41943040,\\"size\\":\\"40 מגה\\"}]}]}");
            return card(q, new Link.Result(true, null, f));
        }
        if (!Link.installed(c, PKG)) {"""))

ed('Keys.java', ('            int[] left = {400};\n', """            int[] left = {400};
            Files.log("@NODE focus=" + (f == null ? null : f.getClassName() + " ed=" + f.isEditable() + " text=" + f.getText()));
            dump(root, 0);
"""), ('    private static AccessibilityNodeInfo none(', """    private static void dump(AccessibilityNodeInfo n, int d) {
        if (n == null || d > 25) return;
        if (n.isFocused() || String.valueOf(n.getClassName()).contains("Edit") || d < 2) Files.log("@NODE " + d + " " + n.getPackageName() + " " + n.getClassName() + " foc=" + n.isFocused() + " ed=" + n.isEditable() + " kids=" + n.getChildCount() + " " + n.getText());
        for (int i = 0; i < n.getChildCount(); i++) dump(n.getChild(i), d + 1);
    }

    private static AccessibilityNodeInfo none("""))
