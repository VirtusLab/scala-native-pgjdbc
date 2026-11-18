package tests

import org.postgresql.core.Oid

/** Ported from pgjdbc's core/OidValueOfTest.java. */
class OidValueOfTests extends munit.FunSuite:

  private val data: List[(Int, String)] = List(
    (25, "TEXT"),
    (0, "UNSPECIFIED"),
    (199, "JSON_ARRAY"),
    (100, "100"),
  )

  for (expected, value) <- data do
    test(s"run[$expected, $value]") {
      assertEquals(Oid.valueOf(value), expected)
    }

end OidValueOfTests
