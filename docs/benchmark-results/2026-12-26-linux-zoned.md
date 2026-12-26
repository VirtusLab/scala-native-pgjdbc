# Linux workstation, `timestamp` and `date` in a default zone, 2026-12-26

`ZonedColumn`: 1000 rows of one `timestamp` or `date` column, read with `getTimestamp`/`getDate` and no calendar, with
the default zone set to UTC and to Europe/Warsaw. Same machine and settings as the
[2026-12-25 session](2026-12-25-linux.md). "Before" is adc52c4 (session 20261226-111227), "after" is 573035e (session
20261226-112216), which keeps the default zone per result set together with its rules; before, scala-java-time's
`TimeZone` had its rules looked up again for every value that needs calendar arithmetic. Times are µs per operation;
the change is Native's.

| Column | Zone | JVM, before | Native, before | Ratio | JVM, after | Native, after | Ratio | Native change |
|---|---|---|---|---|---|---|---|---|
| date, binary | Europe/Warsaw | 473.3 ± 9.6 | 1147.4 ± 21.9 | 2.42 | 470.9 ± 8.7 | 936.0 ± 15.2 | **1.99** | -18% |
| date, binary | UTC | 320.9 ± 5.0 | 400.1 ± 8.7 | 1.25 | 316.8 ± 5.4 | 406.0 ± 13.5 | **1.28** | +1% |
| date, text | Europe/Warsaw | 478.2 ± 8.1 | 1096.2 ± 18.5 | 2.29 | 478.5 ± 7.1 | 882.0 ± 18.6 | **1.84** | -20% |
| date, text | UTC | 434.7 ± 6.3 | 763.6 ± 9.5 | 1.76 | 435.9 ± 11.3 | 583.0 ± 9.7 | **1.34** | -24% |
| timestamp, binary | Europe/Warsaw | 464.2 ± 7.0 | 1057.9 ± 24.6 | 2.28 | 462.1 ± 5.2 | 856.0 ± 12.7 | **1.85** | -19% |
| timestamp, binary | UTC | 316.5 ± 5.0 | 396.6 ± 5.6 | 1.25 | 312.8 ± 3.1 | 391.7 ± 6.3 | **1.25** | -1% |
| timestamp, text | Europe/Warsaw | 522.9 ± 8.9 | 1101.7 ± 20.4 | 2.11 | 526.0 ± 7.2 | 888.5 ± 12.8 | **1.69** | -19% |
| timestamp, text | UTC | 494.2 ± 7.8 | 837.6 ± 14.4 | 1.69 | 479.8 ± 10.3 | 658.6 ± 12.9 | **1.37** | -21% |

At 573035e a daylight saving zone still cost Native about 460-530 ns more per binary value than UTC, against about 150 ns on the
JVM: that was our `Calendar`'s arithmetic (field computation and the zone's offset lookups through scala-java-time),
not the zone lookup.

## Fewer offset lookups, no calendar fields (addbc69)

Session 20261226-125129, same settings. In a zone with daylight saving time the driver now converts a wall time to an
instant with two offset lookups unless a clock change is near, and binary values no longer go through `Calendar`
fields. "Before" is 573035e, the "after" columns above. The JVM's times are this session's.

| Column | Zone | JVM | Native, before | Native, after | Ratio, before | Ratio, after | Native change |
|---|---|---|---|---|---|---|---|
| date, binary | Europe/Warsaw | 467.6 ± 8.1 | 936.0 ± 15.2 | 549.8 ± 8.3 | 1.99 | **1.18** | -41% |
| date, binary | UTC | 335.3 ± 7.3 | 406.0 ± 13.5 | 407.7 ± 10.9 | 1.28 | **1.22** | +0% |
| date, text | Europe/Warsaw | 469.8 ± 6.1 | 882.0 ± 18.6 | 760.4 ± 13.5 | 1.84 | **1.62** | -14% |
| date, text | UTC | 435.9 ± 8.3 | 583.0 ± 9.7 | 582.1 ± 6.4 | 1.34 | **1.34** | -0% |
| timestamp, binary | Europe/Warsaw | 460.8 ± 9.2 | 856.0 ± 12.7 | 518.5 ± 7.5 | 1.85 | **1.13** | -39% |
| timestamp, binary | UTC | 311.0 ± 5.9 | 391.7 ± 6.3 | 387.8 ± 7.2 | 1.25 | **1.25** | -1% |
| timestamp, text | Europe/Warsaw | 524.0 ± 14.0 | 888.5 ± 12.8 | 833.2 ± 17.4 | 1.69 | **1.59** | -6% |
| timestamp, text | UTC | 489.5 ± 7.0 | 658.6 ± 12.9 | 667.8 ± 10.2 | 1.37 | **1.36** | +1% |

Warsaw now costs Native 131 ns more than UTC per binary `timestamp` and 142 ns per binary `date`; the JVM pays 150 and
132 ns. Text values still go through `Calendar` fields, as in pgjdbc, and pay 165-178 ns against the JVM's 34 ns.
