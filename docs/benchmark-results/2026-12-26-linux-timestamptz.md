# Linux workstation, `timestamptz` fix, 2026-12-26

The benchmarks that read `timestamptz` columns, rerun at 456389d with the fix of d95d615, on the machine and with the
settings of the [2026-12-25 session](2026-12-25-linux.md) (`tuned.sh`, Immix, 3 forks of 5 + 5 iterations of 1 s).
Sessions 20261226-011240, 20261226-011502 and 20261226-012038. `Scan` was run with 10,000 rows and 4 and 20 columns
only.

The cause: `getTimestamp` sets the default zone on a shared `Calendar` for every row, and since e7584e4
`Calendar.setTimeZone` looked that zone's rules up in tzdb each time. They are now looked up when the calendar first
computes something, which a `timestamptz` never needs.

Every row below reads `timestamptz` columns except `LargeResult` with 4 columns, the control. "Before" is 2026-12-06
(Scala Native 0.5.13), "regressed" is 2026-12-25 (the rerun, for `ColumnType`); the change is Native's time against
2026-12-25.

| Benchmark | Params | Unit | pgjdbc (JVM) | ours (Native) | Native/JVM before | regressed | now | Native change | raw libpq (Native) |
|---|---|---|---|---|---|---|---|---|---|
| ColumnType | tpe=timestamptz, transfer=binary | us/op | 298.724 ± 5.911 | 368.992 ± 6.345 | 1.29 | 1.58 | **1.24** | -21% | — |
| ColumnType | tpe=timestamptz, transfer=text | us/op | 568.314 ± 9.627 | 783.587 ± 11.945 | 1.45 | 1.56 | **1.38** | -13% | — |
| FetchSize | mode=adaptive | ms/op | 46.400 ± 0.727 | 65.850 ± 0.757 | 1.68 | 1.81 | **1.42** | -20% | — |
| FetchSize | mode=all | ms/op | 45.549 ± 0.555 | 65.626 ± 0.778 | 1.67 | 1.82 | **1.44** | -21% | — |
| FetchSize | mode=cursor | ms/op | 49.856 ± 0.891 | 74.368 ± 1.368 | 1.73 | 1.77 | **1.49** | -15% | — |
| LargeResult | columns=4 | ms/op | 38.489 ± 0.457 | 51.411 ± 0.649 | 1.80 | 1.34 | **1.34** | -1% | 78.057 ± 1.080 |
| LargeResult | columns=5 | ms/op | 73.965 ± 2.011 | 106.463 ± 1.683 | 1.74 | 1.72 | **1.44** | -17% | 96.516 ± 1.199 |
| Scan | cols=20, rows=10000, transfer=binary | us/op | 19268.127 ± 366.745 | 25066.088 ± 362.870 | 1.95 | 1.55 | **1.30** | -14% | — |
| Scan | cols=20, rows=10000, transfer=text | us/op | 32400.563 ± 483.135 | 51123.794 ± 929.761 | 2.08 | 1.68 | **1.58** | -4% | 40173.087 ± 879.445 |
| Scan | cols=4, rows=10000, transfer=binary | us/op | 5027.473 ± 75.896 | 6842.198 ± 91.192 | 1.56 | 1.65 | **1.36** | -17% | — |
| Scan | cols=4, rows=10000, transfer=text | us/op | 7974.646 ± 171.773 | 11103.525 ± 308.249 | 1.68 | 1.64 | **1.39** | -12% | 10029.729 ± 236.311 |
| ScanMillion | transfer=binary | ms/op | 435.775 ± 19.387 | 548.232 ± 8.727 | 1.71 | 1.69 | **1.26** | -23% | — |
| ScanMillion | transfer=text | ms/op | 708.697 ± 15.644 | 1001.614 ± 46.016 | 1.75 | 1.68 | **1.41** | -14% | 918.857 ± 13.736 |
