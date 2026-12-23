# org/postgresql/geometric/PGlseg.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/geometric/PGlseg.scala
Verdict: S2
Coverage: original 7 methods, port 7; missing: none

## Findings
- [S2] `class PGlseg` declaration: Java `implements Serializable, Cloneable`; Scala only `extends Cloneable`. The `java.io.Serializable` marker interface is absent with no comment explaining the omission. Impact: no observable behavior change in Scala Native (Java object serialization is unavailable there), but the divergence is unmarked. Marked: no

## Accepted adaptations
- `clone()` loop converted from Java `for` to `while` with explicit index — equivalent.
- `equals()` uses Scala pattern match (`obj match { case p: PGlseg => … }`) instead of `instanceof` cast — idiomatic Scala, semantically identical.
- `setValue` local var renamed `pts` to avoid shadowing the field (same as Java's local `point` shadow) — equivalent.
- `Array[PGpoint] | Null` replaces `@Nullable PGpoint[]` — idiomatic Scala Native nullable encoding.
- `return` inside `setValue` retained as-is (Scala allows it in a method body) — equivalent.
