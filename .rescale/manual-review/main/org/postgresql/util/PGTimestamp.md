# org/postgresql/util/PGTimestamp.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/PGTimestamp.scala
Verdict: S2
Coverage: original 2 constructors + 5 methods = 7 members, port 7; missing: none

## Findings
- [S2] `object PGTimestamp { private val serialVersionUID: Long = ... }` vs `private static final long serialVersionUID = ...` on the class: `serialVersionUID` was moved from the class body to the companion object with no explanatory comment. For Scala JVM this would mean Java serialization cannot locate the UID via its static-field lookup (the companion object val does not produce a static field on the class). For Scala Native this has no observable effect because Java object serialization is not supported, so the divergence is harmless in practice. Marked: no

## Accepted adaptations
- Primary/auxiliary constructor order inverted (Scala requires the super-call in the primary constructor, so the two-arg variant became primary and the one-arg auxiliary — semantically identical).
- `Calendar | Null` union type used throughout in place of `@Nullable Calendar` — standard Scala Native explicit-null idiom.
- `clone()` return type changed from `Object` to `AnyRef` — equivalent.
- `equals` uses `eq` for reference identity and `ne` for class comparison — correct Scala equivalents of Java `==` and `!=` on references.
