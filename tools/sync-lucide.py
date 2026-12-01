#!/usr/bin/env python3
"""Synchronize the web's offline Lucide assets with the Android legacy catalog."""
import json
import re
import shutil
from pathlib import Path

root = Path(__file__).resolve().parents[1]
legacy = root / 'android-legacy/app/src/main/assets/lucide'
web = root / 'android/app/src/main/assets/www'
script = web / 'lucide.js'
text = script.read_text(encoding='utf-8')
for variable, filename in [('codes', 'codepoints.json'), ('emojis', 'emoji.json')]:
    data = json.loads((legacy / filename).read_text(encoding='utf-8'))
    rendered = json.dumps(data, ensure_ascii=True, separators=(',', ':'))
    text, count = re.subn(r'(?m)^  const ' + variable + r' = .*;$', lambda _: '  const ' + variable + ' = ' + rendered + ';', text)
    if count != 1:
        raise SystemExit('Unexpected Lucide catalog structure: ' + variable)
script.write_text(text, encoding='utf-8')
shutil.copyfile(legacy / 'lucide.ttf', web / 'lucide.ttf')
print('Lucide web assets synchronized from Android legacy.')
