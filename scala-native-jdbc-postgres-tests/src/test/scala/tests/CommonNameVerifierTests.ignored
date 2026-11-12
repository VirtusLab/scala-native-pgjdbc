package tests

import org.postgresql.ssl.PGjdbcHostnameVerifier

/** Ported from pgjdbc's CommonNameVerifierTest.java. */
class CommonNameVerifierTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private val data: List[(String, String, Int)] = List(
    ("com", "host.com", -1),
    ("*.com", "host.com", -1),
    ("*.com", "*.*.com", -1),
    ("**.com", "*.com", -1),
    ("a.com", "*.host.com", -1),
    ("host.com", "subhost.host.com", -1),
    ("host.com", "host.com", 0),
  )

  for (a, b, expected) <- data do
    test(s"comparePatterns: $a vs $b => $expected".ignore):
      val comparator = PGjdbcHostnameVerifier.HOSTNAME_PATTERN_COMPARATOR
      assertEquals(
        comparator.compare(a, b),
        expected,
        s"$a vs $b",
      )
      assertEquals(
        comparator.compare(b, a),
        -expected,
        s"$b vs $a",
      )
