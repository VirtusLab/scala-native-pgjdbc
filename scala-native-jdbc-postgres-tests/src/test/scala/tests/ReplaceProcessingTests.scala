package tests

import java.sql.*

/** Ported from pgjdbc's jdbc2/ReplaceProcessingTest.java. */
class ReplaceProcessingTests extends BaseTest:

  // Parameterized test data: (input, expected)
  private val testData: List[(String, String)] = List(
    (
      "{fn timestampadd(SQL_TSI_YEAR, ?, {fn now()})}",
      "(CAST( $1||' year' as interval)+ now())"
    ),
    (
      "{fn timestampadd(SQL_TSI_MONTH, ?, {fn now()})}",
      "(CAST( $1||' month' as interval)+ now())"
    ),
    (
      "{fn timestampadd(SQL_TSI_DAY, ?, {fn now()})}",
      "(CAST( $1||' day' as interval)+ now())"
    ),
    (
      "{fn timestampadd(SQL_TSI_WEEK, ?, {fn now()})}",
      "(CAST( $1||' week' as interval)+ now())"
    ),
    (
      "{fn timestampadd(SQL_TSI_MINUTE, ?, {fn now()})}",
      "(CAST( $1||' minute' as interval)+ now())"
    ),
    (
      "{fn timestampadd(SQL_TSI_SECOND, ?, {fn now()})}",
      "(CAST( $1||' second' as interval)+ now())"
    ),
    ("{fn user()}", "user"),
    ("{fn ifnull(?,?)}", "coalesce($1,$2)"),
    ("{fn database()}", "current_database()")
    // Not yet supported
    // ("{fn timestampadd(SQL_TSI_QUARTER, ?, {fn now()})}", "(CAST( $1||' quarter' as interval)+ now())"),
    // ("{fn timestampadd(SQL_TSI_FRAC_SECOND, ?, {fn now()})}", "(CAST( $1||' second' as interval)+ now())"),
  )

  // --- run ---
  for (input, expected) <- testData do
    conn.test(s"nativeSQL: $input") { con =>
      assertEquals(con.nativeSQL(input), expected)
    }
