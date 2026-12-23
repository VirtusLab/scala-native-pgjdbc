# org/postgresql/plugin/AuthenticationRequestType.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/plugin/AuthenticationRequestType.scala
Verdict: OK
Coverage: original 4 enum constants, port 4; missing: none

## Findings
None.

## Accepted adaptations
- Scala 3 `enum` extending `java.lang.Enum[AuthenticationRequestType]` is the idiomatic JVM-compatible equivalent of a Java `enum`; all four constants (CLEARTEXT_PASSWORD, GSS, MD5_PASSWORD, SASL) are present in the same order.
