# History query performance

Run `python tools/benchmark_history.py` from the repository root with Python 3.10+
and its standard SQLite module. The benchmark creates two in-memory databases
from the exported Room 11 and 12 schemas. It populates 50,000 synthetic rows
in each of three tables and compares all returned rows. Each timing is the median
of seven batches of ten warm reads, expressed per query.

| Read | Room 11 (ms) | Room 12 (ms) |
| --- | ---: | ---: |
| Last 20 messages in one session | 3.323 | 0.035 |
| Last 50 notifications | 23.440 | 0.138 |
| Last 20 notifications for one app and contact | 3.183 | 0.050 |
| Steps for one plan | 2.795 | 0.019 |

These are example Windows desktop results with SQLite 3.50.4. Timings depend on
load and data distribution. They exclude Android UI, Room mapping and disk I/O.
The three-table fixture grew from 1,685 to 2,292 pages. Index maintenance adds
write work. Profile on a representative device before estimating app-wide gains.

## Upgrade

Room migrates version 11 to 12 on first open. It replaces the session-only index
with a session and timestamp index, adds timestamp and app/contact/time indexes
for notifications, and indexes task history by plan and time. No table is rebuilt.
Allow space and first-open time for index creation. Older builds cannot open the
new schema without a downgrade migration. Keep the database intact on rollback.

Chat reads use insertion order to break timestamp ties in both directions.
The newest-first query applies its limit before the repository returns messages
in chronological order. Session and app/contact filters remain in SQL.
