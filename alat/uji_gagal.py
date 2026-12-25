"""Daftar uji perangkat yang gagal, satu kelas#uji per baris."""
import re
import sys

k = {}
for m in re.finditer(r"INSTRUMENTATION_STATUS: (class|test)=(.*)|INSTRUMENTATION_STATUS_CODE: (-?\d+)", open(sys.argv[1]).read()):
    if m[3] is None:
        k[m[1]] = m[2]
    elif m[3] in ("-1", "-2"):
        print(k["class"] + "#" + k["test"])
