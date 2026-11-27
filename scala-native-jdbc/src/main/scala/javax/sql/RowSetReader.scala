package javax.sql

// Mirrors javax.sql.RowSetReader of JDK 21 member for member (parents, abstract members, default methods, constants):
// code compiles against the JDK interface but links against this one on Scala Native (ISS-293).
trait RowSetReader {
  @throws[java.sql.SQLException]
  def readData(caller: RowSetInternal): Unit
}
