import re, zipfile, struct, sys
s = open('app/src/main/cpp/asr_jni.cpp', encoding='utf-8').read()
s = s.replace("namespace {\n", "namespace {\nlong g_nan = 0, g_tot = 0, g_lnan = 0;\n", 1)
a = "    const bool beam = a->Beam();\n"; assert a in s
s = s.replace(a, "    if (ok) for (int64_t q = 0; q < dims[1] * dims[2]; ++q) { g_tot++; if (!(e[q] - e[q] == 0)) g_nan++; }\n" + a, 1)
a = "return a->logits.data();\n        LOGI"; assert a in s
s = s.replace(a, "{ for (float q : a->logits) if (!(q - q == 0)) g_lnan++; return a->logits.data(); }\n        LOGI", 1)
a = 'g_opening.ortBytes = IsOrtFormat('; assert a in s
s = s.replace(a, 'g_opening.ortBytes = !getenv("NB") && IsOrtFormat(', 1)
open('ci/eng/patched.cpp', 'w', encoding='utf-8').write(s)
z = zipfile.ZipFile('/tmp/rel.apk'); f = open('/tmp/rel.apk', 'rb'); o = []
for m in ('encoder', 'decoder', 'joiner'):
    i = z.getinfo('assets/asr/%s.int8.onnx' % m); f.seek(i.header_offset + 26); a, b = struct.unpack('<HH', f.read(4)); o += [i.header_offset + 30 + a + b, i.file_size]
open('/tmp/off.txt', 'w').write(' '.join(map(str, o))); print(o, [x % 16 for x in o[::2]])
