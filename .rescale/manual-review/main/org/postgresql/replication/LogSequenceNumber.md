# replication/LogSequenceNumber.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/replication/LogSequenceNumber.scala
Verdict: OK
Coverage: original 7 methods, port 7; missing: none

## Findings
None.

## Accepted adaptations
- Companion object used for `INVALID_LSN`, `valueOf(Long)`, and `valueOf(String)` static members — standard Scala idiom for Java statics (S3).
- `equals` uses a pattern match instead of the Java explicit null/class check chain; behavior is identical since `LogSequenceNumber` is final and `null` does not match a typed pattern (S3).
- `String.format` call boxes `Int` arguments to `java.lang.Integer` explicitly to satisfy Scala's varargs — produces identical output (S3).
- `strValue.substring(slashIndex + 1)` omits the redundant `strValue.length()` second argument present in Java — semantically identical (S3).
