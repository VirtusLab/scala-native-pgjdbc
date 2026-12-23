# test/jdbc42/PreparedStatement64KBindsTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/PreparedStatement64KBindsTests.scala
Verdict: S2
Coverage: original 1 test method (executeWith65535BindsWorks), parameterized over 6 numBinds × PreferQueryMode.values() × 2 BinaryMode = complete matrix; port: same matrix via FunFixture loop, all 36 cases registered; missing: none

## Findings

- [S2] `munitTimeout = Duration(30, "s")` (line 21) has no Java equivalent: adds a 30-second wall-clock timeout per test case that the original lacks. If a case runs in a slow environment (e.g. CI with large numBinds and binary mode) and exceeds 30 s, the port fails while the original would not. Impact: test could report timeout failure on a correct implementation in a slow environment. Marked: no.

## Accepted adaptations

- FunFixture per test case (setup/teardown via `TestUtil.openDB`/`closeDB`) replaces JUnit `@BeforeEach`/`@AfterEach` lifecycle — standard JUnit→munit structural change.
- `BinaryMode.values()` replaced with `List(BinaryMode.Regular, BinaryMode.Force)`: confirmed equivalent since the Scala enum has exactly those two cases.
- `PreferQueryMode.values.toList` replaces `PreferQueryMode.values()` — equivalent enumeration of all values.
- try-with-resources replaced by nested `try/finally` with explicit `rs.close()` / `ps.close()` — standard Scala idiom, same resource semantics on the happy path.
- `Seq.fill(tc.numBinds)("?").mkString(...)` replaces `Collections.nCopies(...).stream().collect(Collectors.joining(...))` — identical result.
- `(1 to tc.numBinds).map(i => "v" + i).toArray[Object]` replaces `IntStream.rangeClosed(1, numBinds).mapToObj(i -> "v" + i).toArray()` — identical result for `java.util.Arrays.toString`.
- munit `assertEquals(obtained, expected, clue)` argument order differs from JUnit5 `assertEquals(expected, actual, supplier)` but the comparison semantics are identical; the Java original had the args in non-canonical JUnit5 order anyway.
