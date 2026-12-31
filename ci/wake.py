# בדיקה בלבד: יומן של מה שנשמע ושל עצירה
f='app/src/main/java/il/ozerishi/WakeWord.java'; s=open(f,encoding='utf-8').read()
def r(a,b):
    global s
    assert a in s,a; s=s.replace(a,b,1)
r("                    String text = tokens.text(","                    Files.log(\"@HEAR \" + chunks + \" \" + tokens.text(Native.asrTokens(handle)));\n                    String text = tokens.text(")
# "טלפון חלש": כל עשירית שנייה של שמע עולה 110 אלפיות של פענוח
r("                Native.asrAccept(handle, b, b.length, false);\n","                Native.asrAccept(handle, b, b.length, false);\n                if (new File(\"/sdcard/Ozer/slow\").exists()) Thread.sleep(110);\n")
r("            rec.startRecording();\n","            rec.startRecording();\n            Files.log(\"@MIC on\");\n")
r("            rec.release();\n        }\n    }","            rec.release();\n            Files.log(\"@MIC off\");\n        }\n    }")
r("                    while (!queue.offer(b)) {","                    fake(b);\n                    while (!queue.offer(b)) {")
r("                double rms = rms(b);\n","                double rms = rms(b);\n                if (rms > topp) { topp = rms; Files.log(\"@RMS \" + (int) rms); }\n")
r("    private static double rms(short[] b) {",'''    static double topp = 0;
    static java.io.InputStream fk;
    static void fake(short[] b) {
        try {
            File f = new File("/sdcard/Ozer/fake.raw");
            if (fk == null) { if (!f.exists()) return; fk = new java.io.FileInputStream(f); Files.log("@FAKE"); }
            byte[] x = new byte[b.length * 2];
            int n = 0, k;
            while (n < x.length && (k = fk.read(x, n, x.length - n)) > 0) n += k;
            for (int i = 0; i < b.length; i++) b[i] = (short) ((x[2 * i] & 255) | x[2 * i + 1] << 8);
            if (n < x.length) { fk.close(); fk = null; f.delete(); }
        } catch (Exception e) { Files.log("@FAKE " + e); }
    }

    private static double rms(short[] b) {''')
open(f,'w',encoding='utf-8').write(s)
