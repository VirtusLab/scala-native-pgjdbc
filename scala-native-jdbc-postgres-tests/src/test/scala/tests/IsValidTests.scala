package tests

import java.sql.*
import org.postgresql.core.{ServerVersion, TransactionState}

class IsValidTests extends BaseTest:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  conn.test(
    "testIsValidShouldNotModifyTransactionStateOutsideTransaction".ignore
  ) { con =>
    val initialTransactionState = TestUtil.getTransactionState(con)
    assert(con.isValid(0))
    TestUtil.assertTransactionState(
      "should not modify state",
      con,
      initialTransactionState
    )
  }

  conn.test(
    "testIsValidShouldNotModifyTransactionStateInEmptyTransaction".ignore
  ) { con =>
    con.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED)
    con.setAutoCommit(false)
    val transactionState = TestUtil.getTransactionState(con)
    assert(con.isValid(0))
    TestUtil.assertTransactionState(
      "should not modify state in empty tx",
      con,
      transactionState
    )
  }

  conn.test(
    "testIsValidShouldNotModifyTransactionStateInNonEmptyTransaction".ignore
  ) { con =>
    con.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED)
    con.setAutoCommit(false)
    TestUtil.executeQuery(con, "SELECT 1")
    val transactionState = TestUtil.getTransactionState(con)
    assert(con.isValid(0))
    TestUtil.assertTransactionState(
      "should not modify state in non-empty tx",
      con,
      transactionState
    )
  }

  conn.test("testIsValidRemoteClose".ignore) { con =>
    assume(TestUtil.haveMinimumServerVersion(con, ServerVersion.v8_4))
    val wasTerminated = TestUtil.terminateBackend(con)
    assert(wasTerminated)
    var i = 0
    while i < 500 do
      if !con.isValid(0) then i = 500
      else
        Thread.sleep(10)
        i += 1
    assert(!con.isValid(0))
  }
