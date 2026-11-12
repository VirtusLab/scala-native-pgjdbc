package javax.sql

import java.sql.SQLException
import javax.transaction.xa.XAResource

trait XAConnection extends PooledConnection {
  @throws[SQLException]
  def getXAResource(): XAResource
}
