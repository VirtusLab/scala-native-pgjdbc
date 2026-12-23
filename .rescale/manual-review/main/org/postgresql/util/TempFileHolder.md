# util/TempFileHolder.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/TempFileHolder.scala
Verdict: S1
Coverage: original 2 methods (getStream, onClean), port 2; missing: none

## Findings
- [S1] `class TempFileHolder` (Scala, public) vs `class TempFileHolder` (Java, package-private): Java uses no access modifier which means package-private; Scala's default is public, so the class is now accessible outside `org.postgresql.util`. No comment marks this widening. Impact: external code can now instantiate or reference an internal class that the original intentionally hid. Marked: no
- [S2] Constructor parameter `tempFile: Path | Null` vs Java `Path` (non-null): The Scala constructor accepts null where the original required a non-null Path. Widens the valid input set, could mask a caller bug. Marked: no
- [S2] `def getStream(): InputStream` missing `@throws[IOException]`: Java declares `throws IOException`; `onClean` correctly has `@throws[IOException]` but `getStream` does not. No behavior change in Scala Native (no Java callers), but inconsistent with the original's contract. Marked: no

## Accepted adaptations
- `castNonNull(tempFile)` replaced with `tempFile.nn` — idiomatic Scala Native explicit-null dereference, equivalent.
- Static `LOGGER` field moved to companion object `private[util] object TempFileHolder` — standard Scala idiom for static members.
- `private var stream: InputStream | Null = null` replaces `@Nullable InputStream stream` — direct Scala 3 explicit-null equivalent.
