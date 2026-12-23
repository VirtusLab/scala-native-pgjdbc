# org/postgresql/core/PgMessageType.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/PgMessageType.scala
Verdict: OK
Coverage: original 28 constants, port 28; missing: none

## Findings
None.

## Accepted adaptations
- `public class PgMessageType` with `public static final byte` fields → Scala `object PgMessageType` with `final val : Byte` fields; standard Scala idiom for static constants, semantically equivalent.
