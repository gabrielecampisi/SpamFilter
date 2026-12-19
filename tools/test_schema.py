#!/usr/bin/env python3
"""Host SQLite smoke check of actual literal DDL. Android migration runner is separate."""
import json
import re
import sqlite3
from pathlib import Path

source = (Path(__file__).resolve().parents[1] /
          'app/src/main/java/com/spamfilter/app/data/Db.kt').read_text()
ddl = []
for m in re.finditer(r'db\.execSQL\(\s*((?:"(?:\\.|[^"\\])*"\s*\+?\s*)+)', source):
    if not m.group(1).lstrip().startswith(('"CREATE TABLE', '"CREATE INDEX', '"CREATE UNIQUE INDEX')):
        continue
    sql = ''.join(json.loads(token) for token in re.findall(r'"(?:\\.|[^"\\])*"', m.group(1)))
    if sql.startswith(('CREATE TABLE', 'CREATE INDEX', 'CREATE UNIQUE INDEX')):
        ddl.append(sql)

db = sqlite3.connect(':memory:')
for sql in ddl:
    if sql.startswith('CREATE TABLE'):
        db.execute(sql)
for sql in ddl:
    if sql.startswith(('CREATE INDEX', 'CREATE UNIQUE INDEX')):
        db.execute(sql)

def columns(table):
    return {row[1] for row in db.execute(f'PRAGMA table_info({table})')}

assert {'expires_at', 'source_id', 'category', 'confidence', 'reports', 'config', 'status'} <= columns('lookup_cache')
assert {'actual_outcome', 'line_key', 'decision', 'import_id'} <= columns('calls')
assert {'expires_at', 'list', 'number'} <= columns('temporary_rules')
db.execute("INSERT INTO spam_entries(key,source_id,label,expires_at,status) VALUES('+393331234567','test','Expired',1,'active')")
db.execute("INSERT INTO spam_entries(key,source_id,label,expires_at,status) VALUES('+393331234567','test2','Valid',1000,'active')")
assert db.execute("SELECT label FROM spam_entries WHERE key=? AND status='active' AND (expires_at IS NULL OR expires_at>?)", ('+393331234567', 100)).fetchall() == [('Valid',)]
db.execute("INSERT INTO calls(number,decision,source,line_key) VALUES('+393331234567','BLOCK','service','SIM')")
assert db.execute("SELECT line_key FROM calls").fetchone() == ('SIM',)
print('PASS: actual CREATE TABLE/INDEX SQL, cache columns, line history, temporary rules, expiry')
