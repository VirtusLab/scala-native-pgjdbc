# org/postgresql/core/v3/replication/V3PGReplicationStream.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/v3/replication/V3PGReplicationStream.scala
Verdict: S2
Coverage: original 11 methods, port 11; missing: none

## Findings
- [S2] Fields `lastReceiveLSN`, `lastAppliedLSN`, `lastFlushedLSN` renamed to `lastReceiveLSN0`, `lastAppliedLSN0`, `lastFlushedLSN0` with no explanatory comment. All getters (`getLastReceiveLSN`, `getLastFlushedLSN`, `getLastAppliedLSN`) and internal usages are updated consistently, so behavior is identical. No naming conflict with the getter method names exists in Scala (methods are `getLastXxx()`, not `lastXxx()`), so the `0` suffix is unexplained. Impact: none observable. Marked: no.

## Accepted adaptations
- Companion object holds `LOGGER`, `POSTGRES_EPOCH_2000_01_01`, and `NANOS_PER_MILLISECOND` (originally `static final` fields): standard Scala companion-object pattern.
- `switch (code)` on `int code = buffer.get()` becomes `code.toChar match { case 'k' => ... case 'w' => ... }`: natural Scala idiom for matching byte protocol codes against character literals; equivalent for all ASCII-range values used by the protocol.
- `received.equals(LogSequenceNumber.INVALID_LSN)` becomes `received == LogSequenceNumber.INVALID_LSN`: Scala `==` delegates to `.equals()` on reference types, so semantics are identical.
- `e.getCause() instanceof SocketTimeoutException` becomes `e.getCause().isInstanceOf[SocketTimeoutException]`: Scala `isInstanceOf` returns `false` for `null`, matching Java `instanceof` null-safety.
- `@volatile` annotation faithfully applied to all five fields that are `volatile` in Java (`lastReceiveLSN0`, `lastAppliedLSN0`, `lastFlushedLSN0`, `startOfLastMessageLSN`, `explicitlyFlushedLSN`).
- `ByteBuffer | Null` return types replace `@Nullable ByteBuffer`: idiomatic Scala Native nullable handling.
