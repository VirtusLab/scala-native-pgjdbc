# org/postgresql/core/v3/DefaultSqlSerializationContext.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/v3/DefaultSqlSerializationContext.scala
Verdict: S2
Coverage: original 4 enum constants + 2 methods, port 4 cases + 2 methods; missing: none

## Findings
- [S2] `val standardConformingStrings` / `val idempotent` (Scala constructor params) vs `private final boolean standardConformingStrings` / `private final boolean idempotent` (Java): In Java the fields are private and only accessible through the interface getter methods. In Scala, enum constructor parameters become public `val`s, so both fields are now directly readable as `instance.standardConformingStrings` and `instance.idempotent` without going through the getters, widening the API surface. No comment marks this divergence. Impact: minimal in practice (the enum is itself `private[v3]` so external callers are blocked), but within the `v3` package the fields are now accessible directly rather than through the interface contract. Marked: no

## Accepted adaptations
- `private[v3]` visibility matches Java package-private enum visibility.
- Scala 3 enum `case X extends DefaultSqlSerializationContext(...)` syntax is the standard idiom for parameterised enum cases; functionally identical to Java enum constructors.
