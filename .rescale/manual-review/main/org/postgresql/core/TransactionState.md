# org/postgresql/core/TransactionState.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/TransactionState.scala
Verdict: OK
Coverage: original 3 enum constants, port 3; missing: none

## Findings
None.

## Accepted adaptations
- `enum TransactionState extends java.lang.Enum[TransactionState]` — Scala 3 enums do not automatically extend `java.lang.Enum`; the explicit extension ensures Java enum compatibility on Scala Native, which is a standard and necessary JVM->Native adaptation.
