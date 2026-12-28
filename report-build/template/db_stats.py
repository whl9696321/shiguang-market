import sqlite3, os, sys
db = sys.argv[1] + r'\backend\data\market.db'
con = sqlite3.connect(db)
cur = con.cursor()
tables = [r[0] for r in cur.execute("select name from sqlite_master where type='table' and name not like 'sqlite_%' order by name")]
print("tables:", len(tables), tables)
for t in tables:
    n = cur.execute(f"select count(*) from {t}").fetchone()[0]
    print(f"  {t}: {n}")
con.close()
