package javax.sql

import java.sql.SQLException

trait XADataSource extends CommonDataSource {
  @throws[SQLException]
  def getXAConnection(): XAConnection

  @throws[SQLException]
  def getXAConnection(user: String, password: String): XAConnection
}
