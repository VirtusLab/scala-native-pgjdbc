package javax.sql

import java.sql.{PreparedStatement, SQLException}
import java.util.EventObject

class StatementEvent(source: PooledConnection, statement: PreparedStatement)
    extends EventObject(source) {
  private var ex: SQLException | Null = null

  def this(
      source: PooledConnection,
      statement: PreparedStatement,
      ex: SQLException
  ) = {
    this(source, statement)
    this.ex = ex
  }

  def getStatement(): PreparedStatement = statement
  def getSQLException(): SQLException | Null = ex
}
