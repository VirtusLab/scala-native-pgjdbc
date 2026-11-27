package javax.sql

// Mirrors javax.sql.DataSource of JDK 21 member for member (parents, abstract members, default methods, constants):
// code compiles against the JDK interface but links against this one on Scala Native (ISS-293).
trait DataSource extends CommonDataSource with java.sql.Wrapper {
  @throws[java.sql.SQLException]
  def getConnection(): java.sql.Connection

  @throws[java.sql.SQLException]
  def getConnection(username: String, password: String): java.sql.Connection

  @throws[java.sql.SQLException]
  def getLogWriter(): java.io.PrintWriter

  @throws[java.sql.SQLException]
  def setLogWriter(out: java.io.PrintWriter): Unit

  @throws[java.sql.SQLException]
  def setLoginTimeout(seconds: Int): Unit

  @throws[java.sql.SQLException]
  def getLoginTimeout(): Int

  /** The default throws `SQLFeatureNotSupportedException`. */
  @throws[java.sql.SQLException]
  def createConnectionBuilder(): java.sql.ConnectionBuilder =
    throw new java.sql.SQLFeatureNotSupportedException("createConnectionBuilder not implemented")
}
