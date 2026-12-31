# History query performance

Run `python tools/benchmark_history.py` from the repository root with Python 3.10+
and its standard SQLite module. The benchmark creates two in-memory databases
from the exported Room 11 and 13 schemas. It populates 50,000 synthetic rows
in each of three tables and compares all returned rows. Each timing is the median
of seven batches of ten warm reads, expressed per query.

| Read | Room 11 (ms) | Room 13 (ms) |
| --- | ---: | ---: |
| Last 20 messages in one session | 7.131 | 0.065 |
| Locate two messages for edit and resend | 0.005 | 0.003 |
| Last 50 notifications | 42.742 | 0.148 |
| Last 20 notifications for one app and contact | 3.452 | 0.062 |
| Steps for one plan | 3.407 | 0.031 |

These are example Windows desktop results with SQLite 3.50.4. Timings depend on
load and data distribution. They exclude Android UI, Room mapping and disk I/O.
The three-table fixture grew from 1,685 to 2,423 pages. Index maintenance adds
write work. Profile on a representative device before estimating app-wide gains.

## Upgrade

Room migrates version 11 directly to 13 on first open. It keeps the session-only
index, adds a session and timestamp index, adds timestamp and app/contact/time
indexes for notifications, and indexes task history by plan and time. Earlier
development builds at version 12 restore just the session-only index. SQLite
stores rowid after each index key, so the shorter index supports the insertion
range used by edit and resend. The benchmark measures selecting those IDs.
Migration tests verify the delete plan and cross-session isolation. No table is rebuilt.
Allow space and first-open time for index creation. Older builds cannot open the
new schema without a downgrade migration. Keep the database intact on rollback.

Chat reads use insertion order to break timestamp ties in both directions.
The newest-first query applies its limit before the repository returns messages
in chronological order. Session and app/contact filters remain in SQL.
