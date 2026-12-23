# org/postgresql/util/PSQLState.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/PSQLState.scala
Verdict: S2
Coverage: original 56 enum constants + 2 methods, port 56 enum constants + 2 methods; missing: none

## Findings
- [S2] `isConnectionError(psqlState: String)` vs `isConnectionError(@Nullable String psqlState)`: the port drops the `@Nullable` annotation and uses a non-nullable `String` parameter type. No comment explains the change. Behavior is preserved at runtime because Scala's `==` operator is null-safe (equivalent to Java's `"08001".equals(null)` → false), but the public API contract silently narrows: callers that pass null get no compiler warning and would receive false (same result) rather than the documented nullable-accepting contract. Impact: no observable behavioral change in Scala Native where null is not normally passed; the missing nullability annotation is an unmarked API-contract narrowing. Marked: no

## Accepted adaptations
- Scala 3 `enum` with `extends java.lang.Enum[PSQLState]` replaces Java `public enum` — standard Scala Native idiom for a Java-compatible enum.
- Companion `object PSQLState` hosts the static `isConnectionError` method instead of a static method on the enum type — standard Scala idiom, fully equivalent at the call site.
- `==` used instead of `.equals()` for string comparisons in `isConnectionError` — Scala's `==` delegates to `.equals()` with null safety, so semantics are identical.
