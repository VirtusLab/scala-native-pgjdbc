# util/PGPropertyMaxResultBufferParser.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/PGPropertyMaxResultBufferParser.scala
Verdict: S2
Coverage: original 6 methods, port 6; missing: none

## Findings
- [S2] `LOGGER` initializer uses `classOf[PGPropertyMaxResultBufferParser.type].getName` (line 18) vs Java's `PGPropertyMaxResultBufferParser.class.getName()`: the `.type` suffix selects the Scala module class, whose JVM name is `org.postgresql.util.PGPropertyMaxResultBufferParser$` (with trailing `$`) rather than the plain `org.postgresql.util.PGPropertyMaxResultBufferParser` the original produces. A `private class PGPropertyMaxResultBufferParser` was added at the bottom of the file (line 156) explicitly to enable `classOf[PGPropertyMaxResultBufferParser]` (no `.type`), but the LOGGER line still uses `.type` — the workaround exists but is not applied. Impact: logger hierarchy name differs; log filtering by exact class name would miss these entries. Marked: no.

## Accepted adaptations
- Java fall-through switch for multipliers (T/G/M/K) is replaced by per-case explicit precomputed `mul^n` products — logic is equivalent and the values are correct.
- `adjustResultSize` restructured as an expression-returning if/else instead of mutating `value` and returning it — semantically identical.
- `String | Null` replaces `@Nullable String` for `parseProperty` parameter — idiomatic Scala Native nullable annotation.
- `realValue.toDouble`, `realValue.toInt`, `value.toLong` replace `Double.parseDouble`, `Integer.parseInt`, `Long.parseLong` — equivalent wrappers.
- Companion object + private dummy class pattern replaces Java static methods — standard Scala Native adaptation.
