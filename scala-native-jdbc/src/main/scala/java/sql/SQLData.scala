package java.sql

// Mirrors java.sql.SQLData of JDK 21 member for member (parents, abstract members, default methods, constants):
// code compiles against the JDK interface but links against this one on Scala Native (ISS-293).
trait SQLData {
  @throws[SQLException]
  def getSQLTypeName(): String

  @throws[SQLException]
  def readSQL(stream: SQLInput, typeName: String): Unit

  @throws[SQLException]
  def writeSQL(stream: SQLOutput): Unit
}
