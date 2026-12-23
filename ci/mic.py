# בדיקה בלבד: אוזנייה "מחוברת" שלא נפתחת לשמע, ובלי מודל הכתבה (הגרסה הקלה)
import re
M = 'app/src/main/java/il/ozerishi/'
def ed(f, *subs):
    s = open(M + f, encoding='utf-8').read()
    for a, b in subs:
        assert a in s, (f, a); s = s.replace(a, b)
    open(M + f, 'w', encoding='utf-8').write(s)
ed('BtMic.java', ('        if (!Prefs.btMic(c)) return false;\n', '        if (Prefs.btMic(c)) return true;\n'), ('&& !seen[1] &&', '&&'))
ed('MainActivity.java', ('if (!rec.hasModel()', 'if (false && !rec.hasModel()'),
   ('        recState = s;\n', '        recState = s;\n        Files.log("@TEST " + s);\n'),
   ('            if (dock != null) { // efrul-port: design - המצב', '            Files.log("@TEXT " + st);\n            if (dock != null) { // efrul-port: design - המצב'),
   ('    private void toggleMic() {\n', '    private void toggleMic() {\n        Files.log("@PRESS");\n'))
ed('Recognizer.java', ('    private void listen(Session s) {\n        try {\n', '    private void listen(Session s) {\n        try {\n            while (recording) try { Thread.sleep(50); } catch (InterruptedException e) { }\n            if (recording == false) return;\n'))
ed('DictateActivity.java', ('        boolean starting = s', '        Files.log("@DICT " + s);\n        boolean starting = s'))
