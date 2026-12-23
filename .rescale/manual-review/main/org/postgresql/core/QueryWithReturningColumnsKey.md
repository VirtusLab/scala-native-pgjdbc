# org/postgresql/core/QueryWithReturningColumnsKey.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/QueryWithReturningColumnsKey.scala
Verdict: OK
Coverage: original 5 members (constructor, getSize, toString, equals, hashCode), port 5; missing: none

## Findings
None.

## Accepted adaptations
- `@Nullable String[]` parameter → `Array[String] | Null` union type (standard Scala Native nullable adaptation).
- `Arrays.toString(columnNames)` / `Arrays.equals(...)` / `Arrays.hashCode(...)` calls cast operands to `Array[AnyRef]` for Java interop (Scala covariant arrays do not widen automatically).
- Java package-private class/constructor → `private[core]` Scala equivalent.
- Explicit `return` kept in `getSize` and `equals` for parity with Java early-exit style; semantics unchanged.
