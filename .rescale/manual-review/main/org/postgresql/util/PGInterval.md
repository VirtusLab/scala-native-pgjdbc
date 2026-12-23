# org/postgresql/util/PGInterval.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/PGInterval.scala
Verdict: S1
Coverage: original 20 methods, port 20; missing: none

## Findings

- [S1] `class PGInterval` vs `public class PGInterval extends PGobject implements Serializable, Cloneable`: The Scala port drops the `java.io.Serializable` marker interface. No comment explains the omission. Impact: `instanceof Serializable` / `isInstanceOf[java.io.Serializable]` checks on a `PGInterval` value return `false` in the port vs `true` in the original; any code that serializes `PGInterval` objects via Java serialization would behave differently. Even in Scala Native where `ObjectOutputStream` is unimplemented, the type check divergence is observable. Marked: no

- [S2] `override def isNull(): Boolean = _isNull` (Scala line 31) vs no override in Java: The Scala port adds an explicit override of `PGobject.isNull()` that short-circuits directly to `_isNull`. The Java version does not override `PGobject.isNull()`, which returns `getValue() == null`; for `PGInterval`, `getValue()` returns `null` iff `isNull == true`, so both paths yield the same result. Impact: none observable for this class. Marked: no

## Accepted adaptations

- `private boolean isNull` field renamed to `_isNull` with `override def isNull()` to avoid shadowing a Scala keyword-colliding name and to satisfy the Scala override system — structurally necessary for the Scala port.
- `static` helpers (`lookAhead`, `appendUnit`, `nullSafeIntGet`, `nullSafeDoubleGet`, `MICROS_IN_SECOND`) moved to the companion object — standard Scala idiom for static members.
- Java `for`-loop-with-`continue` in `setValue` rewritten as `if/else` in the while loop body — semantically identical.
- Java `for`-loops in `parseISO8601Format` rewritten as `while` loops with explicit `i += 1` — semantically identical.
- `String | Null` used in place of `@Nullable String` throughout — Scala Native Nullable idiom.
