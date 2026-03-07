package tests

import java.sql.*
import java.util.Properties
import org.postgresql.PGProperty

/** Ported from pgjdbc's SendRecvBufferSizeTest.java. */
class SendRecvBufferSizeTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  val fixture: FunFixture[Connection] = FunFixture[Connection](
    setup = _ =>
      val props = new Properties()
      PGProperty.SEND_BUFFER_SIZE.set(props, "1024")
      PGProperty.RECEIVE_BUFFER_SIZE.set(props, "1024")
      val c = TestUtil.openDB(props)
      TestUtil.createTable(c, "hold", "a int")
      val stmt = c.createStatement()
      stmt.execute("INSERT INTO hold VALUES (1)")
      stmt.execute("INSERT INTO hold VALUES (2)")
      stmt.close()
      c
    ,
    teardown = c =>
      TestUtil.dropTable(c, "hold")
      c.close()
  )

  fixture.test("testSelect".ignore) { con =>
    val stmt = con.createStatement()
    stmt.execute("select * from hold")
    stmt.close()
  }

end SendRecvBufferSizeTests
