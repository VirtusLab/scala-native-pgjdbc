# org/postgresql/core/v3/DescribeRequest.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/v3/DescribeRequest.scala
Verdict: OK
Coverage: original 1 constructor, 4 fields, 0 methods, port 1 constructor, 4 vals; missing: none

## Findings
None.

## Accepted adaptations
- Java package-private class/constructor → `private[v3]` class with `private[v3]` constructor: same effective scope within the `v3` package.
- `public final` fields → Scala `val` in primary constructor parameter list: semantically equivalent (immutable, public read access).
- `@Nullable String statementName` → `String | Null`: standard Scala Native / Scala 3 union-type nullable equivalent.
- Constructor body field assignments replaced by Scala primary constructor with `val` params: idiomatic Scala, identical semantics.
