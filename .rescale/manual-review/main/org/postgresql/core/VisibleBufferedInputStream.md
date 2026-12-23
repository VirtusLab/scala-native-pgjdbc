# core/VisibleBufferedInputStream.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/VisibleBufferedInputStream.scala
Verdict: OK
Coverage: original 20 methods, port 20; missing: none

## Findings
None.

## Accepted adaptations
- Constants `MINIMUM_READ` and `STRING_SCAN_SPAN` moved to companion object — idiomatic Scala, semantically identical.
- `readMore`: `return false` from inside `try`/`catch` replaced by a `nothingRead` flag tested after the block, then `break(false)`; marked at Scala lines 208–210 with a comment citing the Native unwinder cost of throwing `boundary.Break` inside `try`.
- `read(byte[], int, int)`: same flag pattern (`timedOut`) used in the do-while body; marked at Scala line 299.
- `readRaw`: `buffer[index++]` decomposed into a local `i` with explicit post-increment; marked at Scala line 136.
- `ensureBytes` / `readMore` / `read(byte[], int, int)`: early `return` replaced by `boundary`/`break` — standard Scala Native adaptation.
- `scanCStringLength`: unreachable `throw new IllegalStateException()` added after the infinite loop so the compiler can assign type `Int` to the `boundary` block; clearly commented.
- `'\0'` written as `'\u0000'` — identical null character, Scala syntax.
