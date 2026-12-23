# org/postgresql/core/BaseStatement.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/BaseStatement.scala
Verdict: OK
Coverage: original 5 methods, port 5; missing: none

## Findings
None.

## Accepted adaptations
- `createResultSet` parameters `originalQuery` and `cursor` widened to `Query | Null` and `ResultCursor | Null` respectively; marked with comment at port line 47-49 explaining that the implementation declares them `@Nullable` and callers pass `null`, requiring the trait signature to match.
