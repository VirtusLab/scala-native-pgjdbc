# test/jdbc4/XmlTest.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/tests/XmlTests.scala
Verdict: S1
Coverage: original 16 test cases, port 16; missing: none (all present but all ignored)

## Findings
- [S1] All 16 tests registered as `fixture.test("...".ignore)`: every test in the suite is permanently
  skipped with no comment in the source explaining the infrastructure reason. The entire XmlTests
  suite can never fail, meaning no SQLXML behavior verified by the original is actually exercised.
  Impact: complete loss of SQLXML test coverage — updateRS, DOM/SAX/StAX/Stream read and write,
  free, getObject, set, setNull, empty, doubleSet. If SQLXML is broken in the port it will not be
  caught. Marked: no.

## Accepted adaptations
- `newConsumableSQLXML`: null-guard on `args` before `method.invoke(inner, args*)` is a correct
  Scala varargs adaptation (Java allows null for no-arg methods; Scala Native needs explicit branch).
- `assertInstanceOf(SQLXML.class, o)` → `assert(o.isInstanceOf[SQLXML], ...)`: semantically
  equivalent munit idiom.
- `try/catch fail()` patterns → `intercept[T]` blocks: standard munit idiom, equivalent behavior.
- `assertNull(x)` → `assertEquals(x, null)`: equivalent in munit.
- `FunFixture` replacing JUnit `setUp`/`tearDown`: standard munit fixture pattern, correct semantics.
- `assumeMinimumServerVersion` / `assumeTrue` → `assume(...)`: equivalent skip-on-false behavior.
