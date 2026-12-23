# test/jdbc2/EncodingTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/EncodingTests.scala
Verdict: OK
Coverage: original 3 test methods, port 9 test cases; missing: none

## Findings
None.

## Accepted adaptations
- Each `@Test` method split into multiple focused munit tests (structural, semantics unchanged).
- `assertEquals(97, encoding.encode("a")[0])` (int vs auto-promoted byte) → `assertEquals(97.toByte, encoding.encode("a")(0))` (Byte vs Byte): correct Scala adaptation.
- `assertEquals(98, encoding.encode("b")[0])` same pattern → `assertEquals(98.toByte, ...)`.
- Error message string in `assertEquals(Encoding.defaultEncoding(), ..., "When encoding is unknown...")` dropped; assertion itself retained verbatim — no behavioral impact.
- `InputStream` / `Reader` local variable type declarations omitted in Scala (inferred); no semantic change.
