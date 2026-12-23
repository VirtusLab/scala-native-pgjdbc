# largeobject/LargeObjectManager.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/largeobject/LargeObjectManager.scala
Verdict: OK
Coverage: original 16 methods, port 16; missing: none

## Findings
None.

## Accepted adaptations
- Constants `WRITE`, `READ`, `READWRITE` moved from Java `public static final` class members to a companion `object LargeObjectManager` — standard Scala idiom, semantically identical for callers.
- `conn` stored as an implicit constructor-parameter private field (Scala captures it automatically because it is referenced by instance methods) rather than an explicit `private BaseConnection conn`; behavior is identical.
- `fp` declared `val` instead of a mutable field — the original never reassigns it, so this is equivalent.
- Constructor body wrapped in `locally { ... }` block to scope the SQL-building temporaries — no behavioral difference.
- SQL built from named `val base / functions / suffix` instead of an accumulating `String sql` variable — produces the same final string with the same two branch points on `supportsSchemasInTableDefinitions()`.
- `@SuppressWarnings("deprecation")` class annotation not carried over — not meaningful in Scala.
