# test/java/org/postgresql/util/UnusualBigDecimalByteConverterTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/UnusualBigDecimalByteConverterTests.scala
Verdict: OK
Coverage: original 1 test method, port 1; missing: none

## Findings
None.

## Accepted adaptations
- JUnit 5 `assertEquals(expected, actual)` → munit `assertEquals(obtained, expected)`: argument order is reversed to match munit's `(obtained, expected)` convention; assertion semantics are identical.
- `(BigDecimal) ByteConverter.numeric(data)` → `.asInstanceOf[BigDecimal]`: equivalent Scala cast.
- `new byte[]{…}` → `Array[Byte](…)`: idiomatic Scala array literal.
