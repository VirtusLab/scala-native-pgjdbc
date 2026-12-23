# org/postgresql/core/v3/SimpleParameterList.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/v3/SimpleParameterList.scala
Verdict: S2
Coverage: original 42 methods/helpers (incl. constructor and statics), port 43 (adds `binaryOrTextLiteral` helper); missing: none

## Findings

- [S2] `binaryOrTextLiteral` (Scala-only helper) vs `toString(int, SqlSerializationContext)` (Java, single method): The large binary/text switch logic in `toString(int, SqlSerializationContext)` is extracted into a private `binaryOrTextLiteral` method. The refactoring is logically equivalent (uses an `early: String | Null` variable to replace Java early-returns), but no comment explains the structural split. Impact: none observable; structurally diverges from the original. Marked: no.

## Accepted adaptations

- `assert ((Double) n).isNaN()` (Oid.NUMERIC binary branch) is commented out with an explanation: Java asserts require `-ea` to execute, so they never run in practice; Scala's `assert` is always enabled and would change runtime behavior. Marked (comment at Scala line 298).
- try-with-resources for `StreamWrapper` in `writeV3Value` is manually implemented via try/catch/finally with `addSuppressed` — correct ARM semantics, no ARM syntax in Scala Native.
- Scala companion object holds constants (`IN`, `OUT`, `INOUT`, `TEXT`, `BINARY`, `NULL_OBJECT`) and static helpers (`quoteAndCast`, `sneakyThrow`, `streamBytea`); `sneakyThrow` comment explains why the declared type parameter `E` is nominal only in Scala (no checked exceptions). Marked.
- `hasUnresolvedTypes` uses `Array.exists` instead of an explicit loop — idiomatic, equivalent.
