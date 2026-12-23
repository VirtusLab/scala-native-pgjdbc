# org/postgresql/ds/common/PGObjectFactory.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/ds/common/PGObjectFactory.scala
Verdict: OK
Coverage: original 6 methods, port 6; missing: none

## Findings
None.

## Accepted adaptations
- `@Nullable Object` return types replaced with `AnyRef | Null` union types (Scala 3 explicit nulls idiom).
- `loadPoolingDataSource`: early-return pattern restructured as if-else expression; behavior is identical.
- `@SuppressWarnings("deprecation")` on `loadPoolingDataSource` omitted; compiler annotation only, no runtime effect.
- `(String) addr.getContent()` cast replaced with `.asInstanceOf[String | Null]`; equivalent.
