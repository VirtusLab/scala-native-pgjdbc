# org/postgresql/core/Utils.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/Utils.scala
Verdict: S2
Coverage: original 4 methods (toHexString, escapeLiteral, escapeIdentifier, parseServerVersionStr) + 2 private helpers, port 4 + 2; missing: none

## Findings
- [S2] `doAppendEscapedLiteral(sbuf: StringBuilder, ...)` / `doAppendEscapedIdentifier(sbuf: StringBuilder, ...)` vs Java `doAppendEscapedLiteral(Appendable sbuf, ...)` / `doAppendEscapedIdentifier(Appendable sbuf, ...)`: the private helper parameter type is narrowed from `Appendable` to `StringBuilder`. Both methods are private and all callers within this class pass a `StringBuilder`, so there is no observable behavioral difference. No comment marks this narrowing. Impact: none in practice, but the change is unexplained. Marked: no

## Accepted adaptations
- `for`-loop replaced by `while`-loop (idiomatic Scala / Scala Native performance preference).
- `@Nullable StringBuilder` parameter expressed as `StringBuilder | Null` union type (Scala 3 / Scala Native nullable idiom).
- Class converted to `object` (Scala idiom for static-only Java classes).
