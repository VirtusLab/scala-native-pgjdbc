# org/postgresql/core/v3/SqlSerializationContext.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/v3/SqlSerializationContext.scala
Verdict: OK
Coverage: original 3 members (2 abstract interface methods + 1 static factory), port 3; missing: none

## Findings
None.

## Accepted adaptations
- Java `interface` with a `static` factory method translated to Scala `trait` + companion `object` — standard Scala idiom, fully equivalent at the call site.
