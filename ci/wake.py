# בדיקה בלבד: יומן של מה שנשמע ושל עצירה
f='app/src/main/java/il/ozerishi/WakeWord.java'; s=open(f,encoding='utf-8').read()
def r(a,b):
    global s
    assert a in s,a; s=s.replace(a,b,1)
r("                    Native.asrAccept(handle, null, 0, true);\n","                    Native.asrAccept(handle, null, 0, true);\n                    Files.log(\"@HEAR \" + chunks + \" \" + tokens.text(Native.asrTokens(handle)));\n")
r("            rec.startRecording();\n","            rec.startRecording();\n            Files.log(\"@MIC on\");\n")
r("            rec.release();\n        }\n    }","            rec.release();\n            Files.log(\"@MIC off\");\n        }\n    }")
r("                double rms = rms(b);\n","                fake(b);\n                double rms = rms(b);\n                if (rms > top) { top = rms; Files.log(\"@RMS \" + (int) rms); }\n")
r("    private static double rms(short[] b) {",'''    static double top = 0;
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
