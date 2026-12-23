# org/postgresql/hostchooser/CandidateHost.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/hostchooser/CandidateHost.scala
Verdict: OK
Coverage: original 1 constructor + 2 fields, port 1 constructor + 2 fields; missing: none

## Findings
None.

## Accepted adaptations
- Scala primary constructor with `val` parameters replaces Java explicit field declarations + constructor body; semantics are identical (public, immutable fields).
