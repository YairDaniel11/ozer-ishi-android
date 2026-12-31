# להשוואה: זיהוי הלחיצה כמו ב-1.6 (לפי getRepeatCount)
p='app/src/main/java/il/ozerishi/Keys.java'; s=open(p,encoding='utf8').read()
a='            h.postDelayed(keypadLong, LONG_MS);\n'; assert a in s
s=s.replace(a,'            if (e.getRepeatCount() > 0) h.post(keypadLong);\n'); open(p,'w',encoding='utf8').write(s)
