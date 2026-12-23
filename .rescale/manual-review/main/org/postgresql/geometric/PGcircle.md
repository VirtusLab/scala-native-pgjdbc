# geometric/PGcircle.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/geometric/PGcircle.scala
Verdict: S2
Coverage: original 6 methods, port 6; missing: none

## Findings
- [S2] `class PGcircle extends PGobject with Cloneable` vs `class PGcircle extends PGobject implements Serializable, Cloneable`: `java.io.Serializable` marker interface is absent from the Scala class declaration with no comment explaining the omission. Impact: code that inspects the type hierarchy for `Serializable` (e.g. ObjectOutputStream, any framework relying on the marker) will not see it; unlikely to matter for JDBC driver operation but is an unmarked deviation. Marked: no

## Accepted adaptations
- `this(x, y, r)` constructor inlines the delegation chain (calls `this()` then sets fields directly instead of delegating to `this(new PGpoint(x,y), r)`); result is identical.
- `equals`: calls `pCenter.equals(center)` instead of the PGobject protected-static `equals(pCenter, center)`; both operands are confirmed non-null at that call site, so `a == b || a.equals(b)` reduces to `pCenter.equals(center)` — equivalent.
- `hashCode`: local variable `c` introduced to handle Scala's union-type null-check; logic is identical.
- `clone`: local variable `c` used for null check instead of re-reading `newPGcircle.center` twice; functionally identical.
- `getValue`: local variable `c` for null check; expression identical.
