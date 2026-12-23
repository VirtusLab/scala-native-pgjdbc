# org/postgresql/sspi/NTDSAPI.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/sspi/NTDSAPI.scala
Verdict: S2
Coverage: original 1 method + 1 field + 3 constants, port 3 constants only; missing: `instance` (JNA-loaded library handle), `DsMakeSpnW` method

## Findings
- [S2] Scala object has no `instance` field and no `DsMakeSpnW` method: the class-level comment states "libpq handles SSPI/SPN natively" as the justification for reducing the type to constants only, but CLAUDE.md explicitly records that the libpq plan was abandoned in 2026-10 and the driver must not depend on libpq. The stated reason is therefore factually wrong. The divergence is marked (a comment does exist), but its justification is weak/wrong, so this is S2 per the scale. If any call site references `NTDSAPI.instance` or `NTDSAPI.instance.DsMakeSpnW(...)` the code will not compile; that would escalate to S0/S1 (not checked here per scope rules). Impact: SSPI/SPN authentication on Windows (if ever targeted) has no implementation path and the wrong rationale recorded. Marked: yes (class-level comment, wrong reason).

## Accepted adaptations
- The three integer constants (`ERROR_SUCCESS`, `ERROR_INVALID_PARAMETER`, `ERROR_BUFFER_OVERFLOW`) are faithfully preserved with the correct values (0, 87, 111).
- Dropping JNA infrastructure (`StdCallLibrary`, `Native.loadLibrary`, `WString`, `IntByReference`, `LastErrorException`) is expected: JNA is a JVM-only library and cannot exist in Scala Native.
