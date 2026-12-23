# org/postgresql/core/v3/SimpleQuery.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/v3/SimpleQuery.scala
Verdict: S3
Coverage: original 33 methods, port 33; missing: none

## Findings

None.

## Accepted adaptations

- Field renaming: `needUpdateFieldFormats` → `needUpdateFieldFormatsFlag`, `hasBinaryFields` → `hasBinaryFieldsFlag`, `statementDescribed` → `statementDescribedFlag` to avoid Scala name collision between field and method; each rename is marked with an inline comment.
- `getSubqueries()` returns `Array[Query] | Null` instead of `SimpleQuery @Nullable []` because Scala arrays are invariant; marked with a comment.
- `getSqlCommand()` return type widened to `SqlCommand | Null` — explicit Scala null-safety following the Scala `Query` trait declaration; consistent with the codebase-wide nullability approach.
- Java `assert` statements in `setStatementName` and `isPreparedFor` are commented out with an explanation: Java asserts are disabled at runtime unless `-ea` is passed, so they were never enforced; not porting them is correct.
- Enhanced for-loop with `break` in `getMaxResultRowSize` replaced by `done`-flag while-loop; logic is equivalent.
- `static final NO_PARAMETERS` moved to Scala companion object `SimpleQuery`; identical initialization `new SimpleParameterList(0, null)`.
- `Object[]` varargs in logger call replaced by `Array[AnyRef](...)` with explicit `Integer.valueOf(i + 1)` boxing; semantically identical.
