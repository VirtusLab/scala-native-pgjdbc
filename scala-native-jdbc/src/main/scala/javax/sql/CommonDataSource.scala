package javax.sql

import java.io.PrintWriter
import java.sql.SQLException
import java.util.logging.Logger

trait CommonDataSource {
  @throws[SQLException]
  def getLogWriter(): PrintWriter | Null

  @throws[SQLException]
  def setLogWriter(out: PrintWriter | Null): Unit

  @throws[SQLException]
  def setLoginTimeout(seconds: Int): Unit

  @throws[SQLException]
  def getLoginTimeout(): Int

  def getParentLogger(): Logger
}
