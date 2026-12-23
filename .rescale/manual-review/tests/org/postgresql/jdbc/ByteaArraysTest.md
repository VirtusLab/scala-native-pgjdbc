# test/java/org/postgresql/jdbc/ByteaArraysTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/jdbc/ByteaArraysTests.scala
Verdict: S3
Coverage: original 2 test cases (assertArraysEquals helper + objectArrayWrapper @Test), port 2; missing: none

## Findings
None.

## Accepted adaptations
- [S3] `objectArrayWrapper`: on Scala Native, `Object[]` holding `byte[]` elements has the same runtime class as `byte[][]` (no typed reference arrays), so the encoder cannot distinguish Object[] from byte[][], and `UnsupportedOperationException` cannot be thrown. The else-branch replaces the exception-expect with a round-trip encode/decode assertion. The divergence is marked with a detailed comment citing `TestUtil.referenceArrayTypesErased` and `docs/ARRAYS.md` sections 6.2 and 6.7. Justified.
- [S3] `assertArraysEquals`: JUnit5 `assertArrayEquals(expected[i], actual[i], msg)` replaced with `assert(java.util.Arrays.equals(...))` plus a manual message; `assertEquals(expectedLength, getLength(actual), msg)` arg order flipped for munit convention (obtained first). Semantically equivalent; null-equals-null preserved by `Arrays.equals`.
- [S3] `import java.lang.reflect.Array as JArray`: aliased to avoid conflict with Scala's `Array`; equivalent usage.
