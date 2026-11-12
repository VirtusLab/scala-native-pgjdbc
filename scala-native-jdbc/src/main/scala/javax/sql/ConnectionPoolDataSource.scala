package javax.sql

import java.sql.SQLException

trait ConnectionPoolDataSource extends CommonDataSource {
  @throws[SQLException]
  def getPooledConnection(): PooledConnection

  @throws[SQLException]
  def getPooledConnection(user: String, password: String): PooledConnection
}
