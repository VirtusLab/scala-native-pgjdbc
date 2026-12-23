# test/util/StrangeProxyServer.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/test/util/StrangeProxyServer.scala
Verdict: S2
Coverage: original 5 public methods + 2 private methods, port 5 public methods + 2 private methods; missing: none

## Findings

- [S2] `transferOneByOne` Scala lines 68-72 vs Java lines 80-87: Loop restructuring introduces an extra stream read when `keepRunning` is false. Java embeds the read inside the while condition (`while (keepRunning && (b = in.read()) >= 0)`), so when `keepRunning` goes false the read is skipped. Scala pre-reads the first byte before the loop and reads again at the end of each iteration; when `keepRunning` goes false, the final `b = in.read()` has already been issued before the condition is re-evaluated. Impact: one extra byte is consumed from the source socket before the loop exits on shutdown; that byte is never forwarded. No observable impact in practice (sockets are closed immediately after the loop), but the divergence is unmarked. Marked: no

## Accepted adaptations

- `doAsync` changed from Java `static` to Scala instance method: standard Scala idiom, no behavioral difference since all lambdas still close over the same `this`.
- `minAcceptedAt` explicit initialization to `0L`: matches Java's default long value, no change in behavior.
- `Long.MaxValue` (Scala) in place of `Long.MAX_VALUE` (Java): identical value.
- try-with-resources on `source`/`dest` replaced with explicit try/finally close calls: semantically equivalent since `finally` also runs on non-IOException paths.
