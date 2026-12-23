# org/postgresql/core/v3/TypeTransferModeRegistry.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/v3/TypeTransferModeRegistry.scala
Verdict: OK
Coverage: original 2 methods, port 2; missing: none

## Findings
None.

## Accepted adaptations
- Java `interface` → Scala `trait`: standard Scala idiom, semantically equivalent.
- Java primitive `int`/`boolean` → Scala `Int`/`Boolean`: standard type mapping.
