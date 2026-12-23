# org/postgresql/core/Encoding.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/Encoding.scala
Verdict: S1
Coverage: original 16 methods (11 instance + 5 static), port 16; missing: none

## Findings

- [S1] `class Encoding protected (val encoding: Charset, val fastASCIINumbers: Boolean)` vs `private final Charset encoding` / `private final boolean fastASCIINumbers`: Both `encoding` and `fastASCIINumbers` are promoted from `private final` in Java to public `val` in Scala, expanding the public API surface. External code can now directly read these internal fields instead of going through `name()` and `hasAsciiNumbers()`. Impact: API incompatibility; any downstream code checking for absence of these fields on the class would see them. Marked: no.

- [S1] Primary constructor (`protected Encoding(Charset encoding, boolean fastASCIINumbers)`) vs Scala primary class body: Java throws `NullPointerException("Null encoding charset not supported")` when `encoding` is null. The Scala primary constructor has no null guard at all. Impact: a null `Charset` would propagate silently until a field access triggers an NPE with no meaningful message. Marked: no.

- [S2] Primary constructor logging absent: Java logs at `Level.FINEST` ("Creating new Encoding {0} with fastASCIINumbers {1}") inside the main constructor. The Scala port omits this log call entirely. Impact: no observable behavior change, but diagnostics are weaker. Marked: no.

## Accepted adaptations

- Static initializer block converted to a val block inside the companion object — idiomatic Scala equivalent.
- `for (String candidate : candidates)` converted to a `while` loop — standard Scala Native idiom avoiding iterator overhead.
- `"UTF-8".equals(jvmEncoding)` / `"UTF8".equals(databaseEncoding)` converted to `==` — reference-safe in Scala (structural equality on String).
