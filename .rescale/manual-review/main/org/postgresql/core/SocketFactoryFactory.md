# org/postgresql/core/SocketFactoryFactory.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/SocketFactoryFactory.scala
Verdict: OK
Coverage: original 2 methods, port 2; missing: none

## Findings
None.

## Accepted adaptations
- Empty `class SocketFactoryFactory` + `object SocketFactoryFactory` is the standard Scala companion-object pattern for Java static methods; no behavioral change.
- `if/else` structure instead of early-return in `getSocketFactory`; semantically identical.
- Scala `==` for string comparison in `getSslSocketFactory` condition uses `.equals()` semantics, identical to Java.
