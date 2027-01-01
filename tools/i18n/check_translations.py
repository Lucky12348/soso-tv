"""Says whether every text of the app exists in French and in English, with the same blanks to fill."""
import re
import sys
import xml.etree.ElementTree as ET

RES = "app/src/main/res"


def read(path):
    out = {}
    for e in ET.parse(path).getroot():
        text = " ".join("".join(i.itertext()) for i in e) if e.tag == "plurals" else "".join(e.itertext())
        kinds = tuple(i.get("quantity") for i in e) if e.tag == "plurals" else ()
        out[e.get("name")] = (e.tag, kinds, tuple(sorted(set(re.findall(r"%\d\$\d*[sd]", text)))))
    return out


french, english = read(f"{RES}/values/strings_soso.xml"), read(f"{RES}/values-en/strings_soso.xml")
wrong = sorted(n for n in french.keys() | english.keys() if french.get(n) != english.get(n))
for name in wrong:
    print(f"{name}: French {french.get(name)}, English {english.get(name)}")
sys.exit(f"{len(wrong)} texts differ" if wrong else print(f"translations OK: {len(french)} texts") or 0)
