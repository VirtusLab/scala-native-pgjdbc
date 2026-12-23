# replication/fluent/ChainedCommonStreamBuilder.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/replication/fluent/ChainedCommonStreamBuilder.scala
Verdict: OK
Coverage: original 4 methods, port 4; missing: none

## Findings
None.

## Accepted adaptations
- Java `interface` → Scala `trait` (standard JVM-to-Scala-Native idiom).
- Type parameter bound `T extends ChainedCommonStreamBuilder<T>` → `T <: ChainedCommonStreamBuilder[T]` (equivalent).
- Primitive types `int`/`boolean` → `Int`/`Boolean` (Scala value types, identical semantics).
