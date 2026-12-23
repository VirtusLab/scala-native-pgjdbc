# test/jdbc2/StringTypeUnspecifiedArrayTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/StringTypeUnspecifiedArrayTests.scala
Verdict: OK
Coverage: original 1 test method, port 2 test cases (one per BinaryMode); missing: none

## Findings
None.

## Accepted adaptations
- JUnit5 `@ParameterizedClass` / `@MethodSource("data")` replaced by a `for` loop over `List(BinaryMode.Regular, BinaryMode.Force)` feeding munit `FunFixture`. Both values of the two-value enum are covered; the set is complete.
- BaseTest4 inheritance (with `updateProperties` override) replaced by an explicit munit `FunFixture` that merges `binaryMode.connProps` and `PGProperty.STRING_TYPE.set(props, "unspecified")`. The combined properties are identical to what the Java base class assembled.
- `con.createArrayOf("box", in)` where `in: PGbox[]` becomes `con.createArrayOf("box", in.asInstanceOf[scala.Array[AnyRef]])`: required because Scala's `createArrayOf` signature expects `Array[AnyRef]` and the type-checked cast is a necessary Scala/JVM interop adaptation.
