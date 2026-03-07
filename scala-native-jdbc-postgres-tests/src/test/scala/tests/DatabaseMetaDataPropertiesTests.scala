package tests

import java.sql.*

import org.postgresql.{Driver, PGConnection}
import org.postgresql.util.DriverInfo

class DatabaseMetaDataPropertiesTests extends BaseTest:

  // Ported from pgjdbc's DatabaseMetaDataPropertiesTest.java

  conn.test("getMetaData".ignore) { c =>
    val dbmd = c.getMetaData()
    assert(dbmd != null)
  }

  conn.test("capabilities".ignore) { c =>
    val dbmd = c.getMetaData()
    assert(dbmd != null)

    assert(dbmd.allProceduresAreCallable())
    assert(dbmd.allTablesAreSelectable()) // not true all the time

    // This should always be false for postgresql (at least for 7.x)
    assert(!dbmd.isReadOnly())

    // we support multiple resultsets via multiple statements in one execute() now
    assert(dbmd.supportsMultipleResultSets())

    // yes, as multiple backends can have transactions open
    assert(dbmd.supportsMultipleTransactions())

    assert(dbmd.supportsMinimumSQLGrammar())
    assert(!dbmd.supportsCoreSQLGrammar())
    assert(!dbmd.supportsExtendedSQLGrammar())
    assert(dbmd.supportsANSI92EntryLevelSQL())
    assert(!dbmd.supportsANSI92IntermediateSQL())
    assert(!dbmd.supportsANSI92FullSQL())

    assert(dbmd.supportsIntegrityEnhancementFacility())
  }

  conn.test("joins".ignore) { c =>
    val dbmd = c.getMetaData()
    assert(dbmd != null)

    assert(dbmd.supportsOuterJoins())
    assert(dbmd.supportsFullOuterJoins())
    assert(dbmd.supportsLimitedOuterJoins())
  }

  conn.test("cursors".ignore) { c =>
    val dbmd = c.getMetaData()
    assert(dbmd != null)

    assert(!dbmd.supportsPositionedDelete())
    assert(!dbmd.supportsPositionedUpdate())
  }

  conn.test("values".ignore) { c =>
    val dbmd = c.getMetaData()
    assert(dbmd != null)
    val indexMaxKeys = dbmd.getMaxColumnsInIndex()
    assertEquals(indexMaxKeys, 32)
  }

  conn.test("nulls".ignore) { c =>
    val dbmd = c.getMetaData()
    assert(dbmd != null)

    assert(!dbmd.nullsAreSortedAtStart())
    assert(!dbmd.nullsAreSortedAtEnd())
    assert(dbmd.nullsAreSortedHigh())
    assert(!dbmd.nullsAreSortedLow())

    assert(dbmd.nullPlusNonNullIsNull())

    assert(dbmd.supportsNonNullableColumns())
  }

  conn.test("localFiles".ignore) { c =>
    val dbmd = c.getMetaData()
    assert(dbmd != null)

    assert(!dbmd.usesLocalFilePerTable())
    assert(!dbmd.usesLocalFiles())
  }

  conn.test("identifiers".ignore) { c =>
    val dbmd = c.getMetaData()
    assert(dbmd != null)

    assert(!dbmd.supportsMixedCaseIdentifiers())
    assert(dbmd.supportsMixedCaseQuotedIdentifiers())

    assert(!dbmd.storesUpperCaseIdentifiers())
    assert(dbmd.storesLowerCaseIdentifiers())
    assert(!dbmd.storesUpperCaseQuotedIdentifiers())
    assert(!dbmd.storesLowerCaseQuotedIdentifiers())
    assert(!dbmd.storesMixedCaseQuotedIdentifiers())

    assertEquals(dbmd.getIdentifierQuoteString(), "\"")
  }

  conn.test("tables".ignore) { c =>
    val dbmd = c.getMetaData()
    assert(dbmd != null)

    // we can add columns
    assert(dbmd.supportsAlterTableWithAddColumn())

    // we can only drop columns in >= 7.3
    assert(dbmd.supportsAlterTableWithDropColumn())
  }

  conn.test("select".ignore) { c =>
    val dbmd = c.getMetaData()
    assert(dbmd != null)

    // yes we can?: SELECT col a FROM a;
    assert(dbmd.supportsColumnAliasing())

    // yes we can have expressions in ORDERBY
    assert(dbmd.supportsExpressionsInOrderBy())

    // Yes, an ORDER BY clause can contain columns that are not in the
    // SELECT clause.
    assert(dbmd.supportsOrderByUnrelated())

    assert(dbmd.supportsGroupBy())
    assert(dbmd.supportsGroupByUnrelated())
    assert(dbmd.supportsGroupByBeyondSelect()) // needs checking
  }

  conn.test("dBParams".ignore) { c =>
    val dbmd = c.getMetaData()
    assert(dbmd != null)

    assertEquals(dbmd.getURL(), TestUtil.getURL())
    assertEquals(dbmd.getUserName(), TestUtil.getUser())
  }

  conn.test("dbProductDetails".ignore) { c =>
    assert(c.isInstanceOf[PGConnection])

    val dbmd = c.getMetaData()
    assert(dbmd != null)

    assertEquals(dbmd.getDatabaseProductName(), "PostgreSQL")
    assert(dbmd.getDatabaseMajorVersion() >= 8)
    assert(dbmd.getDatabaseMinorVersion() >= 0)
    assert(dbmd.getDatabaseProductVersion().startsWith(String.valueOf(dbmd.getDatabaseMajorVersion())))
  }

  conn.test("driverVersioning".ignore) { c =>
    val dbmd = c.getMetaData()
    assert(dbmd != null)

    assertEquals(dbmd.getDriverName(), "PostgreSQL JDBC Driver")
    assertEquals(dbmd.getDriverVersion(), DriverInfo.DRIVER_VERSION)
    assertEquals(dbmd.getDriverMajorVersion(), new Driver().getMajorVersion())
    assertEquals(dbmd.getDriverMinorVersion(), new Driver().getMinorVersion())
    assert(dbmd.getJDBCMajorVersion() >= 4)
    assert(dbmd.getJDBCMinorVersion() >= 0)
  }
