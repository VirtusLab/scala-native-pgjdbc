package tests

import org.postgresql.core.Oid

/** Ported from pgjdbc's core/OidToStringTest.java. */
class OidToStringTests extends munit.FunSuite:

  private val data: List[(Int, String)] = List(
    (142, "XML"),
    (0, "UNSPECIFIED"),
    (-235, "<unknown:-235>"),
  )

  for (value, expected) <- data do
    test(s"run[$value, $expected]") {
      assertEquals(Oid.toString(value), expected)
    }

end OidToStringTests
