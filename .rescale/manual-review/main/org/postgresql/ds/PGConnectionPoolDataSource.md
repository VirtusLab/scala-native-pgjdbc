# org/postgresql/ds/PGConnectionPoolDataSource.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/ds/PGConnectionPoolDataSource.scala
Verdict: OK
Coverage: original 7 methods, port 7; missing: none

## Findings
None.

## Accepted adaptations
None. The port is a direct 1:1 translation with no creative liberties required. The `writeObject`/`readObject` Java serialization hooks are preserved as `private def` methods matching the original signatures; whether the Scala Native runtime invokes them via its serialization shim is an infrastructure concern outside this file's scope.
