# org/postgresql/core/v3/CompositeParameterList.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/v3/CompositeParameterList.scala
Verdict: OK
Coverage: original 17 methods, port 17; missing: none

## Findings
None.

## Accepted adaptations
- `for`-loops replaced with `while`-loops in `getTypeOIDs` and `copy` — standard Scala Native idiom, identical semantics.
- `SimpleParameterList @Nullable []` / `@Nullable Object @Nullable []` return types expressed as `Array[...] | Null` / `Array[AnyRef | Null] | Null` — Scala 3 Explicit Nulls encoding, no behavioral change.
- `index.asInstanceOf[AnyRef]` / `total.asInstanceOf[AnyRef]` in `GT.tr` call — required because Scala Native varargs do not auto-box primitives, no behavioral change.
