# util/PGTime.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/PGTime.scala
Verdict: OK
Coverage: original 5 methods (2 constructors, setCalendar, getCalendar, hashCode, equals, clone = 7), port 7; missing: none

## Findings
None.

## Accepted adaptations
- Primary/secondary constructor order swapped: Scala requires the most-general constructor to be primary; the single-arg `this(time)` becomes a secondary `def this`. Semantics identical.
- `@Nullable Calendar` replaced by `Calendar | Null` throughout — standard Scala Native nullability idiom.
- `private static final long serialVersionUID` moved to the companion object — standard Scala idiom for `static` members; has no behavioral effect in Scala Native where Java serialization is not used.
- `clone()` return type widened from `Object` to `AnyRef` — equivalent in Scala.
- `getClass() != o.getClass()` expressed as `getClass() ne o.asInstanceOf[AnyRef].getClass()` — reference equality on `Class` objects is correct and equivalent.
