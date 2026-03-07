package tests

import java.sql.*
import java.util.Properties
import org.postgresql.PGProperty

/** Ported from pgjdbc's CustomizeDefaultFetchSizeTest.java. */
class CustomizeDefaultFetchSizeTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  // Each test manages its own connection since they need different properties.

  test("setPredefineDefaultFetchSizeOnStatement".ignore) {
    val waitFetchSize = 13
    val properties = new Properties()
    PGProperty.DEFAULT_ROW_FETCH_SIZE.set(properties, waitFetchSize)

    val connection = TestUtil.openDB(properties)
    try
      val statement = connection.createStatement()
      val resultFetchSize = statement.getFetchSize()
      statement.close()

      assertEquals(
        resultFetchSize,
        waitFetchSize,
        "PGProperty.DEFAULT_ROW_FETCH_SIZE should be propagate to Statement that was create from connection "
          + "on that define it parameter"
      )
    finally TestUtil.closeDB(connection)
  }

  test("setPredefineDefaultFetchSizeOnPreparedStatement".ignore) {
    val waitFetchSize = 14
    val properties = new Properties()
    PGProperty.DEFAULT_ROW_FETCH_SIZE.set(properties, waitFetchSize)

    val connection = TestUtil.openDB(properties)
    try
      val statement = connection.prepareCall("{ call unnest(array[1, 2, 3, 5])}")
      val resultFetchSize = statement.getFetchSize()

      assertEquals(
        resultFetchSize,
        waitFetchSize,
        "PGProperty.DEFAULT_ROW_FETCH_SIZE should be propagate to CallableStatement that was create from connection "
          + "on that define it parameter"
      )
    finally TestUtil.closeDB(connection)
  }

  test("notAvailableSpecifyNegativeFetchSize".ignore) {
    intercept[SQLException] {
      val properties = new Properties()
      PGProperty.DEFAULT_ROW_FETCH_SIZE.set(properties, Integer.MIN_VALUE)

      val connection = TestUtil.openDB(properties)
      TestUtil.closeDB(connection)

      fail(
        "On step initialize connection we know about not valid parameter PGProperty.DEFAULT_ROW_FETCH_SIZE they can't be negative, "
          + "so we should throw correspond exception about it rather than fall with exception in runtime for example during create statement"
      )
    }
  }

end CustomizeDefaultFetchSizeTests
