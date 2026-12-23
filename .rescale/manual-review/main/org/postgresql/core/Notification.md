# org/postgresql/core/Notification.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/Notification.scala
Verdict: OK
Coverage: original 3 methods, port 3; missing: none

## Findings
None.

## Accepted adaptations
- Primary constructor promoted to class parameter list; auxiliary `this(name, pid)` retained as an `def this` overload — standard Scala idiom, semantically identical.
