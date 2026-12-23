# replication/fluent/ChainedCommonCreateSlotBuilder.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/replication/fluent/ChainedCommonCreateSlotBuilder.scala
Verdict: OK
Coverage: original 3 methods, port 3; missing: none

## Findings
None.

## Accepted adaptations
- Java `interface` → Scala `trait`; Java generic bound `T extends ChainedCommonCreateSlotBuilder<T>` → `T <: ChainedCommonCreateSlotBuilder[T]` — idiomatic Scala, semantically identical.
- Checked exception contracts expressed via `@throws` annotations on the trait methods, preserving the same compile-time contract for Java interop.
