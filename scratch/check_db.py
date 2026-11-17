import sqlite3
conn = sqlite3.connect('ganaderia.db')
cursor = conn.cursor()
for row in cursor.execute("SELECT name, sql FROM sqlite_master WHERE type='table'"):
    print(row[0])
    print(row[1])
    print("-" * 50)
