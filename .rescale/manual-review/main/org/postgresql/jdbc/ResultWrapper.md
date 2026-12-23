# org/postgresql/jdbc/ResultWrapper.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/ResultWrapper.scala
Verdict: OK
Coverage: original 5 methods, port 5; missing: none

## Findings
None.

## Accepted adaptations
- `tail.next.nn` in `append`: standard Scala Native explicit-nulls assertion after the `!= null` guard; equivalent to the unchecked Java `tail = tail.next` after `tail.next != null`.
