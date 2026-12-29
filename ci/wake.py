# בדיקה בלבד: יומן של מה שנשמע ושל עצירה
f='app/src/main/java/il/ozerishi/WakeWord.java'; s=open(f,encoding='utf-8').read()
def r(a,b):
    global s
    assert a in s,a; s=s.replace(a,b,1)
r("                    Native.asrAccept(handle, null, 0, true);\n","                    Native.asrAccept(handle, null, 0, true);\n                    Files.log(\"@HEAR \" + chunks + \" \" + tokens.text(Native.asrTokens(handle)));\n")
r("            rec.startRecording();\n","            rec.startRecording();\n            Files.log(\"@MIC on\");\n")
r("            rec.release();\n        }\n    }","            rec.release();\n            Files.log(\"@MIC off\");\n        }\n    }")
open(f,'w',encoding='utf-8').write(s)
