# test/jdbc2/optional/SimpleDataSourceWithUrlTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/SimpleDataSourceWithUrlTests.scala
Verdict: OK
Coverage: original 1 method (initializeDataSource), port 1; missing: none

## Findings
None.

## Accepted adaptations
- `initializeDataSource()` no longer declares `throws PSQLException`: Scala has no checked exceptions; the exception can still propagate at runtime. Expected JVM->Scala language adaptation.
- URL built with string interpolation instead of string concatenation: semantically identical.
