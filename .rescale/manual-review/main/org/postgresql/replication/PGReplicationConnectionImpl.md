# replication/PGReplicationConnectionImpl.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/replication/PGReplicationConnectionImpl.scala
Verdict: OK
Coverage: original 3 methods, port 3; missing: none

## Findings
None.

## Accepted adaptations
- `java.sql.Statement` import omitted in port (type is inferred by Scala; no behavioral impact).
