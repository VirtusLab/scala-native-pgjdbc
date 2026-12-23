# org/postgresql/geometric/PGpath.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/geometric/PGpath.scala
Verdict: S2
Coverage: original 12 members (3 constructors + 9 methods), port 12; missing: none

## Findings
- [S2] class declaration: Scala port omits `Serializable` from `extends PGobject with Cloneable` — the Java original declares `implements Serializable, Cloneable`. No comment explains the omission. In Scala Native, Java object serialization is not available, so there is no observable behavior change, but it silently narrows the public API surface and is an unmarked divergence. Impact: Code that checks `isInstanceOf[Serializable]` or requires a `Serializable` upper bound on `PGpath` would fail. Marked: no

## Accepted adaptations
- `for` loops replaced with `while` loops — idiomatic Scala Native performance pattern.
- `PGpoint @Nullable [] points` represented as `Array[PGpoint] | Null` — Scala 3 / Scala Native nullability idiom.
- Pattern match used for `equals` instead of `instanceof` cast — semantically equivalent Scala idiom.
- `clone()` reads `newPoints(i)` directly in the deep-clone loop rather than `newPGpath.points[i]`; since `newPGpath.points = newPoints` was set immediately before the loop, both references are identical and the behavior is the same.
