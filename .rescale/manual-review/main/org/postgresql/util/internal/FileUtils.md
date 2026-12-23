# util/internal/FileUtils.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/internal/FileUtils.scala
Verdict: S2
Coverage: original 2 methods, port 2; missing: none

## Findings
- [S2] `object FileUtils` vs `class FileUtils` with private constructor: The Java source uses a class with a private constructor to prevent instantiation of a static utility class. The Scala port uses `object FileUtils`, which is an equivalent Scala singleton idiom and produces identical behaviour (no instantiation, same static-style call sites). There is no comment in the port explaining the structural change. Impact: none — the two are semantically equivalent. Marked: no

## Accepted adaptations
- None.
